package rasta.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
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
        return run("", false, args);
    }

    private Result run(String stdin, boolean interactive, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        InputStream in = new ByteArrayInputStream(stdin.getBytes(StandardCharsets.UTF_8));
        int code = RastaCli.run(args, in,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8),
                dir, interactive);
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
    void runsFilesAndCommandText() throws Exception {
        write("hello.rasta", "print(\"one love\");\n");
        Result direct = run("hello.rasta");
        assertEquals(0, direct.code(), direct.err());
        assertEquals("one love", direct.out());

        Result shortFlag = run("-c", "print(6 * 7)");
        assertEquals(0, shortFlag.code(), shortFlag.err());
        assertEquals("42", shortFlag.out());

        Result longFlag = run("--command", "print(6 * 7)");
        assertEquals(0, longFlag.code(), longFlag.err());
        assertEquals("42", longFlag.out());

        Result inlineFlag = run("--command=print(6 * 7)");
        assertEquals(0, inlineFlag.code(), inlineFlag.err());
        assertEquals("42", inlineFlag.out());

        Result missing = run("--command");
        assertEquals(2, missing.code());
        assertTrue(missing.err().contains("Missing required parameter"), missing.err());
        assertTrue(missing.err().contains("Usage: rasta"), missing.err());

        write("args.rasta", "print(arg(0)); print(arg(1));\n");
        Result withArgs = run("args.rasta", "--flag", "value");
        assertEquals(0, withArgs.code(), withArgs.err());
        assertEquals("--flag\nvalue", withArgs.out());

        write("quit.rasta", "print(\"bye\"); exit(7); print(\"nope\");\n");
        Result exit = run("quit.rasta");
        assertEquals(7, exit.code());
        assertEquals("bye", exit.out());
        assertEquals("", exit.err());
    }

    @Test
    void runsScriptWithShebangHeader() throws Exception {
        write("script.rasta", "#!/usr/bin/env rasta\nprint(\"shebang ok\");\n");
        Result result = run("script.rasta");
        assertEquals(0, result.code(), result.err());
        assertEquals("shebang ok", result.out());
    }

    @Test
    void reportsSyntaxPanicsAndMissingFiles() throws Exception {
        write("bad.rasta", "let x = ;\n");
        Result bad = run("bad.rasta");
        assertEquals(1, bad.code());
        assertTrue(bad.err().contains("error: " + dir.resolve("bad.rasta") + ":1:9:"), bad.err());

        write("boil.rasta", "panic(\"too hot\");\n");
        Result panic = run("boil.rasta");
        assertEquals(1, panic.code());
        assertTrue(panic.err().contains("panic: too hot"), panic.err());

        Result missing = run("nope.rasta");
        assertEquals(1, missing.code());
        assertTrue(missing.err().contains("no such file"), missing.err());
    }

    @Test
    void pipedStdinRunsSourceAndPrintsResult() {
        Result printed = run("print(\"piped\");\n", false);
        assertEquals(0, printed.code(), printed.err());
        assertEquals("piped", printed.out());

        Result expression = run("6 * 7\n", false);
        assertEquals(0, expression.code(), expression.err());
        assertEquals("42", expression.out());

        Result program = run("""
                fn double(n) { n * 2 }
                fn main() {
                    print(double(21));
                }
                """, false);
        assertEquals(0, program.code(), program.err());
        assertEquals("42", program.out());

        Result syntax = run("let x = ;\n", false);
        assertEquals(1, syntax.code());
        assertTrue(syntax.err().contains("error: "), syntax.err());
    }

    @Test
    void replPromptsAndKeepsDeclarations() {
        Result repl = run("""
                let x = 2;
                print(x + 3);
                fn add(a, b) { a + b }
                add(20, 22)
                """, true);
        assertEquals(0, repl.code(), repl.err());
        assertTrue(repl.out().contains("rasta> "), repl.out());
        assertTrue(repl.out().contains("5"), repl.out());
        assertTrue(repl.out().contains("42"), repl.out());
    }

    @Test
    void replAccumulatesMultilineDeclarations() {
        Result repl = run("""
                fn square(n) {
                    n * n
                }
                print(square(6));
                """, true);
        assertEquals(0, repl.code(), repl.err());
        assertTrue(repl.out().contains("...> "), repl.out());
        assertTrue(repl.out().contains("36"), repl.out());
    }

    @Test
    void helpVersionAndUnknownOption() {
        Result help = run("help");
        assertEquals(0, help.code());
        assertTrue(help.out().contains("Usage: rasta"), help.out());
        assertTrue(help.out().contains("--command"), help.out());
        assertTrue(help.out().contains("CODE"), help.out());
        assertTrue(help.out().contains("stdin REPL"), help.out());
        assertTrue(help.out().contains("`jah` provides"), help.out());
        Result version = run("version");
        assertEquals(0, version.code());
        assertTrue(version.out().startsWith("rasta "), version.out());
        Result unknown = run("--wat");
        assertEquals(2, unknown.code());
        assertTrue(unknown.err().toLowerCase().contains("unknown option"), unknown.err());
        assertTrue(unknown.err().contains("Usage: rasta"), unknown.err());

        Result unknownCommand = run("bogus");
        assertEquals(2, unknownCommand.code());
        assertTrue(unknownCommand.err().contains("unknown command 'bogus'"), unknownCommand.err());
        assertTrue(unknownCommand.err().contains("Usage: rasta"), unknownCommand.err());
        assertTrue(unknownCommand.err().contains("Options:"), unknownCommand.err());

        Result moved = run("check", "hello.rasta");
        assertEquals(2, moved.code());
        assertTrue(moved.err().contains("'check' is a jah command"), moved.err());
        assertTrue(moved.err().contains("Try: jah check hello.rasta"), moved.err());
        assertTrue(moved.err().contains("Usage: rasta"), moved.err());
    }
}
