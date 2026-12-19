package rasta.lsp;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import rasta.lang.RastaModules;
import rasta.lang.parser.RastaSyntaxException;

/** Whole-graph syntax and type diagnostics. No execution. */
final class RastaDiagnostics {

    private RastaDiagnostics() {
    }

    static JsonArray compute(String text, String sourceName) {
        JsonArray diagnostics = new JsonArray();
        try {
            RastaModules.checkSource(sourceName, text);
        } catch (RastaSyntaxException e) {
            int line = Math.max(0, e.line() - 1);
            int col = Math.max(0, e.column() - 1);
            boolean current = sourceName == null || sourceName.equals(e.sourceName());
            diagnostics.add(diagnostic(current ? line : 0, current ? col : 0,
                    current ? e.reason() : e.getMessage()));
        } catch (IOException | RuntimeException e) {
            diagnostics.add(diagnostic(0, 0, String.valueOf(e.getMessage())));
        }
        return diagnostics;
    }

    private static JsonObject diagnostic(int line, int col, String message) {
        JsonObject range = new JsonObject();
        JsonObject start = new JsonObject();
        start.addProperty("line", line);
        start.addProperty("character", col);
        JsonObject end = new JsonObject();
        end.addProperty("line", line);
        end.addProperty("character", col + 1);
        range.add("start", start);
        range.add("end", end);

        JsonObject diagnostic = new JsonObject();
        diagnostic.add("range", range);
        diagnostic.addProperty("severity", 1);
        diagnostic.addProperty("source", "rasta");
        diagnostic.addProperty("message", message);
        return diagnostic;
    }
}
