package rasta.lang.types;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import rasta.lang.RastaValues;

/**
 * Pattern-matrix coverage for exhaustiveness and unreachable-arm checks over
 * the closed types Rasta can enumerate (Bool, (), enums, declared unions,
 * structs, tuples, and Err). Open types report no exhaustiveness requirement;
 * runtime fallback keeps its existing behavior.
 */
final class PatternCoverage {

    static final class Pat {
        enum Kind { WILD, LIT, CTOR }

        final Kind kind;
        final Object literal;
        final String tag;
        final List<Pat> args;

        private Pat(Kind kind, Object literal, String tag, List<Pat> args) {
            this.kind = kind;
            this.literal = literal;
            this.tag = tag;
            this.args = List.copyOf(args);
        }

        static final Pat WILD = new Pat(Kind.WILD, null, null, List.of());

        static Pat lit(Object value) {
            return new Pat(Kind.LIT, value, null, List.of());
        }

        static Pat ctor(String tag, List<Pat> args) {
            return new Pat(Kind.CTOR, null, tag, args);
        }
    }

    static final class Ctor {
        final String tag;
        final Object literal;
        final List<Type> argTypes;
        final List<String> argLabels;
        final String display;

        Ctor(String tag, Object literal, List<Type> argTypes, List<String> argLabels,
                String display) {
            this.tag = tag;
            this.literal = literal;
            this.argTypes = List.copyOf(argTypes);
            this.argLabels = argLabels == null ? null : List.copyOf(argLabels);
            this.display = display;
        }

        boolean isLiteral() {
            return literal != null;
        }
    }

    private final Function<Type, List<Ctor>> constructors;
    private final Function<Type, String> formatType;

    PatternCoverage(Function<Type, List<Ctor>> constructors, Function<Type, String> formatType) {
        this.constructors = constructors;
        this.formatType = formatType;
    }

    /** Null when exhaustive, otherwise one missing witness pattern. */
    List<String> missingWitness(Type subject, List<Pat> patterns) {
        List<List<Pat>> rows = new ArrayList<>();
        for (Pat pattern : patterns) {
            rows.add(List.of(pattern));
        }
        return missingWitness(List.of(subject), rows);
    }

    boolean useful(Type subject, List<Pat> prior, Pat candidate) {
        List<List<Pat>> priorRows = new ArrayList<>();
        for (Pat pattern : prior) {
            priorRows.add(List.of(pattern));
        }
        return useful(List.of(subject), priorRows, List.of(candidate));
    }

    private List<String> missingWitness(List<Type> columns, List<List<Pat>> rows) {
        if (columns.isEmpty()) {
            return rows.isEmpty() ? new ArrayList<>() : null;
        }
        if (rows.isEmpty()) {
            return defaultWitness(columns);
        }
        for (List<Pat> row : rows) {
            if (allWild(row)) {
                return null;
            }
        }
        Type first = columns.get(0);
        List<Type> restColumns = columns.subList(1, columns.size());

        if (first instanceof Type.UnionType union) {
            for (Type member : union.members) {
                List<Type> memberColumns = new ArrayList<>();
                memberColumns.add(member);
                memberColumns.addAll(restColumns);
                List<String> sub = missingWitness(memberColumns, rows);
                if (sub != null) {
                    if (!sub.isEmpty() && "_".equals(sub.get(0))) {
                        List<String> copy = new ArrayList<>(sub);
                        copy.set(0, formatType.apply(member));
                        return copy;
                    }
                    return sub;
                }
            }
            return null;
        }

        List<Ctor> ctors = constructors.apply(first);
        if (ctors != null) {
            for (Ctor ctor : ctors) {
                List<List<Pat>> specialized = specialize(rows, ctor);
                List<Type> newColumns = new ArrayList<>(ctor.argTypes);
                newColumns.addAll(restColumns);
                List<String> sub = missingWitness(newColumns, specialized);
                if (sub != null) {
                    int arity = ctor.argTypes.size();
                    List<String> args = sub.subList(0, arity);
                    List<String> rest = sub.subList(arity, sub.size());
                    List<String> result = new ArrayList<>();
                    result.add(formatCtor(ctor, args));
                    result.addAll(rest);
                    return result;
                }
            }
            return null;
        }

        // Open type: only rows with a wildcard in this column can cover the
        // whole domain. Specific literal patterns leave uncovered values.
        List<List<Pat>> wildcardRows = new ArrayList<>();
        for (List<Pat> row : rows) {
            if (row.get(0).kind == Pat.Kind.WILD) {
                wildcardRows.add(new ArrayList<>(row.subList(1, row.size())));
            }
        }
        List<String> sub = missingWitness(restColumns, wildcardRows);
        if (sub == null) {
            return null;
        }
        List<String> result = new ArrayList<>();
        result.add("_");
        result.addAll(sub);
        return result;
    }

    private List<List<Pat>> specialize(List<List<Pat>> rows, Ctor ctor) {
        List<List<Pat>> specialized = new ArrayList<>();
        for (List<Pat> row : rows) {
            Pat first = row.get(0);
            if (!matches(first, ctor)) {
                continue;
            }
            List<Pat> next = new ArrayList<>(expand(first, ctor));
            next.addAll(row.subList(1, row.size()));
            specialized.add(next);
        }
        return specialized;
    }

