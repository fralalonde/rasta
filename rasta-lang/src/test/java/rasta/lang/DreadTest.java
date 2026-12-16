package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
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
    void clotInSpawnWaitsForSiblingsThenBleeds() {
        String out = RastaTestSupport.output("""
                clot {
                    dread {
                        spawn { bleed "bad blood"; }
                        spawn { print("sibling done"); }
                    }
                } catch e {
                    print("caught " + e.message);
                }
                """);
        List<String> lines = Arrays.asList(out.split("\n"));
        assertEquals(List.of("sibling done", "caught bad blood"), lines);
    }

    @Test
    void uncaughtDreadClotReachesCaller() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.output("""
                        dread {
                            spawn { bleed "bad blood"; }
                        }
                        """));
        assertTrue(e.isGuestException());
        assertTrue(e.getMessage().contains("bad blood"), e.getMessage());
    }

    @Test
    void dreadsGetASnapshotNotASharedVary() {
        assertEquals(0L, RastaTestSupport.evalLong("""
                vary x = 0;
                dread {
                    spawn { x = 5; }
                }
                x
                """));
    }
}
