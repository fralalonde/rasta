package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;

class JavaFfiTest {

    @Test
    void constructsCallsAndReadsJavaValues() {
        String out = RastaTestSupport.output("""
                let sb = javaClass("java.lang.StringBuilder").new("one");
                let more = sb.append(" love");
                print(more.toString());
                print(sb.reflect().kind);
                print(javaClass("java.lang.Math").max(3, 9));
                """);
        assertEquals("one love\nforeign\n9", out);
    }

    @Test
    void instanceMethodsAndOverloadsWork() {
        String out = RastaTestSupport.output("""
                let xs = javaClass("java.util.ArrayList").new();
                xs.add("one");
                xs.add("two");
                print(xs.size());
                print(xs.get(1));
                """);
        assertEquals("2\ntwo", out);
    }

    @Test
    void checkedExceptionsBecomeErrValues() {
        String out = RastaTestSupport.output("""
                let r = javaClass("java.lang.Class").forName("no.such.Class");
                match r {
                    Err(e) => print(e.getMessage()),
                    ok => print(ok),
                }
                """);
        assertEquals("no.such.Class", out);
        assertTrue(RastaTestSupport.output("""
                let r = javaClass("java.lang.Class").forName("no.such.Class");
                print(r);
                """).startsWith("Err(java.lang.ClassNotFoundException"), "expected Err payload");

        PolyglotException panic = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.output("javaClass(\"java.lang.Class\").forName(\"no.such.Class\")!"));
        assertTrue(panic.isGuestException());
        assertTrue(panic.getMessage().contains("ClassNotFoundException"), panic.getMessage());
    }

    @Test
    void runtimeExceptionsPanicByDefaultAndQuestionCatches() {
        PolyglotException panic = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.output("print(javaClass(\"java.lang.Integer\").parseInt(\"nope\"));"));
        assertTrue(panic.isGuestException());
        assertTrue(panic.getMessage().contains("NumberFormatException"), panic.getMessage());

        String out = RastaTestSupport.output("""
                let r = javaClass("java.lang.Integer").parseInt("nope")?;
                match r {
                    Err(e) => print(e.getMessage()),
                    ok => print(ok),
                }
                print(javaClass("java.lang.Integer").parseInt("7")?);
                """);
        assertTrue(out.startsWith("For input string: \"nope\"\n7"), out);
    }

    @Test
    void bangUnwrapsSuccessAndPanicsOnCheckedException() {
        assertEquals(42L, RastaTestSupport.evalLong("""
                javaClass("java.lang.Integer").parseInt("42")!
                """));
        PolyglotException panic = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("javaClass(\"java.lang.Class\").forName(\"no.such.Class\")!"));
        assertTrue(panic.getMessage().contains("ClassNotFoundException"), panic.getMessage());
    }

    @Test
    void nullMapsToUnitAndUnitPassesAsNull() {
        String out = RastaTestSupport.output("""
                let m = javaClass("java.util.HashMap").new();
                print(m.get("missing"));
                m.put("one", "love");
                print(m.get("one"));
                """);
        assertEquals("()\nlove", out);
    }
}
