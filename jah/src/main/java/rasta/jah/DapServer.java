package rasta.jah;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import org.graalvm.polyglot.PolyglotException;
import rasta.lang.RastaErrors;
import rasta.lang.RastaRunner;
import rasta.lang.RastaStackFrame;
import rasta.lang.RastaValues;
import rasta.lang.debug.RastaDebugger;

/** Debug Adapter Protocol server for {@code jah debug}. */
public final class DapServer {

    private final InputStream in;
    private final OutputStream out;
    private final PrintStream log;
    private final Path cwd;
    private final Path defaultProgram;
    private final Gson gson = new Gson();
    private final Object writeLock = new Object();
    private final BlockingQueue<JsonObject> outbox = new LinkedBlockingQueue<>();
    private final Thread writerThread;
    private final RastaDebugger debugger;
    private volatile boolean running = true;
    private boolean configurationDone;
    private boolean debuggeeStarted;
    private Path programPath;
    private Thread debuggeeThread;

    private DapServer(InputStream in, OutputStream out, PrintStream log, Path cwd,
            Path defaultProgram) {
        this.in = in;
        this.out = out;
        this.log = log;
        this.cwd = cwd == null ? Path.of("").toAbsolutePath() : cwd.toAbsolutePath();
        this.defaultProgram = defaultProgram == null ? null
                : cwd.resolve(defaultProgram).normalize();
        this.programPath = this.defaultProgram;
        this.debugger = RastaDebugger.install(this::onStopped);
        this.writerThread = new Thread(this::writerLoop, "dap-writer");
        this.writerThread.setDaemon(true);
        this.writerThread.start();
    }

    public static int run(InputStream in, OutputStream out, PrintStream log, Path cwd,
            Path defaultProgram) throws IOException {
        return new DapServer(in, out, log, cwd, defaultProgram).loop();
    }

