package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RustFfiTest {

    private static final String CRATE = "examples/rust-ffi/native";

    @BeforeAll
    static void requireBuiltCrate() {
        boolean built = false;
        for (Path cursor = Path.of("").toAbsolutePath(); cursor != null; cursor = cursor.getParent()) {
            if (Files.isDirectory(cursor.resolve("examples").resolve("rust-ffi").resolve("native"))) {
                Path root = cursor;
                try {
                    built = Files.walk(root.resolve(CRATE).resolve("target"))
                            .filter(Files::isRegularFile)
                            .anyMatch(path -> {
                                String name = path.getFileName().toString();
                                return name.endsWith(".so") || name.endsWith(".dylib") || name.endsWith(".dll");
                            });
                } catch (Exception ignored) {
                    built = false;
                }
                break;
            }
        }
        Assumptions.assumeTrue(built, "Rust cdylib is not built; run python3 scripts/build_rust_ffi.py");
    }

    @Test
    void callsFunctionsChecksErrorsAndUsesHandles() {
        String out = RastaTestSupport.output("""
                let lib = rustLibrary("examples/rust-ffi/native");
                print(lib.add(20, 22));
                print(lib.greet("Rasta"));
                print(lib.mix(7, 0.5, true));
                print(lib.mix(7, 0.5, false));
                print(lib.noop());
                print(lib.not(true));
                match lib.checkedDivide(10, 2) {
                    Err(message) => print("bad: " + message),
                    value => print(value),
                }
                match lib.checkedDivide(10, 0) {
                    Err(message) => print("err: " + message),
                    value => print(value),
                }
                let counter = lib.counterNew(10);
                print(lib.counterAdd(counter, 5));
                print(lib.counterValue(counter));
                print(counter.release());
                print(counter.release());
                """);
        assertEquals("""
                42
                One love, Rasta
                7.5
                7
                ()
                false
                5
                err: divide by zero
                15
                15
                true
                false""", out);
    }

    @Test
    void releasedHandleCannotBeUsedAgain() {
        PolyglotException panic = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.output("""
                        let lib = rustLibrary("examples/rust-ffi/native");
                        let counter = lib.counterNew(1);
                        counter.release();
                        print(lib.counterValue(counter));
                        """));
        assertTrue(panic.getMessage().contains("released handle"), panic.getMessage());
    }

    @Test
    void rustPanicMapsToRastaPanic() {
        PolyglotException panic = assertThrows(PolyglotException.class, () ->
                RastaTestSupport.output("""
                        let lib = rustLibrary("examples/rust-ffi/native");
                        print(lib.panicIfZero(0));
                        """));
        assertTrue(panic.isGuestException());
        assertTrue(panic.getMessage().contains("zero is not allowed"), panic.getMessage());
    }

    @Test
    void rustRecoverableErrorCanUnwrapOrPropagate() {
        assertThrows(PolyglotException.class, () ->
                RastaTestSupport.output("""
                        let lib = rustLibrary("examples/rust-ffi/native");
                        print(lib.checkedDivide(1, 0)!);
                        """));
        assertEquals("recovered", RastaTestSupport.output("""
                let lib = rustLibrary("examples/rust-ffi/native");
                fn quotient(a: Int, b: Int) {
                    let value = lib.checkedDivide(a, b)?;
                    value
                }
                match quotient(9, 0) {
                    Err(message) => print("recovered"),
                    value => print(value),
                }
                """).trim());
    }
}
