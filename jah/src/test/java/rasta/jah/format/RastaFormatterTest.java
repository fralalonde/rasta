package rasta.jah.format;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RastaFormatterTest {

    @Test
    void formatsWithSaneDefaultsAndIsIdempotent() {
        String source = "fn main(){let x=1+2;if x>0{print(\"hi\")}else{print(\"lo\")}}\n";
        String expected = """
                fn main() {
                    let x = 1 + 2;
                    if x > 0 {
                        print("hi")
                    } else {
                        print("lo")
                    }
                }
                """;
        String formatted = RastaFormatter.format(source, "main.rasta", new FormatConfig());
        assertEquals(expected, formatted);
        assertEquals(formatted,
                RastaFormatter.format(formatted, "main.rasta", new FormatConfig()));
    }

    @Test
    void honorsConfigWidthIndentAndInlineOverrides() {
        FormatConfig config = new FormatConfig();
        config.set("indent", "2");
        config.set("max-width", "40");
        String source = "fn main(){let value=someFunction(firstArgument,secondArgument,thirdArgument)}\n";
        String formatted = RastaFormatter.format(source, "wide.rasta", config);
        for (String line : formatted.split("\n")) {
            assertTrue(line.length() <= 40, "line too long: " + line);
        }
        assertTrue(formatted.contains("\n  let value = someFunction("), formatted);
        assertTrue(formatted.contains("firstArgument, secondArgument"), formatted);

        String inline = "// jahfmt: indent=3, max-width=60\nfn main(){print(1)}\n";
        String inlineFormatted = RastaFormatter.format(inline, "inline.rasta",
                new FormatConfig());
        assertTrue(inlineFormatted.contains("   print(1)"), inlineFormatted);
    }

    @Test
    void configuresNewlinesTrailingNewlineAndBlankLines() {
        FormatConfig config = new FormatConfig();
        config.set("newline", "crlf");
        config.set("trailing-newline", "false");
        config.set("max-blank-lines", "0");
        config.set("indent", "2");
        String formatted = RastaFormatter.format(
                "\n\nfn main(){\n\n\nprint(1)\n\n\n}\n\n",
                "opts.rasta", config);
        assertEquals("fn main() {\r\n  print(1)\r\n}", formatted);
    }

    @Test
    void preservesCommentsShebangAndDisabledRegions() {
        String source = """
                #!/usr/bin/env rasta
                // header

                fn main() { // open note
                    let x = 1; // trailing
                    /* block */ let y = 2;
                    // jahfmt: off
                    fn     ugly( ){  print(  3 )  }
                    // jahfmt: on
                    print(x + y)
                }
                """;
        String formatted = RastaFormatter.format(source, "script.rasta", new FormatConfig());
        assertTrue(formatted.startsWith("#!/usr/bin/env rasta\n"), formatted);
        assertTrue(formatted.contains("// header\n\nfn main() { // open note"), formatted);
        assertTrue(formatted.contains("let x = 1; // trailing"), formatted);
        assertTrue(formatted.contains("fn     ugly( ){  print(  3 )  }"), formatted);
        assertTrue(formatted.contains("print(x + y)"), formatted);
        assertEquals(formatted,
                RastaFormatter.format(formatted, "script.rasta", new FormatConfig()));
    }

    @Test
    void separatesComparisonsFromGenericAngles() {
        String source = """
                struct Box<T>{value:T}
                fn f<T:Show>(x:List<Int>,y:Map<Text,List<Int>>)->Bool{x<y && x>0}
                """;
        String formatted = RastaFormatter.format(source, "types.rasta", new FormatConfig());
        assertTrue(formatted.contains("struct Box<T> {"), formatted);
        assertTrue(formatted.contains("fn f<T: Show>("), formatted);
        assertTrue(formatted.contains("y: Map<Text, List<Int>>"), formatted);
        assertTrue(formatted.contains("x < y && x > 0"), formatted);
        assertFalse(formatted.contains("T: Show> ("), formatted);
    }

    @Test
    void formatsMatchArmsStructLiteralsAndEmptyBlocks() {
        String source = """
                fn main(){let p=Point{x:1,y:2};let m=match p{Point{x:1,y}=>1,Point{x,y}if y>2=>x,_=>0};if m>0{}}
                """;
        String formatted = RastaFormatter.format(source, "match.rasta", new FormatConfig());
        String expected = """
                fn main() {
                    let p = Point { x: 1, y: 2 };
                    let m = match p {
                        Point { x: 1, y } => 1,
                        Point { x, y } if y > 2 => x,
                        _ => 0
                    };
                    if m > 0 {}
                }
                """;
        assertEquals(expected, formatted);
    }
}
