package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;

class DreadTest {

    @Test
    void dreadRunsAllAndJoinsBeforeMovingOn() {
        String out = RastaTestSupport.output("""
                dread {
                    spawn { print("one"); }
                    spawn { print("two"); }
                    spawn { print("three"); }
                }
                print("done");
                """);
        List<String> lines = Arrays.asList(out.split("\n"));
        assertEquals(4, lines.size(), out);
        List<String> gang = lines.subList(0, 3);
        gang.sort(String::compareTo);
        assertEquals(List.of("one", "three", "two"), gang);
        assertEquals("done", lines.get(3));
    }

    @Test
    void panicInSpawnWaitsForSiblingsThenReachesCaller() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PolyglotException e = assertThrows(PolyglotException.class, () -> {
            try (Context context = Context.newBuilder(RastaLanguage.ID)
                    .out(out)
                    .err(out)
                    .option("engine.WarnInterpreterOnly", "false")
                    .build()) {
                context.eval(RastaLanguage.ID, """
                        dread {
                            spawn { panic("bad blood"); }
                            spawn { print("sibling done"); }
                        }
                        """);
            }
        });
        assertEquals("sibling done", out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim());
        assertTrue(e.getMessage().contains("bad blood"), e.getMessage());
    }

    @Test
    void uncaughtDreadPanicReachesCaller() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.output("""
                        dread {
                            spawn { panic("bad blood"); }
                        }
                        """));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("bad blood"), e.getMessage());
    }

    @Test
    void dreadsGetASnapshotNotASharedMut() {
        assertEquals(0L, RastaTestSupport.evalLong("""
                mut x = 0;
                dread {
                    spawn { x = 5; }
                }
                x
                """));
    }
}
