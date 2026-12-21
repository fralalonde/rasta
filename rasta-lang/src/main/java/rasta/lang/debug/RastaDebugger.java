package rasta.lang.debug;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import rasta.lang.RastaCallStack;
import rasta.lang.RastaErr;
import rasta.lang.RastaPanic;
import rasta.lang.RastaSourceLocation;
import rasta.lang.RastaStackFrame;
import rasta.lang.RastaValues;

/** In-process execution controller for breakpoints, stepping, DAP, and expression eval. */
public final class RastaDebugger {

    public enum StepMode { NONE, IN, OVER, OUT }

    public record Stop(String reason, String description, List<RastaStackFrame> frames) {
        public Stop {
            frames = List.copyOf(frames);
        }
    }

    public record EvaluateResult(Object value, String display, String type) {
    }

    /** Thrown on the debuggee thread to unwind when a debug session terminates. */
    public static final class DebugTerminate extends RuntimeException {
    private static final long serialVersionUID = 1L;

        public DebugTerminate() {
            super("debug session terminated");
        }
    }

    @FunctionalInterface
    public interface Listener {
        void stopped(Stop stop);
    }

    private static final ThreadLocal<Boolean> EVALUATING = ThreadLocal.withInitial(() -> false);
    private static volatile boolean compileHooks;
    private static volatile RastaDebugger current;

    private final Listener listener;
    private final Map<String, Set<Integer>> breakpoints = new ConcurrentHashMap<>();
    private final Object lock = new Object();
    private volatile Thread ownerThread;
    private volatile Stop currentStop;
    private volatile StepMode stepMode = StepMode.NONE;
    private volatile int stepDepth;
    private volatile boolean stopOnEntry;
    private volatile boolean stopOnPanic = true;
    private volatile boolean stopOnErr;
    private volatile boolean pauseRequested;
    private volatile boolean paused;
    private volatile boolean resumed;
    private volatile boolean terminated;
    private volatile RastaSourceLocation lastLocation;

    private RastaDebugger(Listener listener) {
        this.listener = listener;
    }

    public static RastaDebugger install(Listener listener) {
        RastaDebugger debugger = new RastaDebugger(listener);
        current = debugger;
        compileHooks = true;
        return debugger;
    }

    public static void uninstall(RastaDebugger debugger) {
        if (debugger != null) {
            debugger.terminate();
            if (current == debugger) {
                current = null;
                compileHooks = false;
            }
        }
    }

    public static boolean compileHooksEnabled() {
        return compileHooks;
    }

    public static boolean hooksEnabled() {
        return compileHooks || current != null;
    }

    public static RastaDebugger current() {
        return current;
    }

    public static void statement(RastaSourceLocation location) {
        RastaDebugger debugger = current;
        if (debugger != null) {
            debugger.onStatement(location);
        }
    }

    public static void panic(RastaPanic panic) {
        RastaDebugger debugger = current;
        if (debugger != null) {
            debugger.onPanic(panic);
        }
    }

    public static void error(RastaErr error) {
        RastaDebugger debugger = current;
        if (debugger != null) {
            debugger.onError(error);
        }
    }

    public static void enterEvaluate() {
        EVALUATING.set(true);
    }

    public static void exitEvaluate() {
        EVALUATING.set(false);
    }

    public static boolean evaluating() {
        return Boolean.TRUE.equals(EVALUATING.get());
    }

    public void setBreakpoints(String source, List<Integer> lines) {
        String key = normalizeSource(source);
        Set<Integer> set = ConcurrentHashMap.newKeySet();
        if (lines != null) {
            for (Integer line : lines) {
                if (line != null && line > 0) {
                    set.add(line);
                }
            }
        }
        breakpoints.put(key, set);
    }

    public void clearBreakpoints(String source) {
        breakpoints.put(normalizeSource(source), ConcurrentHashMap.newKeySet());
    }

    public void clearAllBreakpoints() {
        breakpoints.clear();
    }

    public void setStopOnEntry(boolean value) {
        stopOnEntry = value;
    }

    public void setStopOnPanic(boolean value) {
        stopOnPanic = value;
    }

    public void setStopOnErr(boolean value) {
        stopOnErr = value;
    }

    public boolean stopOnPanic() {
        return stopOnPanic;
    }

    public boolean stopOnErr() {
        return stopOnErr;
    }

    public Stop currentStop() {
        return currentStop;
    }

    public boolean isPaused() {
        return paused;
    }

    public List<RastaStackFrame> frames() {
        Stop stop = currentStop;
        return stop == null ? List.of() : stop.frames();
    }

    public Map<String, Object> evaluateEnvironment(int frameIndex) {
        Stop stop = currentStop;
        if (stop == null || stop.frames().isEmpty()) {
            return Map.of();
        }
        int index = Math.max(0, Math.min(frameIndex, stop.frames().size() - 1));
        LinkedHashMap<String, Object> env = new LinkedHashMap<>();
        // Outermost/top-level frame functions and imported bindings provide fallback names.
        env.putAll(stop.frames().get(stop.frames().size() - 1).locals());
        env.putAll(stop.frames().get(index).locals());
        return env;
    }

