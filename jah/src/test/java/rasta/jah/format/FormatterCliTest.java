package rasta.jah.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rasta.jah.Jah;

class FormatterCliTest {

    @TempDir
    Path dir;

    private record Result(int code, String out, String err) {
    }

    private Result run(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = Jah.run(args,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8),
                dir);
        return new Result(code,
                out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"),
                err.toString(StandardCharsets.UTF_8).replace("\r\n", "\n"));
    }

    @Test
    void checkWriteAndStdoutOptions() throws Exception {
        Path file = dir.resolve("ugly.rasta");
        Files.writeString(file, "fn main(){print( 1 )}\n", StandardCharsets.UTF_8);

        Result check = run("format", "--check", file.toString());
        assertEquals(1, check.code());
        assertTrue(check.err().contains("needs formatting"), check.err());

        Result print = run("format", "--stdout", file.toString());
        assertEquals(0, print.code(), print.err());
        assertEquals("fn main() {\n    print(1)\n}\n", print.out());
        assertEquals("fn main(){print( 1 )}\n",
                Files.readString(file, StandardCharsets.UTF_8));

        Result write = run("format", file.toString());
        assertEquals(0, write.code(), write.err());
        assertEquals(print.out(), Files.readString(file, StandardCharsets.UTF_8));
        assertEquals(0, run("format", "--check", file.toString()).code());

        Result both = run("format", "--check", "--stdout", file.toString());
        assertEquals(2, both.code());
        assertTrue(both.err().contains("cannot be combined"), both.err());
    }

    @Test
    void discoversPerModuleConfigAndJahfileFormatBlock() throws Exception {
        Path module = dir.resolve("module/sub");
        Files.createDirectories(module);
        Files.writeString(dir.resolve(".jahfmt"), "format {\n indent 2\n}\n",
                StandardCharsets.UTF_8);
        Path file = module.resolve("main.rasta");
        Files.writeString(file, "fn main(){print(1)}\n", StandardCharsets.UTF_8);
        assertEquals(0, run("format", file.toString()).code());
        assertTrue(Files.readString(file).contains("\n  print(1)"),
                Files.readString(file));

        Files.writeString(module.resolve(".jahfmt"), "indent 3\n", StandardCharsets.UTF_8);
        Files.writeString(file, "fn main(){print(1)}\n", StandardCharsets.UTF_8);
        assertEquals(0, run("format", file.toString()).code());
        assertTrue(Files.readString(file).contains("\n   print(1)"),
                Files.readString(file));

        Files.delete(module.resolve(".jahfmt"));
        Files.delete(dir.resolve(".jahfmt"));
        Files.writeString(dir.resolve("Jahfile"), """
                project {
                    name "demo"
                    entry "module/sub/main.rasta"
                }
                format {
                    indent 2
                }
                """, StandardCharsets.UTF_8);
        Files.writeString(file, "fn main(){print(1)}\n", StandardCharsets.UTF_8);
        assertEquals(0, run("format", file.toString()).code());
        assertTrue(Files.readString(file).contains("\n  print(1)"),
                Files.readString(file));

        assertEquals(0, run("format", "--no-config", "--stdout", file.toString()).code());
        Result noConfig = run("format", "--no-config", "--stdout", file.toString());
        assertTrue(noConfig.out().contains("\n    print(1)"), noConfig.out());
    }

    @Test
    void rejectsBadTargetsAndConfig() throws Exception {
        assertEquals(1, run("format", dir.resolve("missing.rasta").toString()).code());
        Path file = dir.resolve("ok.rasta");
        Files.writeString(file, "print(1)\n", StandardCharsets.UTF_8);
        Path badConfig = dir.resolve("bad.fmt");
        Files.writeString(badConfig, "indent nope\n", StandardCharsets.UTF_8);
        Result bad = run("format", "--config", badConfig.toString(), file.toString());
        assertEquals(1, bad.code());
        assertTrue(bad.err().contains("indent wants an integer"), bad.err());
    }
}
