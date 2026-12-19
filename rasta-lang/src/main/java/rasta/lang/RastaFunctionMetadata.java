package rasta.lang;

import java.util.List;

/** Frame descriptor metadata for runtime stack inspection. */
public record RastaFunctionMetadata(String name, List<String> params, String source) {

    public RastaFunctionMetadata {
        params = List.copyOf(params);
    }
}
