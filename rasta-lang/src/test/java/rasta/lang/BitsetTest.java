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

class BitsetTest {

    private void check(String code) {
        var program = new Parser(new Lexer(code, "t.rasta").tokenize(), "t.rasta")
                .parseProgram();
        TypeChecker.check(program, "t.rasta");
    }

    private RastaSyntaxException error(String code) {
        return assertThrows(RastaSyntaxException.class, () -> check(code));
    }

    @Test
    void enumBitsetsLiteralsOpsMembershipAndIteration() {
        String code = """
                enum Tide { Low, Slack, High }

                let rough: bitset of Tide = [Low, High];
                print(rough);
                print(Slack in rough);
                print(High in rough);
                print(rough | [Slack]);
                print(rough & [High]);
                print(rough - [Low]);
                print(rough == [Low, High]);
                let inferred = [Low, Slack];
                print(inferred);
                let current: Tide = Slack;
                print([current]);
                for tide in rough {
                    print("iter " + tide);
                }
                fn has(flags: bitset of Tide, value: Tide) -> Bool {
                    value in flags
                }
                print(has([Slack], Slack));
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                [Tide.Low, Tide.High]
                false
                true
                [Tide.Low, Tide.Slack, Tide.High]
                [Tide.High]
                [Tide.High]
                true
                [Tide.Low, Tide.Slack]
                [Tide.Slack]
                iter Tide.Low
                iter Tide.High
                true""", RastaTestSupport.output(code));
    }

    @Test
    void constantBitsetsOnEnumsResolveAtRuntime() {
        String code = """
                enum Color { Red, Green, Blue }
                let warm: bitset of Color = [Red];
                print(Green in warm);
                print(([Red] | [Green]) == [Red, Green]);
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("false\ntrue", RastaTestSupport.output(code));
    }

    @Test
    void rangeBitsetsIncludeMultiwordDomainsAndCallExpectations() {
        String code = """
                let flags: bitset of 0..63 = [0, 1, 63];
                print(flags);
                print(63 in flags);
                print(64 in flags);
                print(flags - [0]);
                let bits: bitset of 0..63 = [0, 63];
                for bit in bits {
                    print("bit " + bit);
                }
                let large: bitset of 0..1023 = [1000, 5];
                print(1000 in large);
                print(large - [5]);
                fn isEmpty(flags: bitset of 0..7) -> Bool {
                    flags == []
                }
                enum Tide { Low, High }
                fn accepts(flags: bitset of Tide) -> Bool {
                    Low in flags
                }
                print(accepts([]));
                print(accepts([Low]));
                print(isEmpty([]));
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                [0, 1, 63]
                true
                false
                [1, 63]
                bit 0
                bit 63
                true
                [1000]
                false
                true
                true""", RastaTestSupport.output(code));
    }

    @Test
    void companionTagEnumsBridgeWithBitsetsAndIs() {
        String code = """
                union Shape { Point, Circle(Float), Rect(Float, Float) }

                let tags: bitset of Shape.Tag = [Shape.Tag.Circle, Shape.Tag.Rect];
                let circle = Shape.Circle(2.0);
                print(discriminant(circle) in tags);
                print(discriminant(Shape.Point) in tags);
                print(tags - [Shape.Tag.Rect]);
                print(tags is bitset of Shape.Tag);
                print(circle is bitset of Shape.Tag);
                for tag in tags {
                    print(tag);
                }
                """;
        assertDoesNotThrow(() -> check(code));
        assertEquals("""
                true
                false
                [Shape.Tag.Circle]
                true
                false
                Shape.Tag.Circle
                Shape.Tag.Rect""", RastaTestSupport.output(code));
    }

    @Test
    void bitsetDiagnosticsAreLocatedAndClear() {
        RastaSyntaxException empty = error("let s = [];");
        assertTrue(empty.getMessage().contains("bitset literal needs a type annotation"),
                empty.getMessage());

        RastaSyntaxException numericInference = error("let s = [1, 2];");
        assertTrue(numericInference.getMessage().contains("bitset literal needs a type annotation"),
                numericInference.getMessage());

        RastaSyntaxException badDomain = error("let s: bitset of Int = [];");
        assertTrue(badDomain.getMessage().contains("bitset domain must be an enum"),
                badDomain.getMessage());

        RastaSyntaxException badRange = error("let s: bitset of 5..2 = [];");
        assertTrue(badRange.getMessage().contains("bitset range wants 0 <= min <= max"),
                badRange.getMessage());

        RastaSyntaxException tooWide = error("let s: bitset of 0..5000 = [];");
        assertTrue(tooWide.getMessage().contains("bitset range width must be 1..4096"),
                tooWide.getMessage());

        RastaSyntaxException outOfRange = error("let s: bitset of 0..7 = [8];");
        assertTrue(outOfRange.getMessage().contains("bitset element out of range: 8"),
                outOfRange.getMessage());

        RastaSyntaxException wrongElement = error("""
                enum Tide { Low, High }
                let s: bitset of 0..7 = [Low];
                """);
        assertTrue(wrongElement.getMessage().contains("expected Int, got Tide"),
                wrongElement.getMessage());

        RastaSyntaxException wrongEnumElement = error("""
                enum Tide { Low, High }
                enum Wave { Small, Big }
                let s: bitset of Tide = [Small];
                """);
        assertTrue(wrongEnumElement.getMessage().contains("expected Tide, got Wave"),
                wrongEnumElement.getMessage());

        RastaSyntaxException mixedDomains = error("""
                enum Tide { Low, High }
                enum Wave { Small, Big }
                let t: bitset of Tide = [Low];
                let w: bitset of Wave = [Small];
                t | w
                """);
        assertTrue(mixedDomains.getMessage().contains("bitset domains differ"),
                mixedDomains.getMessage());

        RastaSyntaxException wrongMembership = error("""
                enum Tide { Low, High }
                let t: bitset of Tide = [Low];
                1 in t
                """);
        assertTrue(wrongMembership.getMessage().contains("left operand of in"),
                wrongMembership.getMessage());

        RastaSyntaxException badRight = error("""
                enum Tide { Low, High }
                1 in 2
                """);
        assertTrue(badRight.getMessage().contains("in: want a bitset on the right"),
                badRight.getMessage());
    }
}