    private boolean useful(List<Type> columns, List<List<Pat>> prior, List<Pat> candidate) {
        if (columns.isEmpty()) {
            return prior.isEmpty();
        }
        if (prior.isEmpty()) {
            return true;
        }
        for (List<Pat> row : prior) {
            if (allWild(row)) {
                return false;
            }
        }
        Type first = columns.get(0);
        List<Type> restColumns = columns.subList(1, columns.size());
        Pat firstPattern = candidate.get(0);
        List<Pat> restCandidate = candidate.subList(1, candidate.size());

        if (first instanceof Type.UnionType union) {
            for (Type member : union.members) {
                List<Type> memberColumns = new ArrayList<>();
                memberColumns.add(member);
                memberColumns.addAll(restColumns);
                if (useful(memberColumns, prior, candidate)) {
                    return true;
                }
            }
            return false;
        }

        List<Ctor> ctors = constructors.apply(first);
        if (ctors != null) {
            for (Ctor ctor : ctors) {
                if (!matches(firstPattern, ctor)) {
                    continue;
                }
                List<List<Pat>> specializedPrior = specialize(prior, ctor);
                List<Pat> specializedCandidate = new ArrayList<>(expand(firstPattern, ctor));
                specializedCandidate.addAll(restCandidate);
                List<Type> newColumns = new ArrayList<>(ctor.argTypes);
                newColumns.addAll(restColumns);
                if (useful(newColumns, specializedPrior, specializedCandidate)) {
                    return true;
                }
            }
            return false;
        }

        // Open type: a wildcard can pick any value not matched by specific
        // prior rows; only prior wildcard rows constrain the remaining
        // columns. A specific pattern is constrained only by prior wildcards.
        List<List<Pat>> wildcardPrior = new ArrayList<>();
        for (List<Pat> row : prior) {
            if (row.get(0).kind == Pat.Kind.WILD) {
                wildcardPrior.add(new ArrayList<>(row.subList(1, row.size())));
            }
        }
        if (firstPattern.kind != Pat.Kind.WILD && wildcardPrior.isEmpty()) {
            return true;
        }
        return useful(restColumns, wildcardPrior, restCandidate);
    }

    private boolean matches(Pat pattern, Ctor ctor) {
        if (pattern.kind == Pat.Kind.WILD) {
            return true;
        }
        if (ctor.isLiteral()) {
            return pattern.kind == Pat.Kind.LIT && Objects.equals(pattern.literal, ctor.literal);
        }
        return pattern.kind == Pat.Kind.CTOR && pattern.tag.equals(ctor.tag);
    }

    private boolean allWild(List<Pat> row) {
        for (Pat pattern : row) {
            if (pattern.kind != Pat.Kind.WILD) {
                return false;
            }
        }
        return true;
    }

    private List<Pat> expand(Pat pattern, Ctor ctor) {
        if (pattern.kind == Pat.Kind.WILD) {
            return Collections.nCopies(ctor.argTypes.size(), Pat.WILD);
        }
        if (ctor.isLiteral()) {
            return List.of();
        }
        return pattern.args;
    }

    private List<String> defaultWitness(List<Type> columns) {
        List<String> result = new ArrayList<>();
        for (Type column : columns) {
            result.add(defaultToken(column));
        }
        return result;
    }

    private String defaultToken(Type type) {
        return defaultToken(type, 0);
    }

    private String defaultToken(Type type, int depth) {
        if (depth > 16) {
            return "_";
        }
        if (type instanceof Type.UnionType union) {
            for (Type member : union.members) {
                return defaultToken(member, depth + 1);
            }
            return "_";
        }
        List<Ctor> ctors = constructors.apply(type);
        if (ctors != null && !ctors.isEmpty()) {
            Ctor ctor = ctors.get(0);
            List<String> args = new ArrayList<>();
            for (Type argType : ctor.argTypes) {
                args.add(defaultToken(argType, depth + 1));
            }
            return formatCtor(ctor, args);
        }
        return "_";
    }

    private String formatCtor(Ctor ctor, List<String> args) {
        if (ctor.isLiteral()) {
            return formatLiteral(ctor.literal);
        }
        String joined = String.join(", ", args);
        if (ctor.tag != null && ctor.tag.startsWith("tuple:")) {
            if (args.size() == 1) {
                return "(" + joined + ",)";
            }
            return "(" + joined + ")";
        }
        if (ctor.tag != null && ctor.tag.startsWith("struct:") && ctor.argLabels != null) {
            StringBuilder sb = new StringBuilder(ctor.display).append(" { ");
            for (int i = 0; i < ctor.argLabels.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(ctor.argLabels.get(i)).append(": ")
                        .append(i < args.size() ? args.get(i) : "_");
            }
            return sb.append(" }").toString();
        }
        if (ctor.tag != null && ctor.tag.equals("err")) {
            return "Err(" + (args.isEmpty() ? "_" : args.get(0)) + ")";
        }
        if (ctor.tag != null && ctor.tag.startsWith("union:")) {
            return args.isEmpty() ? ctor.display : ctor.display + "(" + joined + ")";
        }
        return ctor.display;
    }

    private String formatLiteral(Object literal) {
        if (literal == RastaValues.UNIT) {
            return "()";
        }
        if (literal instanceof String text) {
            return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"")
                    .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t") + "\"";
        }
        return String.valueOf(literal);
    }
}
