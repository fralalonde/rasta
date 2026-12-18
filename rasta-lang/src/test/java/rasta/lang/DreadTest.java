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
    void nativeChannelsAndAtomicsWorkAcrossDreads() {
        assertEquals(15L, RastaTestSupport.evalLong("""
                let ch = channel();
                let count = atomic(0);
                dread {
                    spawn { count.addAndGet(1); ch.put(2); }
                    spawn { count.addAndGet(2); ch.put(3); }
                    spawn { count.addAndGet(3); ch.put(4); }
                }
                ch.take() + ch.take() + ch.take() + count.get()
                """));
    }

    @Test
    void extractedAtomicMethodsStayBoundToTheirOwnCell() {
        assertEquals(142L, RastaTestSupport.evalLong("""
                let first = atomic(10);
                let second = atomic(100);
                let increment = first.incrementAndGet;
                let add = second.addAndGet;
                let read = first.get;
                increment();
                add(20);
                read() + first.get() + second.get()
                """));
        PolyglotException error = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.evalLong("atomic(0).addAndGet()"));
        assertTrue(error.getMessage().contains("addAndGet wants 1 args, got 0"), error.getMessage());
    }

    @Test
    void spawnLocalDeclarationsAreIsolated() {
        assertEquals(200L, RastaTestSupport.evalLong("""
                let out = channel();
                dread {
                    spawn {
                        mut total = 0;
                        mut i = 0;
                        while i < 100 { total = total + 1; i = i + 1; }
                        out.put(total);
                    }
                    spawn {
                        mut total = 0;
                        mut i = 0;
                        while i < 100 { total = total + 1; i = i + 1; }
                        out.put(total);
                    }
                }
                out.take() + out.take()
                """));
    }

    @Test
    void spawnPatternBindingsStayIsolated() {
        assertEquals(46L, RastaTestSupport.evalLong("""
                let first = (1, 2);
                let second = (3, 4);
                let out = channel();
                dread {
                    spawn { match first { (a, b) => out.put(a * 10 + b) } }
                    spawn { match second { (a, b) => out.put(a * 10 + b) } }
                }
                let x = out.take();
                let y = out.take();
                x + y
                """));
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