    private int loop() throws IOException {
        try {
            while (running) {
                String raw = readMessage();
                if (raw == null) {
                    break;
                }
                JsonObject message;
                try {
                    message = JsonParser.parseString(raw).getAsJsonObject();
                } catch (RuntimeException e) {
                    sendError(JsonNull.INSTANCE, -32700, "parse error: " + e.getMessage());
                    continue;
                }
                try {
                    handle(message);
                } catch (RuntimeException e) {
                    JsonElement id = message.get("id");
                    if (id != null && !id.isJsonNull()) {
                        sendError(id, -32603, String.valueOf(e.getMessage()));
                    } else if (log != null) {
                        log.println("dap: " + e.getMessage());
                    }
                }
            }
        } finally {
            debugger.terminate();
            RastaDebugger.uninstall(debugger);
            try {
                outbox.put(POISON);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            try {
                writerThread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        return 0;
    }

    private static final JsonObject POISON = new JsonObject();

    private void writerLoop() {
        try {
            while (true) {
                JsonObject message = outbox.take();
                if (message == POISON) {
                    return;
                }
                writeDirect(message);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            if (log != null) {
                log.println("dap: " + e.getMessage());
            }
        }
    }

    private void handle(JsonObject message) throws IOException {
        JsonElement id = message.get("id");
        boolean isRequest = id != null && !id.isJsonNull();
        if (!message.has("method")) {
            return;
        }
        String method = message.get("method").getAsString();
        JsonObject params = message.has("params") && message.get("params").isJsonObject()
                ? message.getAsJsonObject("params") : new JsonObject();
        switch (method) {
            case "initialize" -> {
                if (isRequest) {
                    sendResponse(id, capabilities());
                    sendEvent("initialized", new JsonObject());
                }
            }
            case "launch" -> launch(id, params);
            case "configurationDone" -> {
                configurationDone = true;
                if (isRequest) {
                    sendResponse(id, new JsonObject());
                }
                startDebuggee();
            }
            case "setBreakpoints" -> setBreakpoints(id, params);
            case "setExceptionBreakpoints" -> setExceptionBreakpoints(id, params);
            case "threads" -> {
                if (isRequest) {
                    JsonObject thread = new JsonObject();
                    thread.addProperty("id", 1);
                    thread.addProperty("name", "main");
                    JsonArray threads = new JsonArray();
                    threads.add(thread);
                    JsonObject body = new JsonObject();
                    body.add("threads", threads);
                    sendResponse(id, body);
                }
            }
            case "stackTrace" -> stackTrace(id);
            case "scopes" -> scopes(id, params);
            case "variables" -> variables(id, params);
            case "evaluate" -> evaluate(id, params);
            case "continue" -> {
                if (isRequest) {
                    JsonObject body = new JsonObject();
                    body.addProperty("allThreadsContinued", true);
                    sendResponse(id, body);
                }
                debugger.resumeContinue();
            }
            case "next" -> stepResponse(id, "next");
            case "stepIn" -> stepResponse(id, "stepIn");
            case "stepOut" -> stepResponse(id, "stepOut");
            case "pause" -> {
                debugger.requestPause();
                if (isRequest) {
                    sendResponse(id, new JsonObject());
                }
            }
            case "disconnect", "terminate" -> {
                if (isRequest) {
                    sendResponse(id, new JsonObject());
                }
                debugger.terminate();
                running = false;
            }
            default -> {
                if (isRequest) {
                    sendError(id, -32601, "method not found: " + method);
                }
            }
        }
    }

    private JsonObject capabilities() {
        JsonObject caps = new JsonObject();
        caps.addProperty("supportsConfigurationDoneRequest", true);
        caps.addProperty("supportsEvaluateForHovers", true);
        caps.addProperty("supportsTerminateRequest", true);
        caps.addProperty("supportsExceptionOptions", false);
        JsonArray filters = new JsonArray();
        JsonObject panic = new JsonObject();
        panic.addProperty("filter", "panic");
        panic.addProperty("label", "Panics and failed unwraps");
        panic.addProperty("default", true);
        filters.add(panic);
        JsonObject error = new JsonObject();
        error.addProperty("filter", "error");
        error.addProperty("label", "Err values");
        filters.add(error);
        caps.add("exceptionBreakpointFilters", filters);
        return caps;
    }

    private void launch(JsonElement id, JsonObject params) throws IOException {
        if (params.has("program") && params.get("program").isJsonPrimitive()) {
            String program = params.get("program").getAsString();
            if (!program.isBlank()) {
                Path candidate = Path.of(program);
                programPath = candidate.isAbsolute() ? candidate.normalize()
                        : cwd.resolve(candidate).normalize();
            }
        }
        if (params.has("stopOnEntry")) {
            debugger.setStopOnEntry(params.get("stopOnEntry").getAsBoolean());
        }
        if (params.has("stopOnPanic")) {
            debugger.setStopOnPanic(params.get("stopOnPanic").getAsBoolean());
        }
        if (params.has("stopOnErr")) {
            debugger.setStopOnErr(params.get("stopOnErr").getAsBoolean());
        }
        if (programPath == null || !Files.isRegularFile(programPath)) {
            sendError(id, -32000, "program not found: "
                    + (programPath == null ? "<none>" : programPath));
            return;
        }
        sendResponse(id, new JsonObject());
        if (configurationDone) {
            startDebuggee();
        }
    }

    private void setBreakpoints(JsonElement id, JsonObject params) throws IOException {
        JsonObject source = params.getAsJsonObject("source");
        String path = source != null && source.has("path")
                ? source.get("path").getAsString() : null;
        List<Integer> lines = new ArrayList<>();
        JsonArray requested = params.getAsJsonArray("breakpoints");
        if (requested != null) {
            for (JsonElement element : requested) {
                JsonObject bp = element.getAsJsonObject();
                if (bp.has("line")) {
                    lines.add(bp.get("line").getAsInt());
                }
            }
        }
        if (path != null) {
            debugger.setBreakpoints(path, lines);
        }
        JsonArray verified = new JsonArray();
        for (int line : lines) {
            JsonObject bp = new JsonObject();
            bp.addProperty("verified", true);
            bp.addProperty("line", line);
            verified.add(bp);
        }
        JsonObject body = new JsonObject();
        body.add("breakpoints", verified);
        sendResponse(id, body);
    }

    private void setExceptionBreakpoints(JsonElement id, JsonObject params) throws IOException {
        JsonArray filters = params.getAsJsonArray("filters");
        boolean panic = false;
        boolean error = false;
        if (filters != null) {
            for (JsonElement element : filters) {
                String filter = element.getAsString();
                if ("panic".equals(filter) || "all".equals(filter)) {
                    panic = true;
                }
                if ("error".equals(filter) || "err".equals(filter) || "all".equals(filter)) {
                    error = true;
                }
            }
        }
        debugger.setStopOnPanic(panic);
        debugger.setStopOnErr(error);
        sendResponse(id, new JsonObject());
    }

    private void stepResponse(JsonElement id, String kind) throws IOException {
        JsonObject body = new JsonObject();
        sendResponse(id, body);
        switch (kind) {
            case "next" -> debugger.resumeNext();
            case "stepIn" -> debugger.resumeStepIn();
            default -> debugger.resumeStepOut();
        }
    }

    private void stackTrace(JsonElement id) throws IOException {
        RastaDebugger.Stop stop = debugger.currentStop();
        JsonArray framesJson = new JsonArray();
        int total = 0;
        if (stop != null) {
            List<RastaStackFrame> frames = stop.frames();
            total = frames.size();
            for (int i = 0; i < frames.size(); i++) {
                RastaStackFrame frame = frames.get(i);
                JsonObject json = new JsonObject();
                json.addProperty("id", i + 1);
                json.addProperty("name", frame.function());
                rasta.lang.RastaSourceLocation location = frame.location();
                int line = 1;
                int column = 1;
                if (location != null) {
                    line = Math.max(1, location.line());
                    column = Math.max(1, location.column());
                    JsonObject source = new JsonObject();
                    String sourceName = location.source();
                    String name = sourceName == null ? "<unknown>" : sourceName;
                    try {
                        if (sourceName != null && !sourceName.startsWith("std/")
                                && !sourceName.startsWith("std\\")) {
                            Path sourcePath = Path.of(sourceName);
                            name = sourcePath.getFileName() == null ? sourceName
                                    : sourcePath.getFileName().toString();
                            if (Files.exists(sourcePath)) {
                                source.addProperty("path", sourcePath.toAbsolutePath().normalize()
                                        .toString());
                            }
                        }
                    } catch (RuntimeException ignored) {
                        // Keep the raw source label.
                    }
                    source.addProperty("name", name);
                    json.add("source", source);
                }
                json.addProperty("line", line);
                json.addProperty("column", column);
                framesJson.add(json);
            }
        }
        JsonObject body = new JsonObject();
        body.add("stackFrames", framesJson);
        body.addProperty("totalFrames", total);
        sendResponse(id, body);
    }

    private void scopes(JsonElement id, JsonObject params) throws IOException {
        int frameId = params.has("frameId") ? params.get("frameId").getAsInt() : 1;
        int frameIndex = Math.max(0, frameId - 1);
        JsonArray scopes = new JsonArray();
        JsonObject locals = new JsonObject();
        locals.addProperty("name", "Locals");
        locals.addProperty("variablesReference", frameIndex + 1);
        locals.addProperty("expensive", false);
        scopes.add(locals);
        JsonObject body = new JsonObject();
        body.add("scopes", scopes);
        sendResponse(id, body);
    }

    private void variables(JsonElement id, JsonObject params) throws IOException {
        int reference = params.has("variablesReference")
                ? params.get("variablesReference").getAsInt() : 0;
        JsonArray variables = new JsonArray();
        if (reference > 0) {
            RastaDebugger.Stop stop = debugger.currentStop();
            if (stop != null && reference - 1 < stop.frames().size()) {
                Map<String, Object> locals = mergeEvalLocals(stop, reference - 1);
                for (Map.Entry<String, Object> entry : locals.entrySet()) {
                    JsonObject variable = new JsonObject();
                    variable.addProperty("name", entry.getKey());
                    variable.addProperty("value", RastaValues.display(entry.getValue()));
                    variable.addProperty("type", RastaValues.typeName(entry.getValue()));
                    variable.addProperty("variablesReference", 0);
                    variables.add(variable);
                }
            }
        }
        JsonObject body = new JsonObject();
        body.add("variables", variables);
        sendResponse(id, body);
    }

    private static Map<String, Object> mergeEvalLocals(RastaDebugger.Stop stop, int frameIndex) {
        java.util.LinkedHashMap<String, Object> env = new java.util.LinkedHashMap<>();
        env.putAll(stop.frames().get(stop.frames().size() - 1).locals());
        env.putAll(stop.frames().get(frameIndex).locals());
        return env;
    }

    private void evaluate(JsonElement id, JsonObject params) throws IOException {
        String expression = params.has("expression") ? params.get("expression").getAsString() : "";
        int frameId = params.has("frameId") ? params.get("frameId").getAsInt() : 1;
        try {
            RastaDebugger.EvaluateResult result = debugger.evaluate(frameId - 1, expression);
            JsonObject body = new JsonObject();
            body.addProperty("result", result.display());
            body.addProperty("type", result.type());
            body.addProperty("variablesReference", 0);
            sendResponse(id, body);
        } catch (RuntimeException e) {
            sendError(id, -32000, String.valueOf(e.getMessage()));
        }
    }

    private void startDebuggee() {
        if (debuggeeStarted) {
            return;
        }
        if (programPath == null || !Files.isRegularFile(programPath)) {
            return;
        }
        debuggeeStarted = true;
        Path program = programPath;
        debuggeeThread = new Thread(() -> runDebuggee(program), "rasta-debuggee");
        debuggeeThread.setDaemon(true);
        debuggeeThread.start();
    }

    private void runDebuggee(Path program) {
        try {
            String code = Files.readString(program, StandardCharsets.UTF_8);
            OutputStream stdout = new DapOutput(false);
            OutputStream stderr = new DapOutput(true);
            RastaRunner.runSource(code, program.toString(), stdout, stderr);
            stdout.flush();
            stderr.flush();
            if (!debugger.terminated()) {
                sendEvent("terminated", new JsonObject());
            }
        } catch (RastaDebugger.DebugTerminate e) {
            // Client terminated the session.
        } catch (PolyglotException e) {
            if (!debugger.terminated()) {
                try {
                    sendOutput("stderr", RastaErrors.format(e) + "\n");
                } catch (IOException ignored) {
                    // pipe closed
                }
                sendEventQuiet("terminated", new JsonObject());
            }
        } catch (Throwable e) {
            if (!debugger.terminated()) {
                try {
                    sendOutput("stderr", String.valueOf(e) + "\n");
                } catch (IOException ignored) {
                    // pipe closed
                }
                sendEventQuiet("terminated", new JsonObject());
            }
        }
    }

    private void onStopped(RastaDebugger.Stop stop) {
        JsonObject body = new JsonObject();
        body.addProperty("reason", stop.reason());
        if (stop.description() != null) {
            body.addProperty("description", stop.description());
        }
        body.addProperty("threadId", 1);
        body.addProperty("allThreadsStopped", true);
        sendEventQuiet("stopped", body);
    }

    private void sendOutput(String category, String text) throws IOException {
        JsonObject body = new JsonObject();
        body.addProperty("category", category);
        body.addProperty("output", text);
        sendEvent("output", body);
    }

    private final class DapOutput extends OutputStream {
        private final boolean error;
        private final ByteArrayOutputStream pending = new ByteArrayOutputStream();

        DapOutput(boolean error) {
            this.error = error;
        }

        @Override
        public void write(int b) throws IOException {
            if (b == '\n') {
                flush();
                return;
            }
            if (b != '\r') {
                pending.write(b);
            }
        }

        @Override
        public void flush() throws IOException {
            if (pending.size() == 0) {
                return;
            }
            String text = pending.toString(StandardCharsets.UTF_8);
            pending.reset();
            sendOutput(error ? "stderr" : "stdout", text + "\n");
        }
    }

    private void sendEvent(String event, JsonObject body) throws IOException {
        JsonObject message = new JsonObject();
        message.addProperty("jsonrpc", "2.0");
        message.addProperty("method", event);
        message.add("params", body);
        write(message);
    }

    private void sendEventQuiet(String event, JsonObject body) {
        try {
            sendEvent(event, body);
        } catch (IOException e) {
            if (log != null) {
                log.println("dap: " + e.getMessage());
            }
        }
    }

    private void sendResponse(JsonElement id, JsonObject result) throws IOException {
        JsonObject message = new JsonObject();
        message.addProperty("jsonrpc", "2.0");
        message.add("id", id);
        message.add("result", result);
        write(message);
    }

    private void sendError(JsonElement id, int code, String message) throws IOException {
        JsonObject error = new JsonObject();
        error.addProperty("code", code);
        error.addProperty("message", message);
        JsonObject response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        response.add("id", id == null ? JsonNull.INSTANCE : id);
        response.add("error", error);
        write(response);
    }

    private void write(JsonObject message) throws IOException {
        try {
            outbox.put(message);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted writing DAP message", e);
        }
    }

    private void writeDirect(JsonObject message) throws IOException {
        String body = gson.toJson(message);
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        byte[] header = ("Content-Length: " + bytes.length + "\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII);
        synchronized (writeLock) {
            out.write(header);
            out.write(bytes);
            out.flush();
        }
    }

    private String readMessage() throws IOException {
        int length = -1;
        StringBuilder line = new StringBuilder();
        while (true) {
            int b = in.read();
            if (b < 0) {
                return null;
            }
            if (b == '\r') {
                continue;
            }
            if (b == '\n') {
                String header = line.toString();
                line.setLength(0);
                if (header.isEmpty()) {
                    break;
                }
                int colon = header.indexOf(':');
                if (colon > 0 && "content-length".equalsIgnoreCase(
                        header.substring(0, colon).trim())) {
                    length = Integer.parseInt(header.substring(colon + 1).trim());
                }
            } else {
                line.append((char) b);
            }
        }
        if (length < 0) {
            return null;
        }
        byte[] body = in.readNBytes(length);
        if (body.length != length) {
            return null;
        }
        return new String(body, StandardCharsets.UTF_8);
    }
}
