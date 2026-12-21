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
    void runsDirectFilesOnly() throws Exception {
        write("hello.rasta", "print(\"one love\");\n");
        Result direct = run("hello.rasta");
        assertEquals(0, direct.code(), direct.err());
        assertEquals("one love", direct.out());

        write("args.rasta", "print(\"args\");\n");
        Result extra = run("args.rasta", "extra");
        assertEquals(2, extra.code());
        assertTrue(extra.err().contains("expected one source file"), extra.err());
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
    void doesNotOwnProjectOrManagementCommands() throws Exception {
        write("Jahfile", "project { name \"demo\" entry \"src/main.rasta\" }\n");
        write("src/main.rasta", "fn main() { print(\"from project\"); }\n");

        Result bare = run();
        assertEquals(0, bare.code());
        assertTrue(bare.out().contains("rasta <file.rasta>"), bare.out());
        assertTrue(!bare.out().contains("from project"), bare.out());

        Result check = run("check", "src/main.rasta");
        assertEquals(2, check.code());
        assertTrue(check.err().contains("expected one source file"), check.err());
    }

    @Test
    void helpVersionAndUnknownOption() {
        Result help = run("help");
        assertEquals(0, help.code());
        assertTrue(help.out().contains("rasta <file.rasta>"), help.out());
        assertTrue(help.out().contains("`jah` provides"), help.out());
        Result version = run("version");
        assertEquals(0, version.code());
        assertTrue(version.out().startsWith("rasta "), version.out());
        Result unknown = run("--wat");
        assertEquals(2, unknown.code());
        assertTrue(unknown.err().contains("unknown option"), unknown.err());
    }
}
