package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import org.graalvm.polyglot.PolyglotException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class StdlibTest {

    @TempDir
    Path dir;

    @Test
    void coreAndMathModules() {
        String code = """
                use std.core.{ identity, isPresent, unwrapOr, mapOptional, unwrapOrErr, mapErr };
                use std.math.{ double, square, abs, min, max, clamp, isEven, isOdd, pow };

                let missing: Int | () = ();
                let present: Int | () = 5;
                print(isPresent(missing));
                print(isPresent(present));
                print(unwrapOr(missing, 9));
                print(unwrapOr(present, 9));
                print(unwrapOr(mapOptional(missing, fn(x) { x * 2 }), 0));
                print(unwrapOr(mapOptional(present, fn(x) { x * 2 }), 0));

                let bad: Int | Err<Text> = Err("boom");
                let good: Int | Err<Text> = 7;
                print(unwrapOrErr(bad, 0));
                print(unwrapOrErr(good, 0));
                let mapped = mapErr(bad, fn(message) { message + "!" });
                match mapped {
                    Err(message) => print(message),
                    ok => print(ok),
                }
                print(identity("love"));

                print(double(6));
                print(square(7));
                print(abs(-8));
                print(min(9, 4));
                print(max(9, 4));
                print(clamp(12, 0, 10));
                print(isEven(10));
                print(isOdd(10));
                print(pow(2, 10));
                """;
        assertEquals("""
                false
                true
                9
                5
                0
                10
                0
                7
                boom!
                love
                12
                49
                8
                4
                9
                10
                true
                false
                1024""", RastaTestSupport.output(code));
    }

    @Test
    void collectionsListMapSet() {
        String code = """
                use std.collections.{
                    List, cons, singleton, len, isEmpty, head, tail, listGet, append,
                    reverse, contains, map, filter, fold,
                    Map, emptyMap, mapSet, mapGet, mapContainsKey, mapLen,
                    Set, emptySet, setAdd, setHas, setLen
                };

                let empty: List<Int> = List.Nil;
                let xs = cons(1, cons(2, cons(3, List.Nil)));
                print(len(empty));
                print(isEmpty(empty));
                print(len(xs));
                print(head(xs)!);
                let rest: List<Int> = match tail(xs) {
                    () => List.Nil,
                    value => value,
                };
                print(head(rest)!);
                print(listGet(xs, 2)!);
                print(listGet(xs, 9));
                print(append(xs, singleton(4)));
                print(reverse(xs));
                print(contains(xs, 2));
                print(contains(xs, 9));
                let doubled = map(xs, fn(x) { x * 2 });
                print(doubled);
                print(filter(xs, fn(x) { x > 1 }));
                let total = fold(xs, 0, fn(pair: (Int, Int)) { pair.0 + pair.1 });
                print(total);

                let m = mapSet(mapSet(emptyMap(), "one", 1), "two", 2);
                print(mapLen(m));
                print(mapContainsKey(m, "two"));
                print(mapContainsKey(m, "three"));
                print(mapGet(m, "one"));
                print(mapSet(m, "one", 10));
                print(mapSet(m, "one", 10).mapGet("one")!);

                let s = setAdd(setAdd(emptySet(), "a"), "b");
                print(setLen(s));
                print(setHas(s, "a"));
                print(setHas(s, "z"));
                """;
        assertEquals("""
                0
                true
                3
                1
                2
                3
                ()
                std.collections.List.Cons(1, std.collections.List.Cons(2, std.collections.List.Cons(3, std.collections.List.Cons(4, std.collections.List.Nil))))
                std.collections.List.Cons(3, std.collections.List.Cons(2, std.collections.List.Cons(1, std.collections.List.Nil)))
                true
                false
                std.collections.List.Cons(2, std.collections.List.Cons(4, std.collections.List.Cons(6, std.collections.List.Nil)))
                std.collections.List.Cons(2, std.collections.List.Cons(3, std.collections.List.Nil))
                6
                2
                true
                false
                1
                std.collections.Map { entries: std.collections.List.Cons((one, 10), std.collections.List.Cons((two, 2), std.collections.List.Nil)) }
                10
                2
                true
                false""", RastaTestSupport.output(code));
    }

    @Test
    void textModuleAndTextMethods() {
        String code = """
                use std.collections.len;
                use std.text.{
                    isEmpty, trim, upper, lower, contains, startsWith, endsWith,
                    replace, indexOf, substring, repeat, split, join, parseInt
                };

                let text = "  One Love  ";
                print(isEmpty(""));
                let clean = trim(text);
                print(clean);
                print(upper(clean));
                print(lower(clean));
                print(contains(clean, "Love"));
                print(startsWith(clean, "One"));
                print(endsWith(clean, "Love"));
                print(replace(clean, "Love", "Rasta"));
                print(indexOf(clean, "Love"));
                print(substring(clean, 0, 3)!);
                let badSlice = substring(clean, 0, 99);
                match badSlice {
                    Err(message) => print("slice error"),
                    ok => print(ok),
                }
                print(repeat("ha", 3));
                let parts = split("one,love,rasta", ",");
                print(len(parts));
                print(join(parts, " + "));
                print(parseInt("42")! + 1);
                match parseInt("nope") {
                    Err(error) => print("bad number"),
                    ok => print(ok),
                }
                """;
        assertEquals("""
                true
                One Love
                ONE LOVE
                one love
                true
                true
                true
                One Rasta
                4
                One
                slice error
                hahaha
                3
                one + love + rasta
                43
                bad number""", RastaTestSupport.output(code));
    }

    @Test
    void fsIoOsTimeSyncTestingModules() {
        String path = dir.resolve("note.txt").toString().replace("\\", "\\\\").replace("\"", "\\\"");
        String code = """
                use std.fs.{ exists, isFile, writeText, appendText, readText, delete };
                use std.io.{ println, eprintln };
                use std.os.{ env, cwd, cpuCount };
                use std.time.{ nowMillis, nanoTime, sleep };
                use std.sync.{ newChannel, send, receive, newAtomic, atomicValue, atomicAdd, atomicIncrement };
                use std.testing.{ assertTrue, assertFalse, assertEqual, assertNotEqual };

                fn main() {
                    let path = "%s";
                    assertFalse(exists(path), "file starts absent");
                    writeText(path, "one")!;
                    appendText(path, " love")!;
                    assertTrue(exists(path), "file exists");
                    assertTrue(isFile(path), "path is a file");
                    assertEqual(readText(path)!, "one love", "read back");
                    print(delete(path));
                    assertFalse(exists(path), "file deleted");
                    match readText(path) {
                        Err(error) => print("missing"),
                        ok => print(ok),
                    }

                    println("io ok");
                    eprintln("io err ok");
                    assertTrue(cwd().length > 0, "cwd present");
                    assertTrue(cpuCount() >= 1, "a cpu");
                    match env("PATH") {
                        () => print("path missing"),
                        value => print("path present"),
                    }
                    match env("RASTA_DEFINITELY_MISSING_ENV") {
                        () => print("missing env"),
                        value => print(value),
                    }

                    assertTrue(nowMillis() > 0, "clock has time");
                    assertTrue(nanoTime() != 0, "nano clock");
                    sleep(1)!;

                    let channel = newChannel();
                    send(channel, "hello");
                    let received = receive(channel);
                    assertEqual(received, "hello", "channel message");
                    let cell = newAtomic(5);
                    assertEqual(atomicValue(cell), 5, "atomic initial");
                    assertEqual(atomicAdd(cell, 3), 8, "atomic add");
                    assertEqual(atomicIncrement(cell), 9, "atomic increment");
                    assertNotEqual(atomicValue(cell), 5, "atomic changed");
                }
                """.formatted(path);
        assertEquals("""
                true
                missing
                io ok
                io err ok
                path present
                missing env""", RastaTestSupport.output(code));
    }

    @Test
    void ioReadLineUsesContextInput() throws Exception {
        String code = """
                use std.io.{ readLine, println };
                fn show(value: Text | ()) {
                    match value {
                        () => println("eof"),
                        line => println("line:" + line),
                    }
                }
                show(readLine());
                show(readLine());
                show(readLine());
                """;
        ByteArrayInputStream input = new ByteArrayInputStream("first\nsecond\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (org.graalvm.polyglot.Context context = org.graalvm.polyglot.Context.newBuilder(RastaLanguage.ID)
                .in(input)
                .out(output)
                .err(output)
                .option("engine.WarnInterpreterOnly", "false")
                .build()) {
            context.eval(RastaLanguage.ID, code);
        }
        assertEquals("""
                line:first
                line:second
                eof""", output.toString(java.nio.charset.StandardCharsets.UTF_8).replace("\r\n", "\n").trim());
    }

    @Test
    void assertionFailurePanics() {
        PolyglotException e = assertThrows(PolyglotException.class,
                () -> RastaTestSupport.evalLong("""
                        use std.testing.assertEqual;
                        assertEqual(1, 2, "one is not two");
                        1
                        """));
        assertTrue(e.getMessage().contains("assertion failed: one is not two"),
                e.getMessage());
    }
}
