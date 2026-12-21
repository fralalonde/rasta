package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HostRuntimeTest {

    @TempDir
    Path dir;

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    @Test
    void bytesAreBuiltInAndComposable() {
        assertEquals(4L, RastaTestSupport.evalLong("len(b\"PK\\x05\\x06\")"));
        assertEquals(0x50L, RastaTestSupport.evalLong("b\"PK\".get(0)"));
        assertEquals("504b0506", RastaTestSupport.evalText("b\"PK\\x05\\x06\".toHex()"));
        assertEquals("PK", RastaTestSupport.evalText("b\"PK\".toText()"));
        assertEquals(0x0506L, RastaTestSupport.evalLong("b\"\\x06\\x05\".readU16Le(0)"));
        assertEquals("love", RastaTestSupport.evalText("\"love\".bytes().toText()"));
        assertEquals("6869", RastaTestSupport.evalText("bytesFromHex(\"6869\")!.toHex()"));
        assertEquals("hi", RastaTestSupport.evalText("bytesFromHex(\"6869\")!.toText()"));
        assertEquals("ab", RastaTestSupport.evalText(
                "let b = bytesBuilder(); b.writeText(\"a\"); b.push(98); b.build().toText()"));
        assertEquals(2L, RastaTestSupport.evalLong("\"é\".byteLength"));
    }

    @Test
    void bytesAndStreamsHashAndCopy() {
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
                RastaTestSupport.evalText("hashSha256Bytes(\"hello\".bytes())"));
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
                RastaTestSupport.evalText(
                        "hashSha256Reader(\"hello\".bytes().reader())!"));

        assertEquals("one\ntwo", RastaTestSupport.evalText("""
                let r = "one\\ntwo".bytes().reader();
                let first = r.readLine();
                let second = r.readLine();
                first + "\\n" + second
                """));
    }

    @Test
    void pathAndNioFilesystemRoundTrip() throws Exception {
        Path rootPath = dir.resolve("fstest");
        String result = RastaTestSupport.evalText("""
                fn run() -> Text {
                    let root = path(%s);
                    root.createDirs()!;
                    let parent = root.join("sub");
                    parent.createDirs()!;
                    let file = parent.join("data.bin");
                    file.writeBytes(b"hello\\x00world")!;
                    let read = file.readBytes()!;
                    let copy = root.join("copy.bin");
                    file.copyTo(copy)!;
                    root.join("tree").createDirs()!;
                    parent.copyTree(root.join("tree"))!;
                    let out = bytesBuilder();
                    file.reader()!.copyTo(out.writer())!;
                    "size=" + read.length + " hex=" + out.build().toHex()
                        + " name=" + file.name()! + " ext=" + file.extension()!
                        + " copy=" + copy.readBytes()!.toTextLossy()
                }
                run()
                """.formatted(quote(rootPath.toString())));
        assertTrue(result.contains("size=11 hex=68656c6c6f00776f726c64"), result);
        assertTrue(result.contains("name=data.bin ext=bin copy=hello"), result);
        assertTrue(Files.isRegularFile(rootPath.resolve("tree/data.bin")));
    }

    @Test
    void pathWalkAndRemoveTree() {
        String output = RastaTestSupport.output("""
                fn main() {
                    let root = path(%s);
                    root.createDirs()!;
                    root.join("a.txt").writeText("a")!;
                    root.join("sub").createDirs()!;
                    root.join("sub").join("b.rasta").writeText("b")!;
                    let iter = root.walk()!;
                    while true {
                        match iter.next() {
                            () => break,
                            p => print(p.name()!),
                        }
                    }
                    root.removeTree()!;
                    print(root.exists());
                }
                """.formatted(quote(dir.resolve("walk").toString())));
        assertTrue(output.contains("a.txt") && output.contains("b.rasta"), output);
        assertTrue(output.endsWith("false"), output);
    }

    @Test
    void processOutputStatusAndSpawn() {
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        String java = Path.of(System.getProperty("java.home"), "bin",
                "java" + (windows ? ".exe" : "")).toString();
        String out = RastaTestSupport.evalText("""
                fn run() -> Text {
                    let java = %s;
                    let result = command(java).arg("-version").output()!;
                    let spawned = command(java).arg("-version").spawn()!;
                    let err = spawned.stderr.readAll()!;
                    let code = spawned.wait()!;
                    "status=" + result.status + " code=" + code
                        + " hasVersion=" + err.toTextLossy().contains("version")
                        + " stderrLen=" + result.stderr.length
                }
                run()
                """.formatted(quote(java)));
        assertTrue(out.startsWith("status=0 code=0 hasVersion=true"), out);

        String exitProgram = windows ? "cmd" : "sh";
        String exitFlag = windows ? "/c" : "-c";
        long failed = RastaTestSupport.evalLong("""
                fn run() -> Int {
                    command(%s).arg(%s).arg("exit 3").status()!
                }
                run()
                """.formatted(quote(exitProgram), quote(exitFlag)));
        assertEquals(3L, failed);
    }


    @Test
    void commandEnvAndTempFileSuffix() {
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        String shell = windows ? "cmd" : "sh";
        String flag = windows ? "/c" : "-c";
        String expression = windows ? "echo %RASTA_TEST_ENV%"
                : "printf '%s' \"$RASTA_TEST_ENV\"";
        String result = RastaTestSupport.evalText("""
                fn run() -> Text {
                    let temp = tempFile("rv-probe-", ".txt")!;
                    let name = match temp.name() {
                        () => "",
                        value => value,
                    };
                    let exists = temp.isFile();
                    temp.remove()!;
                    let output = command(%s).arg(%s).arg(%s)
                        .env("RASTA_TEST_ENV", "env-ok")
                        .output()!;
                    "env=" + output.stdout.toText() + " status=" + output.status
                        + " temp=" + exists + " suffix=" + name.endsWith(".txt")
                }
                run()
                """.formatted(quote(shell), quote(flag), quote(expression)));
        assertEquals("env=env-ok status=0 temp=true suffix=true", result);
    }

    @Test
    void zipUnzipAndJdkDeflateCrcRoundTrip() {
        String result = RastaTestSupport.evalText("""
                fn run() -> Text {
                    let builder = bytesBuilder();
                    let writer = zipWriter(builder.writer());
                    writer.addText("dir/hello.txt", "hello", false)!;
                    writer.addBytes("bin/run", b"#!/bin/sh\\necho hi\\n", true)!;
                    writer.finish()!;
                    let archive = builder.build();
                    let reader = zipOpenBytes(archive)!;
                    let names = reader.namesReader().readAll()!.toTextLossy();
                    let raw = inflateRaw(deflateRaw(b"compress me"))!;
                    "has=" + reader.contains("dir/hello.txt")
                        + " text=" + reader.read("dir/hello.txt")!.toText()
                        + " names=" + names.replace("\\n", ",")
                        + " raw=" + raw.toText()
                        + " crc=" + crc32(b"hello")
                }
                run()
                """);
        assertTrue(result.contains("has=true text=hello"), result);
        assertTrue(result.contains("dir/hello.txt,") && result.contains("bin/run,"), result);
        assertTrue(result.contains("raw=compress me"), result);
        assertTrue(result.contains("crc=907060870"), result);

        String fileResult = RastaTestSupport.evalText("""
                fn run() -> Text {
                    let root = path(%s);
                    root.createDirs()!;
                    let builder = bytesBuilder();
                    let writer = zipWriter(builder.writer());
                    writer.addText("lib/a.txt", "A", false)!;
                    writer.addText("other/b.txt", "B", false)!;
                    writer.finish()!;
                    root.join("archive.zip").writeBytes(builder.build())!;
                    let reader = zipOpen(root.join("archive.zip"))!;
                    let count = reader.extractPrefix("lib/", root.join("out"))!;
                    reader.close()!;
                    "count=" + count + " text=" + root.join("out").join("a.txt").readText()!
                        + " other=" + root.join("out").join("other").exists()
                }
                run()
                """.formatted(quote(dir.resolve("ziptest").toString())));
        assertTrue(fileResult.contains("count=1 text=A other=false"), fileResult);
    }

    @Test
    void scriptArgsPathAndExit() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Path script = dir.resolve("args_probe.rasta");
        RastaRunner.runSource("""
                print(scriptPath().name()!);
                print(argCount());
                print(arg(0));
                print(arg(1));
                """, script.toString(), out, err, List.of("one", "two"));
        String text = out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim();
        assertEquals("args_probe.rasta\n2\none\ntwo", text);

        RastaExit exit = assertThrows(RastaExit.class,
                () -> RastaRunner.runSource("print(\"before\"); exit(7); print(\"after\");",
                        script.toString(), new ByteArrayOutputStream(),
                        new ByteArrayOutputStream(), List.of()));
        assertEquals(7, exit.code());
    }
}
