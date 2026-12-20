package rasta.lsp;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.util.HashMap;
import java.util.Map;
import rasta.lang.RastaVersion;

/**
 * Rasta language server. Speaks LSP over stdin/stdout. Started by {@code jah serve}.
 * Features: diagnostics on open/change, semantic tokens (syntax coloring),
 * completion, hover. No execution. Blunt.
 */
public final class RastaLspServer {

    private record Doc(String uri, int version, String text) {
    }

    private final LspTransport transport;
    private final Gson gson = new Gson();
    private final Map<String, Doc> docs = new HashMap<>();
    private boolean running = true;

    private RastaLspServer(InputStream in, OutputStream out) {
        this.transport = new LspTransport(in, out);
    }

    public static void main(String[] args) throws IOException {
        run(System.in, System.out, System.err);
    }

    public static void run(InputStream in, OutputStream out, PrintStream log) throws IOException {
        new RastaLspServer(in, out).loop(log);
    }

    private void loop(PrintStream log) throws IOException {
        while (running) {
            String raw = transport.readMessage();
            if (raw == null) {
                break;
            }
            JsonObject message;
            try {
                message = JsonParser.parseString(raw).getAsJsonObject();
            } catch (RuntimeException e) {
                sendError(JsonNull.INSTANCE, -32700, "parse error: " + e.getMessage());
                continue;
            }
            try {
                handle(message);
            } catch (RuntimeException e) {
                JsonElement id = message.get("id");
                if (id != null && !id.isJsonNull()) {
                    sendError(id, -32603, String.valueOf(e.getMessage()));
                } else if (log != null) {
                    log.println("rasta-lsp: " + e.getMessage());
                }
            }
        }
    }

    private void handle(JsonObject message) throws IOException {
        JsonElement id = message.get("id");
        if (!message.has("method")) {
            return; // response to a server request; we send none
        }
        String method = message.get("method").getAsString();
        JsonObject params = message.has("params") && message.get("params").isJsonObject()
                ? message.getAsJsonObject("params")
                : new JsonObject();
        boolean isRequest = id != null && !id.isJsonNull();
        switch (method) {
            case "initialize" -> {
                if (isRequest) {
                    sendResult(id, initializeResult());
                }
            }
            case "initialized" -> {
                // no-op
            }
            case "shutdown" -> {
                if (isRequest) {
                    sendResult(id, JsonNull.INSTANCE);
                }
            }
            case "exit" -> running = false;
            case "textDocument/didOpen" -> didOpen(params);
            case "textDocument/didChange" -> didChange(params);
            case "textDocument/didClose" -> didClose(params);
            case "textDocument/completion" -> {
                if (isRequest) {
                    sendResult(id, completion(params));
                }
            }
            case "textDocument/hover" -> {
                if (isRequest) {
                    sendResult(id, hover(params));
                }
            }
            case "textDocument/definition" -> {
                if (isRequest) {
                    sendResult(id, definition(params));
                }
            }
            case "$/cancelRequest", "$/setTrace" -> {
                // fine to ignore
            }
            case "textDocument/semanticTokens/full" -> {
                if (isRequest) {
                    sendResult(id, semanticTokens(params));
                }
            }
            default -> {
                if (isRequest) {
                    sendError(id, -32601, "method not found: " + method);
                }
            }
        }
    }

    private JsonObject initializeResult() {
        JsonObject legend = new JsonObject();
        JsonArray tokenTypes = new JsonArray();
        for (String type : RastaSemanticTokens.TOKEN_TYPES) {
            tokenTypes.add(type);
        }
        legend.add("tokenTypes", tokenTypes);
        legend.add("tokenModifiers", new JsonArray());

        JsonObject semantic = new JsonObject();
        semantic.add("legend", legend);
        semantic.addProperty("full", true);

        JsonObject completion = new JsonObject();
        JsonArray triggers = new JsonArray();
        triggers.add(".");
        completion.add("triggerCharacters", triggers);

        JsonObject capabilities = new JsonObject();
        capabilities.addProperty("textDocumentSync", 1);
        capabilities.add("completionProvider", completion);
        capabilities.addProperty("hoverProvider", true);
        capabilities.addProperty("definitionProvider", true);
        capabilities.add("semanticTokensProvider", semantic);

        JsonObject serverInfo = new JsonObject();
        serverInfo.addProperty("name", "rasta-lsp");
        serverInfo.addProperty("version", RastaVersion.get());

        JsonObject result = new JsonObject();
        result.add("capabilities", capabilities);
        result.add("serverInfo", serverInfo);
        return result;
    }

    private void didOpen(JsonObject params) throws IOException {
        JsonObject doc = params.getAsJsonObject("textDocument");
        if (doc == null) {
            return;
        }
        String uri = doc.get("uri").getAsString();
        int version = doc.has("version") ? doc.get("version").getAsInt() : 0;
        String text = doc.has("text") ? doc.get("text").getAsString() : "";
        docs.put(uri, new Doc(uri, version, text));
        publishDiagnostics(uri);
    }

