package rasta.jah.kdl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class KdlParserTest {

    @Test
    void parsesJahStyleKdl() {
        KdlDocument doc = KdlParser.parse("""
                // Jahfile — blunt KDL
                project {
                    name "rasta"
                    group-id "org.rasta"
                    artifact-id "app"
                    count 42
                    ratio 1.5
                    hot true
                    entry "src/main.rasta"

                    properties {
                        answer "42"
                    }

                    dependencies {
                        dependency "org.example:lib:1.2.3"
                        dependency "org.example:other" version="2.0.0" scope="test"
                    }
                }
                """, "Jahfile");
        KdlNode project = doc.first("project");
        assertNotNull(project);
        assertEquals("rasta", project.childString("name", null));
        assertEquals("org.rasta", project.childString("group-id", null));
        assertEquals("src/main.rasta", project.childString("entry", null));

        KdlNode count = project.child("count");
        assertEquals(42L, count.args.get(0));
        KdlNode ratio = project.child("ratio");
        assertEquals(1.5, ratio.args.get(0));
        KdlNode hot = project.child("hot");
        assertEquals(Boolean.TRUE, hot.args.get(0));

        KdlNode props = project.child("properties");
        assertEquals("42", props.child("answer").argString(0, null));

        KdlNode deps = project.child("dependencies");
        assertEquals(2, deps.childrenNamed("dependency").size());
        KdlNode other = deps.childrenNamed("dependency").get(1);
        assertEquals("org.example:other", other.argString(0, null));
        assertEquals("2.0.0", other.propertyString("version", null));
        assertEquals("test", other.propertyString("scope", null));
    }

    @Test
    void allowsSemicolonsAndComments() {
        KdlDocument doc = KdlParser.parse("""
                /* block
                   comment */
                project { name "x"; entry "main.rasta"; } // tail
                """);
        assertEquals("x", doc.first("project").childString("name", null));
        assertEquals("main.rasta", doc.first("project").childString("entry", null));
    }

    @Test
    void syntaxErrorsCarryLocation() {
        KdlException e = assertThrows(KdlException.class,
                () -> KdlParser.parse("project {\n  name \"oops\n}\n", "Jahfile"));
        assertTrue(e.getMessage().startsWith("Jahfile:2:8:"), e.getMessage());
        assertTrue(e.getMessage().contains("unclosed string"), e.getMessage());
    }

    @Test
    void unclosedBlockIsBlunt() {
        KdlException e = assertThrows(KdlException.class,
                () -> KdlParser.parse("project {\n  name \"x\"\n", "Jahfile"));
        assertTrue(e.getMessage().contains("unclosed '{'"), e.getMessage());
    }
}
