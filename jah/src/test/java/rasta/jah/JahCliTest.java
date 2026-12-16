package rasta.jah;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
    void helpAndVersionWork() {
        Result help = run(dir, "help");
        assertEquals(0, help.code());
        assertTrue(help.out().contains("jah serve"), help.out());
        Result v = run(dir, "version");
        assertEquals(0, v.code());
        assertTrue(v.out().startsWith("jah "), v.out());
        assertTrue(v.out().contains("Maven 4 inside"), v.out());
    }
}
