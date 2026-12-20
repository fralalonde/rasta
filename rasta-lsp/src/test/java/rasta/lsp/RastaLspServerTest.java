package rasta.lsp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RastaLspServerTest {

    private static String frame(String json) {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        return "Content-Length: " + body.length + "\r\n\r\n" + json;
    }

    private static List<JsonObject> converse(String... messages) throws Exception {
        StringBuilder inText = new StringBuilder();
        for (String message : messages) {
            inText.append(frame(message));
        }
        ByteArrayInputStream in = new ByteArrayInputStream(inText.toString().getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        RastaLspServer.run(in, out, new PrintStream(OutputStream.nullOutputStream()));

        List<JsonObject> replies = new ArrayList<>();
        LspTransport reader = new LspTransport(new ByteArrayInputStream(out.toByteArray()), new ByteArrayOutputStream());
        Gson gson = new Gson();
        String raw;
        while ((raw = reader.readMessage()) != null) {
            replies.add(gson.fromJson(raw, JsonObject.class));
        }
        return replies;
    }

    private static JsonObject responseById(List<JsonObject> messages, int id) {
        for (JsonObject message : messages) {
            if (message.has("id") && !message.get("id").isJsonNull() && message.get("id").getAsInt() == id) {
                return message;
            }
        }
        throw new AssertionError("no response for id " + id + " in " + messages);
    }

    private static List<JsonObject> notifications(List<JsonObject> messages, String method) {
        List<JsonObject> result = new ArrayList<>();
        for (JsonObject message : messages) {
            if (message.has("method") && method.equals(message.get("method").getAsString())) {
                result.add(message);
            }
        }
        return result;
    }

    @Test
    void initializeCapabilitiesAdvertiseFeatures() throws Exception {
        List<JsonObject> replies = converse(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}");
        JsonObject result = responseById(replies, 1).getAsJsonObject("result");
        JsonObject caps = result.getAsJsonObject("capabilities");
        assertEquals(1, caps.get("textDocumentSync").getAsInt());
        assertTrue(caps.get("hoverProvider").getAsBoolean());
        assertTrue(caps.get("definitionProvider").getAsBoolean());
        assertTrue(caps.has("completionProvider"));
        JsonObject sem = caps.getAsJsonObject("semanticTokensProvider");
        assertTrue(sem.get("full").getAsBoolean());
        JsonArray tokenTypes = sem.getAsJsonObject("legend").getAsJsonArray("tokenTypes");
        assertTrue(tokenTypes.size() >= 8);
        assertEquals("keyword", tokenTypes.get(0).getAsString());
        assertEquals("rasta-lsp", result.getAsJsonObject("serverInfo").get("name").getAsString());
    }

    @Test
    void fullSessionDiagnosticsCompletionHoverSemanticTokens() throws Exception {
        String uri = "file:///tmp/demo.rasta";
        String good = "fn main() {\\n    let x = 1;\\n    print(x);\\n}\\n";
        String open = "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didOpen\",\"params\":{"
                + "\"textDocument\":{\"uri\":\"" + uri + "\",\"languageId\":\"rasta\",\"version\":1,\"text\":\"" + good + "\"}}}";
        String completion = "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"textDocument/completion\",\"params\":{"
                + "\"textDocument\":{\"uri\":\"" + uri + "\"},\"position\":{\"line\":2,\"character\":0}}}";
        String hover = "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"textDocument/hover\",\"params\":{"
                + "\"textDocument\":{\"uri\":\"" + uri + "\"},\"position\":{\"line\":0,\"character\":1}}}";
        String semantic = "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"textDocument/semanticTokens/full\",\"params\":{"
                + "\"textDocument\":{\"uri\":\"" + uri + "\"}}}";
        String bad = "let x = ;";
        String change = "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didChange\",\"params\":{"
                + "\"textDocument\":{\"uri\":\"" + uri + "\",\"version\":2},"
                + "\"contentChanges\":[{\"text\":\"" + bad + "\"}]}}";
        String shutdown = "{\"jsonrpc\":\"2.0\",\"id\":5,\"method\":\"shutdown\"}";
        String exit = "{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}";

        List<JsonObject> replies = converse(open, completion, hover, semantic, change, shutdown, exit);

        // didOpen published no diagnostics for valid source.
        List<JsonObject> diags = notifications(replies, "textDocument/publishDiagnostics");
        assertEquals(2, diags.size());
        assertEquals(0, diags.get(0).getAsJsonObject("params").getAsJsonArray("diagnostics").size());

        // Completion has keywords, builtins, and identifiers from the document.
        JsonArray items = responseById(replies, 2).getAsJsonObject("result").getAsJsonArray("items");
        List<String> labels = new ArrayList<>();
        for (JsonElement item : items) {
            labels.add(item.getAsJsonObject().get("label").getAsString());
        }
        assertTrue(labels.contains("let"), labels.toString());
        assertTrue(labels.contains("struct"), labels.toString());
        assertTrue(labels.contains("union"), labels.toString());
        assertTrue(labels.contains("discriminant"), labels.toString());
        assertTrue(labels.contains("print"), labels.toString());
        assertTrue(labels.contains("main"), labels.toString());

        // Hover on `fn`.
        JsonObject hoverResult = responseById(replies, 3).getAsJsonObject("result");
        String hoverText = hoverResult.getAsJsonObject("contents").get("value").getAsString();
        assertTrue(hoverText.contains("**fn**"), hoverText);

        // Semantic tokens: non-empty, multiple of 5 numbers.
        JsonArray data = responseById(replies, 4).getAsJsonObject("result").getAsJsonArray("data");
        assertTrue(data.size() > 5);
        assertEquals(0, data.size() % 5);

        // didChange published an error diagnostic with reason + position.
        JsonObject second = diags.get(1).getAsJsonObject("params").getAsJsonArray("diagnostics").get(0).getAsJsonObject();
        assertEquals(1, second.get("severity").getAsInt());
        assertTrue(second.get("message").getAsString().contains("unexpected ';'"),
                second.get("message").getAsString());
        JsonObject start = second.getAsJsonObject("range").getAsJsonObject("start");
        assertEquals(0, start.get("line").getAsInt());
        assertEquals(8, start.get("character").getAsInt());

        // Shutdown returns null result.
        assertTrue(responseById(replies, 5).get("result").isJsonNull());
    }

    @Test
    void completionFiltersByPrefix() {
        JsonObject result = RastaLspFeatures.completions("pr", 0, 2);
        JsonArray items = result.getAsJsonArray("items");
        List<String> labels = new ArrayList<>();
        for (JsonElement item : items) {
            labels.add(item.getAsJsonObject().get("label").getAsString());
        }
        assertTrue(labels.contains("print"), labels.toString());
        assertTrue(labels.contains("pred"), labels.toString());
        assertFalse(labels.contains("fn"), labels.toString());
    }

    @Test
    void semanticTokensClassifyCommentsStringsTypesKeywords() {
        List<RastaSemanticTokens.Span> spans = RastaSemanticTokens.scan(
                "// hot\nstruct Point { x: Int }\nprint(\"love\")\nif true { 42 }\n");
        assertNotNull(spans);
        assertTrue(spans.stream().anyMatch(s -> s.type() == 6 && s.line() == 0), spans.toString());
        assertTrue(spans.stream().anyMatch(s -> s.type() == 3 && s.line() == 1), spans.toString());
        assertTrue(spans.stream().anyMatch(s -> s.type() == 0 && s.line() == 1), spans.toString());
        assertTrue(spans.stream().anyMatch(s -> s.type() == 4 && s.line() == 2), spans.toString());
        assertTrue(spans.stream().anyMatch(s -> s.type() == 8 && s.line() == 3), spans.toString());
        assertTrue(spans.stream().anyMatch(s -> s.type() == 5 && s.line() == 3), spans.toString());
    }

    @Test
    void diagnosticsIncludeStaticTypeErrorsWithSpan() {
        JsonArray diagnostics = RastaDiagnostics.compute(
                "fn add(x: Int) -> Int { x + 1 }\nadd(\"no\")\n", "typed.rasta");
        assertEquals(1, diagnostics.size());
        JsonObject d = diagnostics.get(0).getAsJsonObject();
        String message = d.get("message").getAsString();
        assertTrue(message.contains("expected Int, got Text"), message);
        JsonObject start = d.getAsJsonObject("range").getAsJsonObject("start");
        assertEquals(1, start.get("line").getAsInt());
        assertEquals(4, start.get("character").getAsInt());
    }

    @Test
    void diagnosticsValidateImportedModuleGraph(@TempDir Path dir) throws Exception {
        Path lib = dir.resolve("lib");
        Files.createDirectories(lib);
        Files.writeString(lib.resolve("math.rasta"), """
                pub fn add(a: Int, b: Int) -> Int { a + b }
                fn hidden() -> Int { 1 }
                """);
        Path main = dir.resolve("main.rasta");
        String uri = main.toUri().toString();

        JsonArray good = RastaDiagnostics.compute("""
                use lib.math.add;
                print(add(1, 2));
                """, uri);
        assertEquals(0, good.size(), good.toString());

        JsonArray privateUse = RastaDiagnostics.compute("""
                use lib.math.hidden;
                print(hidden());
                """, uri);
        assertEquals(1, privateUse.size(), privateUse.toString());
        String message = privateUse.get(0).getAsJsonObject().get("message").getAsString();
        assertTrue(message.contains("is private"), message);
        JsonObject start = privateUse.get(0).getAsJsonObject()
                .getAsJsonObject("range").getAsJsonObject("start");
        assertEquals(0, start.get("line").getAsInt());
    }

    @Test
    void definitionRequestResolvesLocalSymbol() throws Exception {
        String uri = "file:///tmp/definition-demo.rasta";
        String code = "fn helper() -> Int { 1 }\nprint(helper());\n";
        String escaped = code.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
        String open = "{\"jsonrpc\":\"2.0\",\"method\":\"textDocument/didOpen\",\"params\":{"
                + "\"textDocument\":{\"uri\":\"" + uri + "\",\"languageId\":\"rasta\","
                + "\"version\":1,\"text\":\"" + escaped + "\"}}}";
        String definition = "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"textDocument/definition\","
                + "\"params\":{\"textDocument\":{\"uri\":\"" + uri + "\"},"
                + "\"position\":{\"line\":1,\"character\":8}}}";
        List<JsonObject> replies = converse(open, definition,
                "{\"jsonrpc\":\"2.0\",\"id\":8,\"method\":\"shutdown\"}",
                "{\"jsonrpc\":\"2.0\",\"method\":\"exit\"}");
        JsonObject result = responseById(replies, 7).getAsJsonObject("result");
        assertEquals(uri, result.get("uri").getAsString());
        JsonObject start = result.getAsJsonObject("range").getAsJsonObject("start");
        assertEquals(0, start.get("line").getAsInt());
        assertEquals(3, start.get("character").getAsInt());
        JsonObject end = result.getAsJsonObject("range").getAsJsonObject("end");
        assertEquals(9, end.get("character").getAsInt());
    }

    @Test
    void unknownMethodReturnsProtocolError() throws Exception {
        List<JsonObject> replies = converse(
                "{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"dread/unknown\",\"params\":{}}");
        JsonObject response = responseById(replies, 9);
        assertEquals(-32601, response.getAsJsonObject("error").get("code").getAsInt());
    }
}
