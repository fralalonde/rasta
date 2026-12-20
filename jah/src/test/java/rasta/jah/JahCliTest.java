package rasta.jah;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JahCliTest {

    @TempDir
    Path dir;

    private record Result(int code, String out, String err) {
    }

    private Result run(Path cwd, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = Jah.run(args,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8),
                cwd);
        return new Result(code,
                out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim(),
                err.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim());
    }

    @Test
    void newScaffoldsKdlProjectThenRunCheckWork() throws Exception {
        Result made = run(dir, "new", "myapp");
        assertEquals(0, made.code(), made.err());
        assertTrue(made.out().contains("made myapp"), made.out());

        Path app = dir.resolve("myapp");
        assertTrue(Files.isRegularFile(app.resolve("Jahfile")));
        assertTrue(Files.isRegularFile(app.resolve("src").resolve("main.rasta")));
        assertTrue(Files.isRegularFile(app.resolve("README.md")));
        assertTrue(Files.isDirectory(app.resolve(".mvn")));
        String manifest = Files.readString(app.resolve("Jahfile"));
        assertTrue(manifest.contains("project {"), manifest);
        assertTrue(manifest.contains("entry \"src/main.rasta\""), manifest);
        assertFalse(manifest.contains("<project"), "Jahfile must stay KDL, not XML");

        Result fromParent = run(dir, "run", "myapp");
        assertEquals(0, fromParent.code(), fromParent.err());
        assertEquals("One love from myapp", fromParent.out());

        Result fromInside = run(app, "run");
        assertEquals(0, fromInside.code(), fromInside.err());
        assertEquals("One love from myapp", fromInside.out());

        Result check = run(dir, "check", "myapp");
        assertEquals(0, check.code(), check.err());
        assertEquals("irie: main.rasta", check.out());
    }

    @Test
    void runDirectFileAndShowPanic() throws Exception {
        Path good = dir.resolve("good.rasta");
        Files.writeString(good, "fn main() { print(6 * 7); }\n");
        Result ok = run(dir, "run", good.toString());
        assertEquals(0, ok.code(), ok.err());
        assertEquals("42", ok.out());

        Path bad = dir.resolve("bad.rasta");
        Files.writeString(bad, "panic(\"too hot\");\n");
        Result panicResult = run(dir, "run", bad.toString());
        assertEquals(1, panicResult.code());
        assertTrue(panicResult.err().contains("panic: too hot"), panicResult.err());

        Path broken = dir.resolve("broken.rasta");
        Files.writeString(broken, "let x = ;\n");
        Result syntax = run(dir, "check", broken.toString());
        assertEquals(1, syntax.code());
        assertTrue(syntax.err().contains("error: "), syntax.err());
        assertTrue(syntax.err().contains("broken.rasta:1:9:"), syntax.err());
    }

    @Test
    void newRefusesBadOrExistingNames() throws Exception {
        assertEquals(2, run(dir, "new").code());
        assertEquals(2, run(dir, "new", "1bad").code());
        assertEquals(0, run(dir, "new", "twice").code());
        assertEquals(1, run(dir, "new", "twice").code());
    }

    @Test
    void noJahfileAndNoTargetAreBlunt() {
        Result r = run(dir, "run");
        assertEquals(1, r.code());
        assertTrue(r.err().contains("no Jahfile"), r.err());

        Result check = run(dir, "check");
        assertEquals(1, check.code());

        Result unknown = run(dir, "skank");
        assertEquals(2, unknown.code());
        assertTrue(unknown.err().contains("don't know 'skank'"), unknown.err());
    }

    @Test
    void projectModulesRunAndCheckWholeGraph() throws Exception {
        Path app = dir.resolve("modapp");
        Path src = app.resolve("src");
        Path math = src.resolve("math");
        Files.createDirectories(math);
        Files.writeString(app.resolve("Jahfile"), """
                project {
                    name "modapp"
                    entry "src/main.rasta"
                }
                """);
        Files.writeString(math.resolve("vector.rasta"), """
                pub fn double(value: Int) -> Int { value * 2 }
                fn hidden() -> Int { 9 }
                """);
        Files.writeString(src.resolve("main.rasta"), """
                use math.vector.double;
                use std.math.square;

                fn main() {
                    print(double(3));
                    print(square(4));
                }
                """);
        Result run = run(dir, "run", "modapp");
        assertEquals(0, run.code(), run.err());
        assertEquals("6\n16", run.out());

        Result check = run(dir, "check", "modapp");
        assertEquals(0, check.code(), check.err());
        assertEquals("irie: main.rasta", check.out());

        Files.writeString(src.resolve("main.rasta"), """
                use math.vector.hidden;
                print(hidden());
                """);
        Result privateResult = run(dir, "check", "modapp");
        assertEquals(1, privateResult.code());
        assertTrue(privateResult.err().contains("is private"), privateResult.err());

        Files.writeString(src.resolve("main.rasta"), """
                use math.vector.double;
                print(double(1));
                """);
        Files.writeString(math.resolve("vector.rasta"), """
                pub fn double(value: Int) -> Text { value }
                """);
        Result badDependency = run(dir, "check", "modapp");
        assertEquals(1, badDependency.code());
        assertTrue(badDependency.err().contains("vector.rasta"), badDependency.err());
    }

    @Test
    void testRunnerDiscoversTestsAndReportsFailures() throws Exception {
        Path project = dir.resolve("testapp");
        Path tests = project.resolve("tests");
        Files.createDirectories(tests.resolve("nested"));
        Files.writeString(tests.resolve("math_test.rasta"), """
                use std.math.square;
                use std.test.assertEqual;
                assertEqual(square(6), 36, "square");
                print("math checked");
                """);
        Files.writeString(tests.resolve("nested").resolve("text_test.rasta"), """
                use std.test.assertTrue;
                use std.text.upper;
                assertTrue(upper("love") == "LOVE", "upper");
                print("text checked");
                """);
        Result ok = run(dir, "test", "testapp");
        assertEquals(0, ok.code(), ok.err());
        assertTrue(ok.out().contains("ok: testapp/tests/math_test.rasta"), ok.out());
        assertTrue(ok.out().contains("ok: testapp/tests/nested/text_test.rasta"), ok.out());
        assertTrue(ok.out().contains("irie: 2 tests passed"), ok.out());

        Files.writeString(tests.resolve("fail_test.rasta"), """
                use std.test.assertTrue;
                assertTrue(false, "boom");
                """);
        Result fail = run(dir, "test", "testapp");
        assertEquals(1, fail.code());
        assertTrue(fail.err().contains("not ok: testapp/tests/fail_test.rasta"), fail.err());
        assertTrue(fail.err().contains("assertion failed: boom"), fail.err());
        assertTrue(fail.err().contains("jah: 1 of 3 tests failed"), fail.err());

        Path direct = dir.resolve("direct_test.rasta");
        Files.writeString(direct, """
                use std.test.assertEqual;
                assertEqual(2 + 2, 4, "math");
                """);
        Result single = run(dir, "test", "direct_test.rasta");
        assertEquals(0, single.code(), single.err());
        assertTrue(single.out().contains("irie: 1 tests passed"), single.out());
    }

    @Test
    void helpAndVersionWork() {
        Result help = run(dir, "help");
        assertEquals(0, help.code());
        assertTrue(help.out().contains("jah serve"), help.out());
        Result v = run(dir, "version");
        assertEquals(0, v.code());
        assertTrue(v.out().startsWith("jah "), v.out());
        assertTrue(v.out().contains("Maven 4 inside"), v.out());
    }

    @Test
    void buildRunsRustFfiCratesFromJahfile() throws Exception {
        Path app = dir.resolve("rustapp");
        Path crate = app.resolve("native").resolve("thing");
        Path marker = dir.resolve("cargo-ran.txt");
        Files.createDirectories(crate);
        Files.writeString(app.resolve("Jahfile"), """
                project {
                    name "rustapp"
                    entry "src/main.rasta"
                    native {
                        rust "native/thing"
                    }
                }
                """);
        Files.writeString(crate.resolve("Cargo.toml"), "[package]\nname = \"thing\"\n");
        Path fakeCargo = dir.resolve("fake-cargo");
        Files.writeString(fakeCargo, "#!/bin/sh\necho \"$@\" > \"" + marker + "\"\n");
        fakeCargo.toFile().setExecutable(true);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        boolean ok = Jah.buildRustFfi(app, Map.of("CARGO", fakeCargo.toString()),
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        assertTrue(ok, err.toString(StandardCharsets.UTF_8));
        String command = Files.readString(marker);
        assertTrue(command.contains("build --release"), command);
        assertTrue(command.contains("Cargo.toml"), command);
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("cargo build --release native/thing"),
                out.toString(StandardCharsets.UTF_8));
    }
}
