package rasta.lang;

import java.util.concurrent.ConcurrentLinkedQueue;

/** Native unbounded Rasta channel: blocking send/receive without Java FFI reflection. */
public final class RastaChannel {

    private final ConcurrentLinkedQueue<Object> queue = new ConcurrentLinkedQueue<>();
    private final Object waitLock = new Object();

    private final RastaCallable putMethod = new RastaCallable() {
        @Override
        public String name() {
            return "put";
        }

        @Override
        public Object call(Object[] callArgs) {
            if (callArgs.length - 1 != 1) {
                throw new RastaPanic("put wants 1 args, got " + (callArgs.length - 1));
            }
            return put(callArgs[1]);
        }
    };

    private final RastaCallable sendMethod = new RastaCallable() {
        @Override
        public String name() {
            return "send";
        }

        @Override
        public Object call(Object[] callArgs) {
            if (callArgs.length - 1 != 1) {
                throw new RastaPanic("send wants 1 args, got " + (callArgs.length - 1));
            }
            return put(callArgs[1]);
        }
    };

    private final RastaCallable takeMethod = new RastaCallable() {
        @Override
        public String name() {
            return "take";
        }

        @Override
        public Object call(Object[] callArgs) {
            if (callArgs.length - 1 != 0) {
                throw new RastaPanic("take wants 0 args, got " + (callArgs.length - 1));
            }
            return take();
        }
    };

    private final RastaCallable recvMethod = new RastaCallable() {
        @Override
        public String name() {
            return "recv";
        }

        @Override
        public Object call(Object[] callArgs) {
            if (callArgs.length - 1 != 0) {
                throw new RastaPanic("recv wants 0 args, got " + (callArgs.length - 1));
            }
            return take();
        }
    };

    public Object put(Object value) {
        queue.offer(value);
        synchronized (waitLock) {
            waitLock.notify();
        }
        return RastaValues.UNIT;
    }

    public Object take() {
        Object value = queue.poll();
        if (value != null) {
            return value;
        }
        for (int spin = 0; spin < 2048; spin++) {
            if (Thread.interrupted()) {
                throw new RastaPanic("channel take interrupted");
            }
            Thread.onSpinWait();
            value = queue.poll();
            if (value != null) {
                return value;
            }
        }
        synchronized (waitLock) {
            while ((value = queue.poll()) == null) {
                try {
                    waitLock.wait();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RastaPanic("channel take interrupted");
                }
            }
            return value;
        }
    }

    public RastaCallable method(String field) {
        return switch (field) {
            case "put" -> putMethod;
            case "send" -> sendMethod;
            case "take" -> takeMethod;
            case "recv" -> recvMethod;
            default -> null;
        };
    }
}
