package rasta.lsp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RastaDefinitionsTest {

    @TempDir
    Path dir;

    private Path write(String name, String content) throws Exception {
        Path file = dir.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private static int[] positionOfLast(String text, String token) {
        int index = text.lastIndexOf(token);
        int line = 0;
        int lineStart = 0;
        for (int i = 0; i < index; i++) {
            if (text.charAt(i) == '\n') {
                line++;
                lineStart = i + 1;
            }
        }
        return new int[] {line, index - lineStart};
    }

    @Test
    void resolvesLocalSymbolsImportsAndEnumBranches() throws Exception {
        Path tools = write("lib/tools.rasta", """
                pub fn helper() -> Int {
                    7
                }
                """);
        Path colors = write("lib/colors.rasta", """
                pub enum Color { Red, Green }
                """);
        String mainText = """
                use lib.tools.helper;
                use lib.colors.Color;

                fn local(value: Int) -> Int {
                    let twice = value * 2;
                    twice
                }

                fn main() {
                    print(helper());
                    print(local(5));
                    print(Color.Green);
                }
                """;
        Path main = write("main.rasta", mainText);
        String uri = main.toUri().toString();

        int[] helperPos = positionOfLast(mainText, "helper());");
        JsonObject helper = RastaDefinitions.find(mainText, uri, helperPos[0], helperPos[1]);
        assertNotNull(helper);
        assertEquals(tools.toUri().toString(), helper.get("uri").getAsString());
        JsonObject helperRange = helper.getAsJsonObject("range");
        assertEquals(0, helperRange.getAsJsonObject("start").get("line").getAsInt());
        assertEquals(7, helperRange.getAsJsonObject("start").get("character").getAsInt());

        int[] localPos = positionOfLast(mainText, "local(5));");
        JsonObject local = RastaDefinitions.find(mainText, uri, localPos[0], localPos[1]);
        assertNotNull(local);
        assertEquals(uri, local.get("uri").getAsString());
        assertEquals(3, local.getAsJsonObject("range").getAsJsonObject("start")
                .get("line").getAsInt());
        assertEquals(3, local.getAsJsonObject("range").getAsJsonObject("start")
                .get("character").getAsInt());

        int[] twicePos = positionOfLast(mainText, "twice\n}");
        JsonObject twice = RastaDefinitions.find(mainText, uri, twicePos[0], twicePos[1]);
        assertNotNull(twice);
        assertEquals(4, twice.getAsJsonObject("range").getAsJsonObject("start")
                .get("line").getAsInt());
        assertEquals(8, twice.getAsJsonObject("range").getAsJsonObject("start")
                .get("character").getAsInt());

        int[] valuePos = positionOfLast(mainText, "value * 2");
        JsonObject value = RastaDefinitions.find(mainText, uri, valuePos[0], valuePos[1]);
        assertNotNull(value);
        assertEquals(3, value.getAsJsonObject("range").getAsJsonObject("start")
                .get("line").getAsInt());
        assertEquals(9, value.getAsJsonObject("range").getAsJsonObject("start")
                .get("character").getAsInt());

        int[] colorPos = positionOfLast(mainText, "Color.Green");
        JsonObject color = RastaDefinitions.find(mainText, uri, colorPos[0], colorPos[1]);
        assertNotNull(color);
        assertEquals(colors.toUri().toString(), color.get("uri").getAsString());
        assertEquals(0, color.getAsJsonObject("range").getAsJsonObject("start")
                .get("line").getAsInt());

        int[] greenPos = positionOfLast(mainText, "Green");
        JsonObject green = RastaDefinitions.find(mainText, uri, greenPos[0], greenPos[1]);
        assertNotNull(green);
        assertEquals(colors.toUri().toString(), green.get("uri").getAsString());
        assertEquals(0, green.getAsJsonObject("range").getAsJsonObject("start")
                .get("line").getAsInt());
        assertEquals(22, green.getAsJsonObject("range").getAsJsonObject("start")
                .get("character").getAsInt());

        assertNull(RastaDefinitions.find(mainText, uri, 0, 0));
    }
}
