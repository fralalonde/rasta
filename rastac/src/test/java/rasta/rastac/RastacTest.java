package rasta.rastac;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RastacTest {

    @TempDir
    Path dir;

    private record Result(int code, String out, String err) {
    }

    private Result run(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = Rastac.run(args,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8),
                dir);
        return new Result(code,
                out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim(),
                err.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim());
    }

    private Path file(String name, String content) throws Exception {
        Path f = dir.resolve(name);
        Files.writeString(f, content, StandardCharsets.UTF_8);
        return f;
    }

    @Test
    void checkSaysIrieOnGoodSyntax() throws Exception {
        file("ok.rasta", "wuk main() { print(\"hi\"); }\n");
        Result r = run("check", "ok.rasta");
        assertEquals(0, r.code(), r.err());
        assertEquals("irie: ok.rasta", r.out());
    }

    @Test
    void checkReportsClotWithLocation() throws Exception {
        file("bad.rasta", "fix x = ;\n");
        Result r = run("check", "bad.rasta");
        assertEquals(1, r.code());
        assertTrue(r.err().contains("clot: "), r.err());
        assertTrue(r.err().contains("bad.rasta:1:9:"), r.err());
    }

    @Test
    void runExecutesSource() throws Exception {
        file("main.rasta", "print(\"one love\");\n");
        Result r = run("run", "main.rasta");
        assertEquals(0, r.code(), r.err());
        assertEquals("one love", r.out());
    }

    @Test
    void runReportsRuntimeClot() throws Exception {
        file("boil.rasta", "bleed \"too hot\";\n");
        Result r = run("run", "boil.rasta");
        assertEquals(1, r.code());
        assertTrue(r.err().contains("clot: too hot"), r.err());
    }

    @Test
    void missingFileAndUnknownCommandAreBlunt() {
        Result missing = run("check", "nope.rasta");
        assertEquals(2, missing.code());
        assertTrue(missing.err().contains("no such file"), missing.err());

        Result unknown = run("dub", "x.rasta");
        assertEquals(2, unknown.code());
        assertTrue(unknown.err().contains("don't know 'dub'"), unknown.err());
    }

    @Test
    void helpAndVersionWork() {
        assertEquals(0, run("help").code());
        Result v = run("version");
        assertEquals(0, v.code());
        assertTrue(v.out().startsWith("rastac "), v.out());
    }
}
