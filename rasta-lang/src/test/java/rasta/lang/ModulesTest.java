package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Source;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import rasta.lang.parser.RastaSyntaxException;

class ModulesTest {

    @TempDir
    Path dir;

    private Path write(String relative, String content) throws Exception {
        Path file = dir.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private String run(Path entry) throws Exception {
        String code = Files.readString(entry, StandardCharsets.UTF_8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Context context = Context.newBuilder(RastaLanguage.ID)
                .out(out)
                .err(out)
                .option("engine.WarnInterpreterOnly", "false")
                .build()) {
            Source source = Source.newBuilder(RastaLanguage.ID, code, entry.toString()).build();
            context.eval(source);
        }
        return out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n").trim();
    }

    private RastaSyntaxException checkError(Path entry) throws Exception {
        return assertThrows(RastaSyntaxException.class, () -> RastaModules.checkFile(entry));
    }

    @Test
    void projectImportsUserLibraryTypesAndStdModule() throws Exception {
        write("math/vector.rasta", """
                pub struct Vec { x: Int, y: Int }

                pub fn add(a: Vec, b: Vec) -> Vec {
                    Vec { x: a.x + b.x, y: a.y + b.y }
                }

                pub fn magnitudeSquared(v: Vec) -> Int {
                    v.x * v.x + v.y * v.y
                }

                fn privateHelper() -> Int { 99 }
                """);
        Path main = write("main.rasta", """
                use math.vector.{ Vec, add, magnitudeSquared };
                use std.math.square;

                fn main() {
                    let a = Vec { x: 1, y: 2 };
                    let b = Vec { x: 3, y: 4 };
                    let c = add(a, b);
                    print(c.x);
                    print(c.y);
                    print(magnitudeSquared(c));
                    print(square(5));
                }
                """);
        assertEquals("""
                4
                6
                52
                25""", run(main));
    }

    @Test
    void importsEnumsUnionsAndTraitBoundsWithRuntimeDispatch() throws Exception {
        write("lib/colors.rasta", """
                pub enum Color { Red, Green, Blue }

                pub union Boxed { Empty, Full(Int) }

                pub trait Twice {
                    fn twice(self) -> Int;
                }

                give Twice for Int {
                    fn twice(self) -> Int { self * 2 }
                }

                pub fn applyTwice<T: Twice>(value: T) -> Int {
                    value.twice()
                }
                """);
        Path main = write("main.rasta", """
                use lib.colors.{ Color, Boxed, Trait, applyTwice };

                fn main() {
                    print(Color.Green);
                    let boxed = Boxed.Full(42);
                    let value = match boxed {
                        Boxed.Empty => 0,
                        Boxed.Full(n) => n,
                    };
                    print(value);
                    print(applyTwice(7));
                }
                """.replace("Trait, ", ""));
        assertEquals("""
                lib.colors.Color.Green
                42
                14""", run(main));
    }

    @Test
    void modulesKeepPrivateNamesSeparateAndExportValuesAndInterfaces() throws Exception {
        write("lib/one.rasta", """
                fn helper() -> Int { 1 }
                pub fn one() -> Int { helper() }
                pub let base = 40;

                pub interface Greeter {
                    fn greet(self) -> Text;
                }

                pub struct Person { name: Text }

                give Greeter for Person {
                    fn greet(self) -> Text { "hi " + self.name }
                }
                """);
        write("lib/two.rasta", """
                use lib.one.Greeter;
                fn helper() -> Int { 2 }
                pub fn two() -> Int { helper() }
                pub fn welcome(g: Greeter) -> Text { g.greet() }
                """);
        Path main = write("main.rasta", """
                use lib.one.{ one, base, Person, Greeter };
                use lib.two.{ two, welcome };

                fn main() {
                    print(one() + two() + base);
                    let person = Person { name: "rasta" };
                    print(welcome(person));
                    print(person is Greeter);
                }
                """);
        assertEquals("""
                43
                hi rasta
                true""", run(main));
    }

    @Test
    void bitsetsCarryImportedEnumsAndCompanionTagsAcrossModules() throws Exception {
        write("lib/tide.rasta", """
                pub enum Tide { Low, Slack, High }

                pub fn rough() -> bitset of Tide {
                    [Low, High]
                }
                """);
        Path main = write("main.rasta", """
                use lib.tide.{ Tide, rough };

                fn main() {
                    let flags: bitset of Tide = [Tide.Slack] | rough();
                    print(flags);
                    print(Tide.Slack in flags);
                    for tide in flags {
                        print(tide);
                    }
                    print(flags is bitset of Tide);
                }
                """);
        assertEquals("""
                [lib.tide.Tide.Low, lib.tide.Tide.Slack, lib.tide.Tide.High]
                true
                lib.tide.Tide.Low
                lib.tide.Tide.Slack
                lib.tide.Tide.High
                true""", run(main));
    }

    @Test
    void privateMissingModuleDuplicateAndCycleErrorsAreLocated() throws Exception {
        write("math/vector.rasta", """
                pub fn add(a: Int, b: Int) -> Int { a + b }
                fn hidden() -> Int { 1 }
                """);
        Path privateUse = write("private.rasta", """
                use math.vector.hidden;
                print(hidden());
                """);
        RastaSyntaxException privateError = checkError(privateUse);
        assertTrue(privateError.getMessage().contains(
                "item hidden in module math.vector is private"), privateError.getMessage());
        assertEquals(1, privateError.line());

        Path missingItem = write("missing-item.rasta", """
                use math.vector.nope;
                """);
        assertTrue(checkError(missingItem).getMessage().contains(
                "module math.vector has no item nope"));

        Path missingModule = write("missing-module.rasta", """
                use math.nope.add;
                """);
        assertTrue(checkError(missingModule).getMessage().contains(
                "cannot find module: math.nope"));

        Path duplicate = write("duplicate.rasta", """
                fn add() { 1 }
                use math.vector.add;
                """);
        assertTrue(checkError(duplicate).getMessage().contains(
                "duplicate definition: add"));

        Path cycleRoot = write("main.rasta", """
                use cycle.a.one;
                print(one());
                """);
        write("cycle/a.rasta", """
                use cycle.b.two;
                pub fn one() -> Int { two() + 1 }
                """);
        write("cycle/b.rasta", """
                use cycle.a.one;
                pub fn two() -> Int { one() }
                """);
        RastaSyntaxException cycle = checkError(cycleRoot);
        assertTrue(cycle.getMessage().contains("import cycle"), cycle.getMessage());
        assertTrue(cycle.getMessage().contains("cycle.a"), cycle.getMessage());
        assertTrue(cycle.getMessage().contains("cycle.b"), cycle.getMessage());
    }

    @Test
    void libraryModulesAllowDeclarationsAndUsePubIsTopLevelOnly() throws Exception {
        write("lib/noisy.rasta", """
                pub fn add(a: Int, b: Int) -> Int { a + b }
                print("side effect");
                """);
        Path main = write("main.rasta", """
                use lib.noisy.add;
                print(add(1, 2));
                """);
        RastaSyntaxException library = checkError(main);
        assertTrue(library.getMessage().contains("permits declarations only"),
                library.getMessage());

        Path nestedUse = write("nested-use.rasta", """
                fn main() {
                    use std.math.square;
                }
                """);
        RastaSyntaxException useError = checkError(nestedUse);
        assertTrue(useError.getMessage().contains("use only at module top level"),
                useError.getMessage());

        Path nestedPub = write("nested-pub.rasta", """
                fn main() {
                    pub fn helper() { 1 }
                }
                """);
        RastaSyntaxException pubError = checkError(nestedPub);
        assertTrue(pubError.getMessage().contains("pub only at module top level"),
                pubError.getMessage());
    }
}
