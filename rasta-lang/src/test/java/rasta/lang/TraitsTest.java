package rasta.lang;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Parser;
import rasta.lang.parser.RastaSyntaxException;
import rasta.lang.types.TypeChecker;

class TraitsTest {

    private void check(String code) {
        var program = new Parser(new Lexer(code, "t.rasta").tokenize(), "t.rasta")
                .parseProgram();
        TypeChecker.check(program, "t.rasta");
    }

    private RastaSyntaxException error(String code) {
        return assertThrows(RastaSyntaxException.class, () -> check(code));
    }

    @Test
    void traitsDispatchThroughBoundsAndConcreteTypes() {
        String code = """
                trait Show {
                    fn show(self) -> Text;
                }
                trait Loud {
                    fn label(self) -> Text;
                    fn shout(self) -> Text {
                        self.label() + "!"
                    }
                }
                struct Point { x: Int, y: Int }
                give Show for Point {
                    fn show(self) -> Text {
                        "(" + self.x + ", " + self.y + ")"
                    }
                }
                give Loud for Point {
                    fn label(self) -> Text {
                        "point " + self.show()
                    }
                }
                give Show for Int {
                    fn show(self) -> Text { "int " + self }
                }
                fn render<T: Show>(value: T) -> Text { value.show() }
                fn shout<T: Show + Loud>(value: T) -> Text {
                    value.shout() + "/" + value.show()
                }
                let p = Point { x: 1, y: 2 };
                print(render(p));
                print(p.show());
                print(p.shout());
                print(render(41));
                print(shout(p));
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                (1, 2)
                (1, 2)
                point (1, 2)!
                int 41
                point (1, 2)!/(1, 2)""", RastaTestSupport.output(code));
    }

    @Test
    void traitsCoverEnumsUnionsBuiltinsAndGenericPayloads() {
        String code = """
                trait Show { fn show(self) -> Text; }
                struct Box<T> { value: T }
                union Option<T> { Some(T), None }
                enum Tide { Low, High }
                union Shape { Dot, Tick(Int) }
                give Show for Tide {
                    fn show(self) -> Text {
                        if self == Tide.Low { "low" } else { "high" }
                    }
                }
                give Show for Shape {
                    fn show(self) -> Text {
                        match self {
                            Shape.Dot => "dot",
                            Shape.Tick(n) => "tick",
                        }
                    }
                }
                give Show for Int { fn show(self) -> Text { "i" + self } }
                give Show for Text { fn show(self) -> Text { "\\"" + self + "\\"" } }
                fn unbox<T: Show>(b: Box<T>) -> Text { b.value.show() }
                fn describe<T: Show>(o: Option<T>) -> Text {
                    match o {
                        Option.Some(v) => v.show(),
                        Option.None => "none",
                    }
                }
                print(Tide.High.show());
                print(Shape.Tick(2).show());
                print(unbox(Box { value: 7 }));
                print(describe(Option.Some("hi")));
                print(describe(Option.None));
                print(3.show() + "|" + "xo".show());
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                high
                tick
                i7
                "hi"
                none
                i3|"xo\"""", RastaTestSupport.output(code));
    }

    @Test
    void traitBoundAndMethodErrorsAreLocated() {
        RastaSyntaxException unknownTrait = error("""
                fn f<T: Nope>(x: T) -> T { x }
                """);
        assertTrue(unknownTrait.getMessage().contains("unknown trait: Nope"),
                unknownTrait.getMessage());

        RastaSyntaxException duplicateBound = error("""
                trait Show { fn show(self) -> Text; }
                fn f<T: Show + Show>(x: T) -> T { x }
                """);
        assertTrue(duplicateBound.getMessage().contains("duplicate trait bound: Show"),
                duplicateBound.getMessage());

        RastaSyntaxException unsatisfied = error("""
                trait Show { fn show(self) -> Text; }
                struct Point { x: Int }
                give Show for Point { fn show(self) -> Text { "p" } }
                fn render<T: Show>(v: T) -> Text { v.show() }
                print(render(1));
                """);
        assertTrue(unsatisfied.getMessage().contains(
                "argument 1 of render: type Int does not implement trait Show"),
                unsatisfied.getMessage());

        RastaSyntaxException unknownMethod = error("""
                trait Show { fn show(self) -> Text; }
                fn f<T: Show>(x: T) -> Text { x.label() }
                """);
        assertTrue(unknownMethod.getMessage().contains("no trait method .label for T"),
                unknownMethod.getMessage());

        RastaSyntaxException ambiguous = error("""
                trait A { fn show(self) -> Text; }
                trait B { fn show(self) -> Text; }
                fn f<T: A + B>(x: T) -> Text { x.show() }
                """);
        assertTrue(ambiguous.getMessage().contains(
                "ambiguous trait method .show for T from A and B"),
                ambiguous.getMessage());

        RastaSyntaxException traitValue = error("""
                trait Show { fn show(self) -> Text; }
                let x: Show = 1;
                """);
        assertTrue(traitValue.getMessage().contains(
                "trait Show is a contract, not a value type"), traitValue.getMessage());

        RastaSyntaxException genericGive = error("""
                trait Show { fn show(self) -> Text; }
                struct Box<T> { value: T }
                give Show for Box<Int> { fn show(self) -> Text { "b" } }
                """);
        assertTrue(genericGive.getMessage().contains(
                "give target must be a non-generic named type: Box<Int>"),
                genericGive.getMessage());

        RastaSyntaxException rigid = error("""
                fn bad<T>(x: T) -> T { 1 }
                """);
        assertTrue(rigid.getMessage().contains("expected T, got Int"), rigid.getMessage());
    }

    @Test
    void giveAndTraitDeclarationsRejectBadShapes() {
        RastaSyntaxException missingMethod = error("""
                trait Show {
                    fn show(self) -> Text;
                    fn label(self) -> Text;
                }
                struct Point { x: Int }
                give Show for Point { fn show(self) -> Text { "p" } }
                """);
        assertTrue(missingMethod.getMessage().contains("misses methods: label"),
                missingMethod.getMessage());

        RastaSyntaxException extraMethod = error("""
                trait Show { fn show(self) -> Text; }
                struct Point { x: Int }
                give Show for Point {
                    fn show(self) -> Text { "p" }
                    fn label(self) -> Text { "x" }
                }
                """);
        assertTrue(extraMethod.getMessage().contains("trait Show has no method label"),
                extraMethod.getMessage());

        RastaSyntaxException duplicateGive = error("""
                trait Show { fn show(self) -> Text; }
                struct Point { x: Int }
                give Show for Point { fn show(self) -> Text { "a" } }
                give Show for Point { fn show(self) -> Text { "b" } }
                """);
        assertTrue(duplicateGive.getMessage().contains("duplicate give: Show for Point"),
                duplicateGive.getMessage());

        RastaSyntaxException duplicateMethod = error("""
                trait Show { fn show(self) -> Text; }
                struct Point { x: Int }
                give Show for Point {
                    fn show(self) -> Text { "a" }
                    fn show(self) -> Text { "b" }
                }
                """);
        assertTrue(duplicateMethod.getMessage().contains("duplicate give method: show"),
                duplicateMethod.getMessage());

        RastaSyntaxException paramType = error("""
                trait Show { fn show(self, n: Int) -> Text; }
                struct Point { x: Int }
                give Show for Point {
                    fn show(self, n: Text) -> Text { "p" }
                }
                """);
        assertTrue(paramType.getMessage().contains(
                "give Show for Point: method show parameter 2 wants Int, got Text"),
                paramType.getMessage());

        RastaSyntaxException returnType = error("""
                trait Show { fn show(self) -> Text; }
                struct Point { x: Int }
                give Show for Point { fn show(self) -> Int { 1 } }
                """);
        assertTrue(returnType.getMessage().contains(
                "give Show for Point: method show wants return Text, got Int"),
                returnType.getMessage());

        RastaSyntaxException bodyType = error("""
                trait Show { fn show(self) -> Text; }
                struct Point { x: Int }
                give Show for Point { fn show(self) -> Text { 1 } }
                """);
        assertTrue(bodyType.getMessage().contains(
                "method Show.show for Point: expected Text, got Int"),
                bodyType.getMessage());

        RastaSyntaxException defaultBody = error("""
                trait Bad {
                    fn show(self) -> Text { 1 }
                }
                """);
        assertTrue(defaultBody.getMessage().contains(
                "method Bad.show: expected Text, got Int"),
                defaultBody.getMessage());

        RastaSyntaxException paramCount = error("""
                trait Show { fn show(self) -> Text; }
                struct Point { x: Int }
                give Show for Point { fn show(self, n: Int) -> Text { "p" } }
                """);
        assertTrue(paramCount.getMessage().contains(
                "give Show for Point: method show wants 1 params, got 2"),
                paramCount.getMessage());

        RastaSyntaxException giveBodyMissing = error("""
                trait Show { fn show(self) -> Text; }
                struct Point { x: Int }
                give Show for Point { fn show(self) -> Text; }
                """);
        assertTrue(giveBodyMissing.getMessage().contains("give method show needs a body"),
                giveBodyMissing.getMessage());

        RastaSyntaxException unknownTrait = error("""
                struct Point { x: Int }
                give Nope for Point { fn show(self) -> Text { "p" } }
                """);
        assertTrue(unknownTrait.getMessage().contains("unknown trait: Nope"),
                unknownTrait.getMessage());
    }

    @Test
    void traitDeclarationBadShapesGiveClearErrors() {
        RastaSyntaxException empty = error("""
                trait Empty { }
                """);
        assertTrue(empty.getMessage().contains("trait Empty wants at least one method"),
                empty.getMessage());

        RastaSyntaxException duplicate = error("""
                trait Show {
                    fn show(self) -> Text;
                    fn show(self) -> Text;
                }
                """);
        assertTrue(duplicate.getMessage().contains("duplicate trait method: show"),
                duplicate.getMessage());

        RastaSyntaxException noSelf = error("""
                trait Show { fn show(x: Int) -> Text; }
                """);
        assertTrue(noSelf.getMessage().contains(
                "trait method Show.show needs self as first parameter"),
                noSelf.getMessage());

        RastaSyntaxException selfTyped = error("""
                trait Show { fn show(self: Int) -> Text; }
                """);
        assertTrue(selfTyped.getMessage().contains(
                "trait method Show.show self parameter is untyped"), selfTyped.getMessage());

        RastaSyntaxException paramUntyped = error("""
                trait Show { fn show(self, other) -> Text; }
                """);
        assertTrue(paramUntyped.getMessage().contains(
                "trait method Show.show parameter other needs a type"),
                paramUntyped.getMessage());

        RastaSyntaxException noReturn = error("""
                trait Show { fn show(self); }
                """);
        assertTrue(noReturn.getMessage().contains(
                "trait method Show.show needs a return type"), noReturn.getMessage());
    }
}
