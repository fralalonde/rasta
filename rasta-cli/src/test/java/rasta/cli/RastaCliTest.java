package rasta.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RastaCliTest {

    @TempDir
    Path dir;

    private record Result(int code, String out, String err) {
    }

    private Result run(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = RastaCli.run(args,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8),
                dir);
        return new Result(code,
                out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim(),
                err.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim());
    }

    private void write(String name, String content) throws Exception {
        Path file = dir.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    @Test
    void runsDirectFilesAndEval() throws Exception {
        write("hello.rasta", "print(\"one love\");\n");
        Result direct = run("hello.rasta");
        assertEquals(0, direct.code(), direct.err());
        assertEquals("one love", direct.out());

        Result run = run("run", "hello.rasta");
        assertEquals(0, run.code(), run.err());
        assertEquals("one love", run.out());

        Result eval = run("eval", "print(6 * 7)");
        assertEquals(0, eval.code(), eval.err());
        assertEquals("42", eval.out());
    }

    @Test
    void resolvesProjectEntryAndChecks() throws Exception {
        write("Jahfile", """
                project {
                    name "demo"
                    entry "src/main.rasta"
                }
                """);
        write("src/main.rasta", "fn main() { print(\"from project\"); }\n");
        Result project = run("run");
        assertEquals(0, project.code(), project.err());
        assertEquals("from project", project.out());

        Result defaultProject = run();
        assertEquals(0, defaultProject.code(), defaultProject.err());
        assertEquals("from project", defaultProject.out());

        Result check = run("check");
        assertEquals(0, check.code(), check.err());
        assertEquals("irie: main.rasta", check.out());
    }

    @Test
    void reportsSyntaxPanicsAndTests() throws Exception {
        write("bad.rasta", "let x = ;\n");
        Result bad = run("check", "bad.rasta");
        assertEquals(1, bad.code());
        assertTrue(bad.err().contains("error: " + dir.resolve("bad.rasta") + ":1:9:"), bad.err());

        write("boil.rasta", "panic(\"too hot\");\n");
        Result panic = run("boil.rasta");
        assertEquals(1, panic.code());
        assertTrue(panic.err().contains("panic: too hot"), panic.err());

        write("tests/math_test.rasta", """
                use std.test.assertEqual;
                assertEqual(6 * 7, 42, "answer");
                print("checked");
                """);
        Result tests = run("test");
        assertEquals(0, tests.code(), tests.err());
        assertTrue(tests.out().contains("ok: tests/math_test.rasta"), tests.out());
        assertTrue(tests.out().contains("irie: 1 tests passed"), tests.out());
    }

    @Test
    void helpVersionAndUnknownCommand() {
        Result help = run("help");
        assertEquals(0, help.code());
        assertTrue(help.out().contains("rasta <file.rasta>"), help.out());
        Result version = run("version");
        assertEquals(0, version.code());
        assertTrue(version.out().startsWith("rasta "), version.out());
        Result missing = run("run", "nope.rasta");
        assertEquals(1, missing.code());
        assertTrue(missing.err().contains("no such file"), missing.err());
    }
}
