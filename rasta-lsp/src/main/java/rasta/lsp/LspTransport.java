package rasta.lsp;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/** LSP JSON-RPC framing: Content-Length headers, UTF-8 JSON body. Tiny on purpose. */
final class LspTransport {

    private final InputStream in;
    private final OutputStream out;
    private final Gson gson = new GsonBuilder().serializeNulls().create();

    LspTransport(InputStream in, OutputStream out) {
        this.in = in;
        this.out = out;
    }

    String readMessage() throws IOException {
        int contentLength = -1;
        boolean sawHeader = false;
        while (true) {
            String line = readLine();
            if (line == null) {
                if (!sawHeader) {
                    return null;
                }
                throw new IOException("EOF in LSP headers");
            }
            if (line.isEmpty()) {
                if (!sawHeader) {
                    continue;
                }
                break;
            }
            sawHeader = true;
            String lower = line.toLowerCase(java.util.Locale.ROOT);
            if (lower.startsWith("content-length:")) {
                contentLength = Integer.parseInt(line.substring("content-length:".length()).trim());
            }
        }
        if (contentLength < 0) {
            throw new IOException("missing Content-Length header");
        }
        byte[] body = in.readNBytes(contentLength);
        if (body.length != contentLength) {
            throw new IOException("EOF in LSP body");
        }
        return new String(body, StandardCharsets.UTF_8);
    }

    synchronized void write(JsonObject message) throws IOException {
        String json = gson.toJson(message);
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        String header = "Content-Length: " + body.length + "\r\n\r\n";
        out.write(header.getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    private String readLine() throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int b;
        boolean any = false;
        while ((b = in.read()) != -1) {
            any = true;
            if (b == '\n') {
                break;
            }
            if (b != '\r') {
                buffer.write(b);
            }
        }
        if (!any) {
            return null;
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }
}
