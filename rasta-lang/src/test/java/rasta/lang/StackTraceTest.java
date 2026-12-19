package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.junit.jupiter.api.Test;

class StackTraceTest {

    private record FrameData(String function, String location, Map<String, Object> locals) {
    }

    private record PanicData(String message, String reason, String location,
            List<FrameData> frames, String formatted) {
    }

    private PanicData capture(String code) throws java.io.IOException {
        try (Context context = Context.newBuilder(RastaLanguage.ID)
                .option("engine.WarnInterpreterOnly", "false")
                .build()) {
            Source source = Source.newBuilder(RastaLanguage.ID, code, "stack.rasta").build();
            try {
                context.eval(source);
            } catch (PolyglotException e) {
                assertTrue(e.isGuestException(), e.getMessage());
                Value guest = e.getGuestObject();
                if (guest == null) {
                    return new PanicData(e.getMessage(), null, null, List.of(),
                            RastaErrors.format(e));
                }
                String reason = guest.getMember("reason").asString();
                String location = stringMember(guest, "location");
                Value framesValue = guest.getMember("frames");
                List<FrameData> frames = new ArrayList<>();
                for (long i = 0; i < framesValue.getArraySize(); i++) {
                    Value frame = framesValue.getArrayElement(i);
                    String function = frame.getMember("function").asString();
                    String frameLocation = stringMember(frame, "location");
                    Value localsValue = frame.getMember("locals");
                    Map<String, Object> locals = new LinkedHashMap<>();
                    Set<String> keys = localsValue.getMemberKeys();
                    for (String key : keys) {
                        locals.put(key, plainValue(localsValue.getMember(key)));
                    }
                    frames.add(new FrameData(function, frameLocation, locals));
                }
                return new PanicData(e.getMessage(), reason, location, frames,
                        RastaErrors.format(e));
            }
            throw new AssertionError("expected a panic");
        }
    }

    private static String stringMember(Value value, String member) {
        Value result = value.getMember(member);
        return result.isString() ? result.asString() : null;
    }

    private static Object plainValue(Value value) {
        if (value.isString()) {
            return value.asString();
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        if (value.isNumber()) {
            long asLong = value.asLong();
            if (value.asDouble() == asLong) {
                return asLong;
            }
            return value.asDouble();
        }
        return value.toString();
    }

    @Test
    void panicCarriesLocationFramesAndLocals() throws Exception {
        PanicData panic = capture("""
                fn inner(x: Int) {
                    let local = x + 1;
                    panic("boom " + local)
                }
                fn outer() {
                    let y = 2;
                    inner(y)
                }
                outer()
                """);
        assertEquals("boom 3", panic.reason());
        assertTrue(panic.location().startsWith("stack.rasta:3:"), panic.location());
        assertEquals("inner", panic.frames().get(0).function());
        assertEquals("outer", panic.frames().get(1).function());
        assertEquals("<top-level>", panic.frames().get(2).function());
        assertTrue(panic.frames().get(1).location().startsWith("stack.rasta:7:"),
                panic.frames().get(1).location());
        assertTrue(panic.frames().get(2).location().startsWith("stack.rasta:9:"),
                panic.frames().get(2).location());
        assertEquals(2L, panic.frames().get(0).locals().get("x"));
        assertEquals(3L, panic.frames().get(0).locals().get("local"));
        assertEquals(2L, panic.frames().get(1).locals().get("y"));
        assertTrue(panic.message().contains("boom 3"), panic.message());
        assertTrue(panic.message().contains("at inner (stack.rasta:3:"), panic.message());
        assertTrue(panic.message().contains("at outer (stack.rasta:7:"), panic.message());
        assertTrue(panic.message().contains("at <top-level> (stack.rasta:9:"), panic.message());
        assertTrue(panic.formatted().startsWith("panic: boom 3\n"), panic.formatted());
        assertTrue(panic.formatted().contains("at inner (stack.rasta:3:"), panic.formatted());
    }

    @Test
    void runtimeDefectsCarryTheirOwnPanicSite() throws Exception {
        PanicData divide = capture("""
                fn divideZero(n: Int) {
                    let d = n - n;
                    10 / d
                }
                divideZero(4)
                """);
        assertEquals("divide by zero", divide.reason());
        assertTrue(divide.location().startsWith("stack.rasta:3:"), divide.location());
        assertEquals("divideZero", divide.frames().get(0).function());
        assertEquals("<top-level>", divide.frames().get(1).function());

        PanicData unwrap = capture("""
                Err("nope")!
                """);
        assertEquals("nope", unwrap.reason());
        assertTrue(unwrap.location().startsWith("stack.rasta:1:"), unwrap.location());
        assertEquals("<top-level>", unwrap.frames().get(0).function());
    }

    @Test
    void builtinsAndMatchPanicsAttachCallSiteLocations() throws Exception {
        PanicData builtin = capture("""
                panic("builtin boom")
                """);
        assertEquals("builtin boom", builtin.reason());
        assertTrue(builtin.location().startsWith("stack.rasta:1:"), builtin.location());
        assertEquals("<top-level>", builtin.frames().get(0).function());

        PanicData succ = capture("""
                enum Tide { Low, High }
                succ(High)
                """);
        assertTrue(succ.reason().contains("last Tide"), succ.reason());
        assertTrue(succ.location().startsWith("stack.rasta:2:"), succ.location());

        PanicData match = capture("""
                match 1 { 0 => 1 }
                """);
        assertEquals("match: no arm matched", match.reason());
        assertTrue(match.location().startsWith("stack.rasta:1:"), match.location());
    }

    @Test
    void dreadChildPanicKeepsChildFrames() throws Exception {
        PanicData panic = capture("""
                fn child() {
                    panic("child boom")
                }
                dread {
                    spawn { child(); }
                }
                """);
        assertTrue(panic.message().contains("child boom"), panic.message());
        assertTrue(panic.message().contains("at child (stack.rasta:2:"), panic.message());
        assertFalse(panic.message().isBlank());
    }

    @Test
    void uncheckedJavaRuntimePanicsCarryLocationAndFrames() throws Exception {
        try (Context context = Context.newBuilder(RastaLanguage.ID)
                .option("engine.WarnInterpreterOnly", "false")
                .build()) {
            Source source = Source.newBuilder(RastaLanguage.ID, """
                    fn parseBad() {
                        javaClass("java.lang.Integer").parseInt("nope")
                    }
                    parseBad()
                    """, "stack.rasta").build();
            PolyglotException error = assertThrows(PolyglotException.class,
                    () -> context.eval(source));
            assertTrue(error.getMessage().contains("NumberFormatException"), error.getMessage());
            assertTrue(error.getMessage().contains("at parseBad (stack.rasta:2:"),
                    error.getMessage());
            assertTrue(error.getMessage().contains("at <top-level> (stack.rasta:4:"),
                    error.getMessage());
        }
    }
}
