package rasta.lang;

import java.util.concurrent.atomic.AtomicLong;

/** Native Rasta integer atomic cell for counters shared across dreads. */
public final class RastaAtomic {

    private final AtomicLong value;

    public RastaAtomic(long initial) {
        this.value = new AtomicLong(initial);
    }

    public long get() {
        return value.get();
    }

    public long incrementAndGet() {
        return value.incrementAndGet();
    }

    public long addAndGet(long delta) {
        return value.addAndGet(delta);
    }

    private final RastaCallable getMethod = new RastaCallable() {
        @Override
        public String name() {
            return "get";
        }

        @Override
        public Object call(Object[] callArgs) {
            if (callArgs.length - 1 != 0) {
                throw new RastaPanic("get wants 0 args, got " + (callArgs.length - 1));
            }
            return get();
        }
    };

    private final RastaCallable incrementAndGetMethod = new RastaCallable() {
        @Override
        public String name() {
            return "incrementAndGet";
        }

        @Override
        public Object call(Object[] callArgs) {
            if (callArgs.length - 1 != 0) {
                throw new RastaPanic("incrementAndGet wants 0 args, got " + (callArgs.length - 1));
            }
            return incrementAndGet();
        }
    };

    private final RastaCallable addAndGetMethod = new RastaCallable() {
        @Override
        public String name() {
            return "addAndGet";
        }

        @Override
        public Object call(Object[] callArgs) {
            if (callArgs.length - 1 != 1) {
                throw new RastaPanic("addAndGet wants 1 args, got " + (callArgs.length - 1));
            }
            return addAndGet(RastaValues.asInt(callArgs[1], "addAndGet"));
        }
    };

    public RastaCallable method(String field) {
        return switch (field) {
            case "get" -> getMethod;
            case "incrementAndGet" -> incrementAndGetMethod;
            case "addAndGet" -> addAndGetMethod;
            default -> null;
        };
    }
}
