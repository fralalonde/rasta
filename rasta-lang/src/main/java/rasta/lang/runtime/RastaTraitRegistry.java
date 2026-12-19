package rasta.lang.runtime;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import rasta.lang.RastaFunction;

/** Runtime trait method table keyed by concrete type name and method name. */
public final class RastaTraitRegistry {

    private final Map<String, Map<String, RastaFunction>> methods = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> traitsByType = new ConcurrentHashMap<>();

    public void register(String typeName, String methodName, RastaFunction function) {
        methods.computeIfAbsent(typeName, ignored -> new ConcurrentHashMap<>())
                .put(methodName, function);
    }

    public RastaFunction method(String typeName, String methodName) {
        Map<String, RastaFunction> byMethod = methods.get(typeName);
        return byMethod == null ? null : byMethod.get(methodName);
    }

    public void registerTrait(String typeName, String traitName) {
        traitsByType.computeIfAbsent(typeName, ignored -> ConcurrentHashMap.newKeySet())
                .add(traitName);
    }

    public boolean implementsTrait(String typeName, String traitName) {
        Set<String> implemented = traitsByType.get(typeName);
        return implemented != null && implemented.contains(traitName);
    }
}
