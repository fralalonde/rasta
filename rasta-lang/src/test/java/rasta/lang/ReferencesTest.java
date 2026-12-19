package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Parser;
import rasta.lang.parser.RastaSyntaxException;
import rasta.lang.types.TypeChecker;

class ReferencesTest {

    private void check(String code) {
        var program = new Parser(new Lexer(code, "t.rasta").tokenize(), "t.rasta")
                .parseProgram();
        TypeChecker.check(program, "t.rasta");
    }

    private RastaSyntaxException error(String code) {
        return assertThrows(RastaSyntaxException.class, () -> check(code));
    }

    @Test
    void explicitCellsReadWriteAndAlias() {
        String code = """
                let cell: ref Int = ref 1;
                print(cell.get());
                cell.set(cell.get() + 40);
                print(cell.get());
                let alias = cell;
                alias.set(9);
                print(cell.get());
                let other = ref 9;
                print(cell == alias);
                print(cell == other);
                let original = 7;
                let copy = ref original;
                copy.set(12);
                print(original + copy.get());
                let cellText = ref "one";
                cellText.set("love");
                print(cellText.get());
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                1
                41
                9
                true
                false
                19
                love""", RastaTestSupport.output(code));
    }

    @Test
    void referencesWorkAcrossFunctionsClosuresAndGenerics() {
        String code = """
                fn bump(c: ref Int) -> () {
                    c.set(c.get() + 1);
                }
                fn set<T>(c: ref T, value: T) -> () {
                    c.set(value);
                }
                fn read<T>(c: ref T) -> T { c.get() }
                let counter = ref 0;
                let inc = fn() { counter.set(counter.get() + 1); };
                inc();
                inc();
                bump(counter);
                print(counter.get());
                set(counter, 10);
                print(read(counter));
                set(ref "x", "ready");
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                3
                10""", RastaTestSupport.output(code));
    }

    @Test
    void referencesHoldCompositesAndReportRefType() {
        String code = """
                struct Holder { cell: ref Int }
                union Option<T> { Some(T), None }
                let box: ref Option<Int> = ref Option.Some(7);
                match box.get() {
                    Option.Some(value) => print(value),
                    Option.None => print(0),
                }
                box.set(Option.None);
                match box.get() {
                    Option.Some(value) => print(value),
                    Option.None => print(0),
                }
                let tupleCell = ref (1, 2);
                tupleCell.set((3, 4));
                print(tupleCell.get().1);
                let holder = Holder { cell: ref 5 };
                holder.cell.set(holder.cell.get() + 1);
                print(holder.cell.get());
                let plain = ref 42;
                print(plain is ref Int);
                print(plain is ref Text);
                print(plain.reflect().kind);
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                7
                0
                4
                6
                true
                false
                ref""", RastaTestSupport.output(code));
    }

    @Test
    void mutabilityAndCaptureRulesAreExplicit() {
        String code = """
                let cell = ref 0;
                cell.set(1);
                mut binding = ref 10;
                binding.set(11);
                binding = ref 20;
                print(cell.get());
                print(binding.get());

                mut x = 0;
                let shared = ref 0;
                dread {
                    spawn {
                        x = 5;
                        shared.set(7);
                    }
                }
                print(x);
                print(shared.get());
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                1
                20
                0
                7""", RastaTestSupport.output(code));

        RastaSyntaxException immutable = error("""
                let cell = ref 1;
                cell = ref 2;
                """);
        assertTrue(immutable.getMessage().contains("cell is immutable"),
                immutable.getMessage());
    }

    @Test
    void referenceDiagnosticsRejectBadOperations() {
        RastaSyntaxException getNonRef = error("""
                let x = 1;
                x.get()
                """);
        assertTrue(getNonRef.getMessage().contains("no field .get on Int"),
                getNonRef.getMessage());

        RastaSyntaxException setNonRef = error("""
                let x = 1;
                x.set(2);
                """);
        assertTrue(setNonRef.getMessage().contains("no field .set on Int"),
                setNonRef.getMessage());

        RastaSyntaxException valueType = error("""
                let cell = ref 1;
                cell.set("no");
                """);
        assertTrue(valueType.getMessage().contains(
                "argument 1 of cell.set: expected Int, got Text"), valueType.getMessage());

        RastaSyntaxException annotation = error("""
                let cell: ref Int = ref "no";
                """);
        assertTrue(annotation.getMessage().contains("expected Int, got Text"),
                annotation.getMessage());

        RastaSyntaxException invariant = error("""
                let cell: ref Int = ref 1;
                let wide: ref (Int | Text) = cell;
                """);
        assertTrue(invariant.getMessage().startsWith("t.rasta:2:"),
                invariant.getMessage());
        assertTrue(invariant.getMessage().contains("expected Int, got Text"),
                invariant.getMessage());

        RastaSyntaxException unbound = error("""
                missing.get()
                """);
        assertTrue(unbound.getMessage().contains("unbound: missing"),
                unbound.getMessage());
    }
}