    private void didChange(JsonObject params) throws IOException {
        JsonObject doc = params.getAsJsonObject("textDocument");
        if (doc == null) {
            return;
        }
        String uri = doc.get("uri").getAsString();
        Doc old = docs.get(uri);
        if (old == null) {
            return;
        }
        String text = old.text();
        JsonArray changes = params.getAsJsonArray("contentChanges");
        if (changes != null) {
            for (int i = changes.size() - 1; i >= 0; i--) {
                JsonObject change = changes.get(i).getAsJsonObject();
                if (change.has("text")) {
                    text = change.get("text").getAsString();
                }
            }
        }
        int version = doc.has("version") ? doc.get("version").getAsInt() : old.version();
        docs.put(uri, new Doc(uri, version, text));
        publishDiagnostics(uri);
    }

    private void didClose(JsonObject params) throws IOException {
        JsonObject doc = params.getAsJsonObject("textDocument");
        if (doc == null) {
            return;
        }
        String uri = doc.get("uri").getAsString();
        docs.remove(uri);
        publishDiagnostics(uri);
    }

    private void publishDiagnostics(String uri) throws IOException {
        Doc doc = docs.get(uri);
        JsonArray diagnostics = doc == null
                ? new JsonArray()
                : RastaDiagnostics.compute(doc.text(), uri);
        JsonObject params = new JsonObject();
        params.addProperty("uri", uri);
        params.add("diagnostics", diagnostics);
        JsonObject message = new JsonObject();
        message.addProperty("jsonrpc", "2.0");
        message.addProperty("method", "textDocument/publishDiagnostics");
        message.add("params", params);
        transport.write(message);
    }

    private JsonObject completion(JsonObject params) {
        Doc doc = docFor(params);
        if (doc == null) {
            JsonObject empty = new JsonObject();
            empty.addProperty("isIncomplete", false);
            empty.add("items", new JsonArray());
            return empty;
        }
        JsonObject position = params.getAsJsonObject("position");
        int line = position == null ? 0 : position.get("line").getAsInt();
        int character = position == null ? 0 : position.get("character").getAsInt();
        return RastaLspFeatures.completions(doc.text(), line, character);
    }

    private JsonElement hover(JsonObject params) {
        Doc doc = docFor(params);
        if (doc == null) {
            return JsonNull.INSTANCE;
        }
        JsonObject position = params.getAsJsonObject("position");
        int line = position == null ? 0 : position.get("line").getAsInt();
        int character = position == null ? 0 : position.get("character").getAsInt();
        JsonObject result = RastaLspFeatures.hover(doc.text(), line, character);
        return result == null ? JsonNull.INSTANCE : result;
    }

    private JsonElement definition(JsonObject params) {
        Doc doc = docFor(params);
        if (doc == null) {
            return JsonNull.INSTANCE;
        }
        JsonObject position = params.getAsJsonObject("position");
        int line = position == null ? 0 : position.get("line").getAsInt();
        int character = position == null ? 0 : position.get("character").getAsInt();
        JsonObject result = RastaDefinitions.find(doc.text(), doc.uri(), line, character);
        return result == null ? JsonNull.INSTANCE : result;
    }

    private JsonObject semanticTokens(JsonObject params) {
        Doc doc = docFor(params);
        JsonArray data = new JsonArray();
        if (doc != null) {
            int prevLine = 0;
            int prevStart = 0;
            for (RastaSemanticTokens.Span span : RastaSemanticTokens.scan(doc.text())) {
                int deltaLine = span.line() - prevLine;
                int deltaStart = deltaLine == 0 ? span.start() - prevStart : span.start();
                data.add(deltaLine);
                data.add(deltaStart);
                data.add(span.length());
                data.add(span.type());
                data.add(0);
                prevLine = span.line();
                prevStart = span.start();
            }
        }
        JsonObject result = new JsonObject();
        result.add("data", data);
        return result;
    }

    private Doc docFor(JsonObject params) {
        JsonObject doc = params.getAsJsonObject("textDocument");
        if (doc == null) {
            return null;
        }
        return docs.get(doc.get("uri").getAsString());
    }

    private void sendResult(JsonElement id, JsonElement result) throws IOException {
        JsonObject response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        response.add("id", id);
        response.add("result", result == null ? JsonNull.INSTANCE : result);
        transport.write(response);
    }

    private void sendError(JsonElement id, int code, String message) throws IOException {
        JsonObject error = new JsonObject();
        error.addProperty("code", code);
        error.addProperty("message", message);
        JsonObject response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        response.add("id", id);
        response.add("error", error);
        transport.write(response);
    }
}
