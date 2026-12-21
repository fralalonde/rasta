package rasta.lang;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Eager, sorted path iterator produced by Path.list()/Path.walk(). */
public final class RastaPathIter implements RastaHostObject {

    private final List<RastaPath> paths = new ArrayList<>();
    private int index = 0;

    public RastaPathIter(List<Path> paths) {
        for (Path path : paths) {
            this.paths.add(new RastaPath(path));
        }
    }

    @Override
    public Object member(String name) {
        return switch (name) {
            case "next" -> RastaHost.method("next", 0, args -> {
                if (index >= paths.size()) {
                    return RastaValues.UNIT;
                }
                return paths.get(index++);
            });
            case "length" -> (long) (paths.size() - index);
            default -> null;
        };
    }

    @Override
    public String toString() {
        return "PathIter(" + (paths.size() - index) + " left)";
    }
}
