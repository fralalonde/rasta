package rasta.jah;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DapServerTest {

    @TempDir
    Path dir;

    private Client client;
    private Thread serverThread;

    @BeforeEach
    void startServer() throws Exception {
        PipedOutputStream clientToServerOut = new PipedOutputStream();
        PipedInputStream serverIn = new PipedInputStream(clientToServerOut, 1 << 20);
        PipedOutputStream serverOut = new PipedOutputStream();
        PipedInputStream clientIn = new PipedInputStream(serverOut, 1 << 20);
        client = new Client(clientToServerOut, clientIn);
        serverThread = new Thread(() -> {
            try {
                DapServer.run(serverIn, serverOut,
                        new PrintStream(OutputStream.nullOutputStream()), dir, null);
            } catch (IOException ignored) {
                // test shutdown
            }
        }, "dap-test-server");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (client != null) {
            client.close();
        }
        if (serverThread != null) {
            serverThread.join(3000);
        }
    }

    private Path write(String name, String content) throws IOException {
        Path file = dir.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private void initialize() {
        JsonObject response = client.request("initialize", new JsonObject());
        assertTrue(response.has("result"), response.toString());
        JsonObject result = response.getAsJsonObject("result");
        assertTrue(result.get("supportsConfigurationDoneRequest").getAsBoolean());
    }

    private void setBreakpoints(Path source, int... lines) {
        JsonObject params = new JsonObject();
        JsonObject src = new JsonObject();
        src.addProperty("path", source.toAbsolutePath().toString());
        params.add("source", src);
        JsonArray bps = new JsonArray();
        for (int line : lines) {
            JsonObject bp = new JsonObject();
            bp.addProperty("line", line);
            bps.add(bp);
        }
        params.add("breakpoints", bps);
        JsonObject result = client.request("setBreakpoints", params).getAsJsonObject("result");
        assertEquals(lines.length, result.getAsJsonArray("breakpoints").size());
    }

    private void setExceptionBreakpoints(String... filters) {
        JsonObject params = new JsonObject();
        JsonArray array = new JsonArray();
        for (String filter : filters) {
            array.add(filter);
        }
        params.add("filters", array);
        client.request("setExceptionBreakpoints", params);
    }

    private void launch(Path program, boolean stopOnEntry, boolean stopOnPanic) {
        JsonObject params = new JsonObject();
        params.addProperty("program", program.toAbsolutePath().toString());
        params.addProperty("stopOnEntry", stopOnEntry);
        params.addProperty("stopOnPanic", stopOnPanic);
        JsonObject response = client.request("launch", params);
        assertTrue(response.has("result"), response.toString());
    }

    private void configurationDone() {
        client.request("configurationDone", new JsonObject());
    }

    private JsonObject waitStopped(String reason) {
        JsonObject stop = client.waitEvent("stopped");
        assertEquals(reason, stop.get("reason").getAsString(), stop.toString());
        return stop;
    }

    private JsonObject stackFrame(int index) {
        JsonObject params = new JsonObject();
        params.addProperty("threadId", 1);
        JsonObject result = client.request("stackTrace", params).getAsJsonObject("result");
        return result.getAsJsonArray("stackFrames").get(index).getAsJsonObject();
    }

    private JsonObject evaluate(int frameId, String expression) {
        JsonObject params = new JsonObject();
        params.addProperty("frameId", frameId);
        params.addProperty("expression", expression);
        JsonObject response = client.request("evaluate", params);
        assertTrue(response.has("result"), response.toString());
        return response.getAsJsonObject("result");
    }

    private List<JsonObject> variables(int frameId) {
        JsonObject scopesParams = new JsonObject();
        scopesParams.addProperty("frameId", frameId);
        JsonObject scopes = client.request("scopes", scopesParams).getAsJsonObject("result");
        int reference = scopes.getAsJsonArray("scopes").get(0).getAsJsonObject()
                .get("variablesReference").getAsInt();
        JsonObject variablesParams = new JsonObject();
        variablesParams.addProperty("variablesReference", reference);
        JsonObject result = client.request("variables", variablesParams).getAsJsonObject("result");
        List<JsonObject> out = new ArrayList<>();
        for (JsonElement element : result.getAsJsonArray("variables")) {
            out.add(element.getAsJsonObject());
        }
        return out;
    }

    private static JsonObject variable(List<JsonObject> variables, String name) {
        for (JsonObject variable : variables) {
            if (name.equals(variable.get("name").getAsString())) {
                return variable;
            }
        }
        return null;
    }

    private void continueRun() {
        client.request("continue", new JsonObject());
    }

    private void step(String request) {
        client.request(request, new JsonObject());
    }

    @Test
    void breakpointsModulesClosuresLocalsEvaluateAndStepping() throws Exception {
        Path lib = write("lib/math.rasta", """
                pub fn add(a: Int, b: Int) -> Int {
                    let sum = a + b;
                    sum
                }
                """);
        Path main = write("main.rasta", """
                use lib.math.add;
                fn makeAdder(offset: Int) -> Int -> Int {
                    fn(value) {
                        offset + value
                    }
                }
                fn main() {
                    let base = 10;
                    let bump = makeAdder(base);
                    let result = bump(5);
                    let total = add(result, 1);
                    print("total = " + total);
                }
                """);
        initialize();
        setBreakpoints(main, 4);
        setBreakpoints(lib, 2);
        launch(main, false, true);
        configurationDone();

        waitStopped("breakpoint");
        JsonObject closure = stackFrame(0);
        assertEquals("lambda", closure.get("name").getAsString());
        assertEquals(4, closure.get("line").getAsInt());
        assertTrue(closure.getAsJsonObject("source").get("path").getAsString()
                .endsWith("main.rasta"));
        List<JsonObject> closureLocals = variables(1);
        assertNotNull(variable(closureLocals, "offset"), closureLocals.toString());
        assertEquals("10", variable(closureLocals, "offset").get("value").getAsString());
        assertEquals("5", variable(closureLocals, "value").get("value").getAsString());
        assertEquals("15", evaluate(1, "offset + value").get("result").getAsString());

        step("stepOut");
        waitStopped("step");
        JsonObject afterClosure = stackFrame(0);
        assertEquals("main", afterClosure.get("name").getAsString());
        assertEquals("15", evaluate(1, "result").get("result").getAsString());

        continueRun();
        waitStopped("breakpoint");
        JsonObject module = stackFrame(0);
        assertEquals("add", module.get("name").getAsString());
        assertEquals(2, module.get("line").getAsInt());
        assertTrue(module.getAsJsonObject("source").get("path").getAsString()
                .endsWith("math.rasta"));
        List<JsonObject> addLocals = variables(1);
        assertEquals("15", variable(addLocals, "a").get("value").getAsString());
        assertEquals("1", variable(addLocals, "b").get("value").getAsString());
        assertEquals("16", evaluate(1, "a + b").get("result").getAsString());

        step("next");
        waitStopped("step");
        assertEquals(3, stackFrame(0).get("line").getAsInt());
        assertEquals("16", evaluate(1, "sum").get("result").getAsString());
        assertEquals("19", evaluate(1, "add(1, 2) + sum").get("result").getAsString());

        step("stepOut");
        waitStopped("step");
        JsonObject backMain = stackFrame(0);
        assertEquals("main", backMain.get("name").getAsString());
        assertEquals("16", evaluate(1, "total").get("result").getAsString());

        continueRun();
        client.waitEvent("terminated");
        assertTrue(client.outputText().contains("total = 16"), client.outputText());
    }

    @Test
    void stepInIntoFunctionAndStopOnEntry() throws Exception {
        Path program = write("main.rasta", """
                fn inner(x: Int) -> Int {
                    x + 1
                }
                fn main() {
                    let value = inner(4);
                    print(value);
                }
                """);
        initialize();
        setBreakpoints(program, 5);
        launch(program, false, true);
        configurationDone();
        waitStopped("breakpoint");
        assertEquals(5, stackFrame(0).get("line").getAsInt());

        step("stepIn");
        waitStopped("step");
        JsonObject inner = stackFrame(0);
        assertEquals("inner", inner.get("name").getAsString());
        assertEquals(2, inner.get("line").getAsInt());
        assertEquals("4", evaluate(1, "x").get("result").getAsString());

        step("stepOut");
        waitStopped("step");
        assertEquals("main", stackFrame(0).get("name").getAsString());
        assertEquals("5", evaluate(1, "value").get("result").getAsString());
        continueRun();
        client.waitEvent("terminated");
    }

    @Test
    void stopOnEntryStepsFirstStatement() throws Exception {
        Path program = write("main.rasta", """
                fn work() {
                    print("done");
                }
                work();
                """);
        initialize();
        launch(program, true, true);
        configurationDone();
        waitStopped("entry");
        JsonObject first = stackFrame(0);
        assertEquals("<top-level>", first.get("name").getAsString());
        assertEquals(1, first.get("line").getAsInt());
        continueRun();
        client.waitEvent("terminated");
    }

    @Test
    void stopsOnPanicAndErrWithFilters() throws Exception {
        Path panicProgram = write("panic.rasta", """
                fn blowUp() {
                    panic("boom");
                }
                blowUp();
                """);
        initialize();
        setExceptionBreakpoints("panic");
        launch(panicProgram, false, true);
        configurationDone();
        JsonObject stop = waitStopped("exception");
        assertTrue(stop.get("description").getAsString().contains("boom"), stop.toString());
        assertEquals("blowUp", stackFrame(0).get("name").getAsString());
        continueRun();
        client.waitEvent("terminated");
        assertTrue(client.outputText().contains("panic: boom"), client.outputText());
    }

    @Test
    void stopsOnErrWithFilter() throws Exception {
        Path errProgram = write("err.rasta", """
                let missing = Err("oops");
                print("after");
                """);
        initialize();
        setExceptionBreakpoints("error");
        launch(errProgram, false, true);
        configurationDone();
        JsonObject errStop = waitStopped("exception");
        assertTrue(errStop.get("description").getAsString().contains("Err(oops)"),
                errStop.toString());
        continueRun();
        client.waitEvent("terminated");
        assertTrue(client.outputText().contains("after"), client.outputText());
    }

    private static final class Client implements AutoCloseable {
        private final PipedOutputStream toServer;
        private final InputStream fromServer;
        private final Gson gson = new Gson();
        private final Deque<JsonObject> pendingEvents = new ArrayDeque<>();
        private final StringBuilder output = new StringBuilder();
        private int nextId = 1;

        Client(PipedOutputStream toServer, InputStream fromServer) {
            this.toServer = toServer;
            this.fromServer = fromServer;
        }

        JsonObject request(String method, JsonObject params) {
            int id = nextId++;
            JsonObject message = new JsonObject();
            message.addProperty("jsonrpc", "2.0");
            message.addProperty("id", id);
            message.addProperty("method", method);
            message.add("params", params == null ? new JsonObject() : params);
            try {
                write(message);
                while (true) {
                    JsonObject incoming = read();
                    if (incoming.has("id") && incoming.get("id").getAsInt() == id) {
                        return incoming;
                    }
                    if (incoming.has("method")) {
                        handleEvent(incoming);
                    }
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }

        JsonObject waitEvent(String method) {
            for (var it = pendingEvents.iterator(); it.hasNext();) {
                JsonObject event = it.next();
                if (method.equals(event.get("method").getAsString())) {
                    it.remove();
                    return event.getAsJsonObject("params");
                }
            }
            try {
                while (true) {
                    JsonObject incoming = read();
                    if (incoming.has("method") && method.equals(incoming.get("method").getAsString())) {
                        return incoming.getAsJsonObject("params");
                    }
                    if (incoming.has("method")) {
                        handleEvent(incoming);
                    }
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }

        private void handleEvent(JsonObject event) {
            pendingEvents.add(event);
            if ("output".equals(event.get("method").getAsString())) {
                output.append(event.getAsJsonObject("params").get("output").getAsString());
            }
        }

        String outputText() {
            drainPendingOutput();
            return output.toString();
        }

        private void drainPendingOutput() {
            for (JsonObject event : pendingEvents) {
                if ("output".equals(event.get("method").getAsString())) {
                    // Already appended in handleEvent.
                }
            }
        }

        private void write(JsonObject message) throws IOException {
            byte[] body = gson.toJson(message).getBytes(StandardCharsets.UTF_8);
            toServer.write(("Content-Length: " + body.length + "\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            toServer.write(body);
            toServer.flush();
        }

        private JsonObject read() throws IOException {
            int length = -1;
            StringBuilder header = new StringBuilder();
            while (true) {
                int b = fromServer.read();
                if (b < 0) {
                    throw new IOException("server closed");
                }
                if (b == '\r') {
                    continue;
                }
                if (b == '\n') {
                    String line = header.toString();
                    header.setLength(0);
                    if (line.isEmpty()) {
                        break;
                    }
                    int colon = line.indexOf(':');
                    if (colon > 0 && line.substring(0, colon).trim()
                            .equalsIgnoreCase("content-length")) {
                        length = Integer.parseInt(line.substring(colon + 1).trim());
                    }
                } else {
                    header.append((char) b);
                }
            }
            byte[] body = fromServer.readNBytes(length);
            return JsonParser.parseString(new String(body, StandardCharsets.UTF_8))
                    .getAsJsonObject();
        }

        @Override
        public void close() {
            try {
                JsonObject message = new JsonObject();
                message.addProperty("jsonrpc", "2.0");
                message.addProperty("id", nextId++);
                message.addProperty("method", "disconnect");
                message.add("params", new JsonObject());
                write(message);
            } catch (IOException ignored) {
                // server already gone
            }
            try {
                toServer.close();
            } catch (IOException ignored) {
                // already closed
            }
        }
    }
}