    public EvaluateResult evaluate(int frameIndex, String expression) {
        if (expression == null || expression.isBlank()) {
            throw new IllegalArgumentException("evaluate wants an expression");
        }
        Map<String, Object> env = evaluateEnvironment(frameIndex);
        enterEvaluate();
        try {
            Object value = DebugExpressionEvaluator.eval(expression, env);
            return new EvaluateResult(value, RastaValues.display(value),
                    RastaValues.typeName(value));
        } finally {
            exitEvaluate();
        }
    }

    public void requestPause() {
        if (paused) {
            return;
        }
        pauseRequested = true;
    }

    public void resumeContinue() {
        synchronized (lock) {
            stepMode = StepMode.NONE;
            resumed = true;
            lock.notifyAll();
        }
    }

    public void resumeStepIn() {
        synchronized (lock) {
            stepMode = StepMode.IN;
            stepDepth = 0;
            resumed = true;
            lock.notifyAll();
        }
    }

    public void resumeNext() {
        synchronized (lock) {
            StepMode mode = StepMode.OVER;
            int depth = currentStop == null ? 0 : currentStop.frames().size();
            stepMode = mode;
            stepDepth = depth;
            resumed = true;
            lock.notifyAll();
        }
    }

    public void resumeStepOut() {
        synchronized (lock) {
            StepMode mode = StepMode.OUT;
            int depth = currentStop == null ? 0 : currentStop.frames().size();
            stepMode = mode;
            stepDepth = depth;
            resumed = true;
            lock.notifyAll();
        }
    }

    public void terminate() {
        terminated = true;
        synchronized (lock) {
            resumed = true;
            lock.notifyAll();
        }
    }

    public boolean terminated() {
        return terminated;
    }

    private void onStatement(RastaSourceLocation location) {
        if (location == null || evaluating()) {
            return;
        }
        Thread thread = Thread.currentThread();
        Thread owner = ownerThread;
        if (owner == null) {
            ownerThread = thread;
        } else if (owner != thread) {
            return;
        }
        if (terminated) {
            throw new DebugTerminate();
        }
        lastLocation = location;
        boolean stop = false;
        String reason = "step";
        String description = null;
        if (!paused && stopOnEntry && currentStop == null) {
            stopOnEntry = false;
            stop = true;
            reason = "entry";
        }
        if (!stop && hasBreakpoint(location.source(), location.line())) {
            stop = true;
            reason = "breakpoint";
        }
        if (!stop && pauseRequested) {
            pauseRequested = false;
            stop = true;
            reason = "pause";
        }
        if (!stop && stepMode != StepMode.NONE) {
            if (stepMode == StepMode.IN) {
                stop = true;
            } else {
                int depth = RastaCallStack.capture(location).size();
                if (stepMode == StepMode.OVER && depth <= stepDepth) {
                    stop = true;
                } else if (stepMode == StepMode.OUT && depth < stepDepth) {
                    stop = true;
                }
            }
        }
        if (stop) {
            stepMode = StepMode.NONE;
            List<RastaStackFrame> frames = RastaCallStack.capture(location);
            pause(reason, description, frames);
        }
    }

    private void onPanic(RastaPanic panic) {
        if (!stopOnPanic || evaluating() || paused || terminated || panic.location() == null) {
            return;
        }
        Thread owner = ownerThread;
        if (owner != null && owner != Thread.currentThread()) {
            return;
        }
        if (owner == null) {
            ownerThread = Thread.currentThread();
        }
        pause("exception", "panic: " + panic.reason(), panic.frames());
    }

    private void onError(RastaErr error) {
        if (!stopOnErr || evaluating() || paused || terminated) {
            return;
        }
        Thread owner = ownerThread;
        if (owner != null && owner != Thread.currentThread()) {
            return;
        }
        if (owner == null) {
            ownerThread = Thread.currentThread();
        }
        RastaSourceLocation location = lastLocation;
        pause("exception", "Err(" + RastaValues.display(error.value()) + ")",
                RastaCallStack.capture(location));
    }

    private void pause(String reason, String description, List<RastaStackFrame> frames) {
        if (terminated) {
            throw new DebugTerminate();
        }
        Stop stop = new Stop(reason, description, frames);
        synchronized (lock) {
            if (terminated) {
                throw new DebugTerminate();
            }
            currentStop = stop;
            paused = true;
            resumed = false;
            if (listener != null) {
                try {
                    listener.stopped(stop);
                } catch (RuntimeException ignored) {
                    // A broken transport must not wedge the debuggee.
                }
            }
            while (!resumed && !terminated) {
                try {
                    lock.wait();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    terminated = true;
                    break;
                }
            }
            paused = false;
            currentStop = null;
            resumed = false;
            if (terminated) {
                throw new DebugTerminate();
            }
        }
    }

    private boolean hasBreakpoint(String source, int line) {
        Set<Integer> lines = breakpoints.get(normalizeSource(source));
        return lines != null && lines.contains(line);
    }

    public static String normalizeSource(String source) {
        if (source == null || source.isEmpty()) {
            return "";
        }
        try {
            if (source.startsWith("file:")) {
                return Path.of(java.net.URI.create(source)).toAbsolutePath().normalize().toString();
            }
            return Path.of(source).toAbsolutePath().normalize().toString();
        } catch (RuntimeException e) {
            return source.replace('\\', '/');
        }
    }
}
