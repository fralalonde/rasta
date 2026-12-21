package rasta.lang.types;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import rasta.lang.Builtins;
import rasta.lang.RastaBytes;
import rasta.lang.RastaValues;
import rasta.lang.modules.ModuleGraph;
import rasta.lang.modules.ModuleGraph.Declaration;
import rasta.lang.modules.ModuleGraph.ItemKind;
import rasta.lang.modules.ModuleGraph.ModuleUnit;
import rasta.lang.nodes.*;
import rasta.lang.patterns.RastaPattern;
import rasta.lang.types.Type.Scheme;

/**
 * Hindley-Milner type checker with union joins, let-generalization, pattern
 * typing, annotation checking, and helpful source diagnostics. Runs before
 * evaluation; FFI and dynamic reflection values are typed as Dynamic.
 */
public final class TypeChecker {

    private static final String TRAIT_PREFIX = "trait:";

    private String sourceName;
    private int nextVarId = 1;
    private int loopDepth = 0;
    private String currentPrefix = "";
    private Map<String, String> typeAliases = Map.of();
    private Map<String, String> traitAliases = Map.of();
    private final Map<String, ModuleExports> moduleExports = new LinkedHashMap<>();

    private final Map<String, Type.Named> namedTypes = new LinkedHashMap<>();
    private final Map<String, EnumInfo> enums = new HashMap<>();
    private final Map<String, StructInfo> structs = new HashMap<>();
    private final Map<String, UnionInfo> unions = new HashMap<>();
    private final List<UnionInfo> unionList = new ArrayList<>();
    private final List<StructInfo> structList = new ArrayList<>();
    private final Map<String, TraitInfo> traits = new LinkedHashMap<>();
    private final Map<String, Map<String, GiveInfo>> givesByType = new LinkedHashMap<>();
    private final IdentityHashMap<GiveDeclNode, GiveInfo> giveInfos = new IdentityHashMap<>();
    private final Map<String, Class<?>> javaClasses = new HashMap<>();
    private final IdentityHashMap<FunctionDeclNode, FunctionInfo> functionInfos =
            new IdentityHashMap<>();

    private TypeChecker(String sourceName) {
        this.sourceName = sourceName;
    }

    public static void check(BlockNode program, String sourceName) {
        new TypeChecker(sourceName).checkProgram(program);
    }

    public static void checkModules(ModuleGraph graph) {
        new TypeChecker(graph.root.sourceName).checkModuleGraph(graph);
    }

    private String internalTypeName(String raw) {
        String mapped = typeAliases.get(raw);
        return mapped != null ? mapped : currentPrefix + raw;
    }

    private String internalTraitName(String raw) {
        String mapped = traitAliases.get(raw);
        return mapped != null ? mapped : currentPrefix + raw;
    }

    private static ExprNode unwrap(ExprNode statement) {
        return statement instanceof PublicNode pub ? pub.declaration() : statement;
    }

    // ------------------------------------------------------------------
    // Data structures
    // ------------------------------------------------------------------

    private static final class Binding {
        final String name;
        Scheme scheme;
        final boolean mutable;
        final boolean flowOverride;
        final Type widenedType;

        Binding(String name, Scheme scheme, boolean mutable) {
            this(name, scheme, mutable, false, null);
        }

        Binding(String name, Scheme scheme, boolean mutable, boolean flowOverride,
                Type widenedType) {
            this.name = name;
            this.scheme = scheme;
            this.mutable = mutable;
            this.flowOverride = flowOverride;
            this.widenedType = widenedType;
        }
    }

    private static final class Env {
        final Env parent;
        final Map<String, Binding> bindings = new LinkedHashMap<>();

        Env(Env parent) {
            this.parent = parent;
        }

        Binding lookup(String name) {
            Env current = this;
            while (current != null) {
                Binding found = current.bindings.get(name);
                if (found != null) {
                    return found;
                }
                current = current.parent;
            }
            return null;
        }

        void define(String name, Binding binding) {
            bindings.put(name, binding);
        }

        Env child() {
            return new Env(this);
        }
    }

    private static final class FunctionContext {
        final String name;
        final Type returnType;
        final boolean annotated;
        final List<Type> returnTypes = new ArrayList<>();

        FunctionContext(String name, Type returnType, boolean annotated) {
            this.name = name;
            this.returnType = returnType;
            this.annotated = annotated;
        }
    }

    private static final class EnumInfo {
        Type.Named type;
        EnumDeclNode node;
        List<String> variants;
    }

    private static final class StructInfo {
        Type.Named type;
        StructDeclNode node;
        List<Type.Param> typeParams = new ArrayList<>();
        List<String> fieldNames = new ArrayList<>();
        List<Type> fieldTypes = new ArrayList<>();
        Map<String, Type> fieldMap = new LinkedHashMap<>();
    }

    private static final class UnionInfo {
        Type.Named type;
        Type.Named tagType;
        UnionDeclNode node;
        List<Type.Param> typeParams = new ArrayList<>();
        List<String> variants = new ArrayList<>();
        Map<String, List<Type>> payloadTypes = new LinkedHashMap<>();
    }

    private static final class FunctionInfo {
        FunctionDeclNode node;
        String name;
        String[] paramNames;
        List<Type> paramTypes;
        Type returnType;
        boolean annotatedReturn;
        Type.FnType fnType;
        List<Type.Var> declaredTypeVars = new ArrayList<>();
        Binding binding;
        boolean checked;
    }

    private static final class TraitMethodInfo {
        MethodDeclNode node;
        String name;
        List<Type> tailParamTypes;
        Type returnType;
        boolean hasDefault;
    }

    private static final class TraitInfo {
        String name;
        boolean isInterface;
        TraitDeclNode node;
        Map<String, TraitMethodInfo> methods = new LinkedHashMap<>();
    }

    private static final class GiveInfo {
        GiveDeclNode node;
        TraitInfo trait;
        String targetName;
        Type targetType;
        Map<String, MethodDeclNode> methods = new LinkedHashMap<>();
    }

    private static final class ExportedSymbol {
        final String internalName;
        final ItemKind kind;
        final Scheme scheme;

        ExportedSymbol(String internalName, ItemKind kind, Scheme scheme) {
            this.internalName = internalName;
            this.kind = kind;
            this.scheme = scheme;
        }
    }

    private static final class ModuleExports {
        final Map<String, ExportedSymbol> items = new LinkedHashMap<>();
    }

    private record Cond(Env thenEnv, Env elseEnv) {
    }

    // ------------------------------------------------------------------
    // Entry and declaration collection
    // ------------------------------------------------------------------

    private void checkProgram(BlockNode program) {
        Env root = new Env(null);
        for (String name : Builtins.names()) {
            root.define(name, new Binding(name, Scheme.mono(new Type.BuiltinType(name)), false));
        }
        checkStatements(program.statements(), root, null);
    }

    private void checkModuleGraph(ModuleGraph graph) {
        for (ModuleUnit unit : graph.modules) {
            checkModule(unit);
        }
    }

    private void checkModule(ModuleUnit unit) {
        sourceName = unit.sourceName;
        currentPrefix = unit.prefix;
        typeAliases = unit.typeAliases();
        traitAliases = unit.traitAliases();
        Env root = new Env(null);
        for (String name : Builtins.names()) {
            root.define(name, new Binding(name, Scheme.mono(new Type.BuiltinType(name)), false));
        }
        for (ModuleGraph.ImportLink link : unit.imports) {
            ModuleExports targetExports = moduleExports.get(link.target.name);
            if (targetExports == null) {
                throw new IllegalStateException("module not checked: " + link.target.name);
            }
            for (String item : link.items) {
                Declaration targetDecl = link.target.publicDeclarations.get(item);
                ExportedSymbol symbol = targetExports.items.get(item);
                if (targetDecl == null || symbol == null) {
                    throw new IllegalStateException("missing export: " + link.target.name
                            + "." + item);
                }
                switch (targetDecl.kind) {
                    case FUNCTION, VALUE -> root.define(item,
                            new Binding(item, symbol.scheme, false));
                    case STRUCT, UNION, ENUM -> {
                        Type.Named named = namedTypes.get(symbol.internalName);
                        if (named == null) {
                            throw new IllegalStateException("missing type export: "
                                    + link.target.name + "." + item);
                        }
                        Type.Kind metaKind = switch (targetDecl.kind) {
                            case STRUCT -> Type.Kind.STRUCT;
                            case UNION -> Type.Kind.UNION;
                            default -> Type.Kind.ENUM;
                        };
                        root.define(item, new Binding(item,
                                Scheme.mono(new Type.Meta(named, metaKind)), false));
                    }
                    case INTERFACE, TRAIT -> {
                        // Traits and interfaces participate through type/trait alias maps.
                    }
                }
            }
        }
        checkStatements(unit.program.statements(), root, null);
        ModuleExports exports = new ModuleExports();
        for (Declaration decl : unit.publicDeclarations.values()) {
            String internal = unit.prefix + decl.name;
            Scheme scheme = null;
            if (decl.kind == ItemKind.FUNCTION || decl.kind == ItemKind.VALUE) {
                Binding binding = root.lookup(decl.name);
                if (binding == null) {
                    throw new IllegalStateException("missing public binding: "
                            + unit.name + "." + decl.name);
                }
                scheme = binding.scheme;
            }
            exports.items.put(decl.name, new ExportedSymbol(internal, decl.kind, scheme));
        }
        moduleExports.put(unit.name, exports);
    }

    private Type checkBlock(BlockNode block, Env parent, FunctionContext ctx) {
        Env scope = new Env(parent);
        return checkStatements(block.statements(), scope, ctx);
    }

    private Type checkStatements(ExprNode[] statements, Env scope, FunctionContext ctx) {
        collectTypeDecls(statements, scope);
        resolveTypeDeclBodies(statements);
        collectTraits(statements);
        collectGives(statements);
        precollectFunctions(statements, scope);
        Type last = Type.UNIT;
        for (ExprNode statement : statements) {
            last = checkStatement(statement, scope, ctx);
        }
        return last;
    }

    private void collectTypeDecls(ExprNode[] statements, Env scope) {
        for (ExprNode rawStatement : statements) {
            ExprNode statement = unwrap(rawStatement);
            if (statement instanceof EnumDeclNode decl) {
                String key = internalTypeName(decl.name());
                if (namedTypes.containsKey(key)) {
                    throw error(decl, "duplicate type declaration: " + decl.name());
                }
                Type.Named type = new Type.Named(key, Type.Kind.ENUM);
                namedTypes.put(key, type);
                EnumInfo info = new EnumInfo();
                info.type = type;
                info.node = decl;
                info.variants = List.of(decl.variants());
                enums.put(key, info);
                scope.define(decl.name(),
                        new Binding(decl.name(), Scheme.mono(new Type.Meta(type, Type.Kind.ENUM)), false));
                for (String variant : decl.variants()) {
                    scope.define(variant,
                            new Binding(variant, Scheme.mono(type), false));
                }
            } else if (statement instanceof StructDeclNode decl) {
                String key = internalTypeName(decl.name());
                if (namedTypes.containsKey(key)) {
                    throw error(decl, "duplicate type declaration: " + decl.name());
                }
                List<Type.Param> params = declaredTypeParams(decl, decl.name(), decl.typeParams());
                Type.Named type = templateNamed(key, Type.Kind.STRUCT, params);
                namedTypes.put(key, type);
                StructInfo info = new StructInfo();
                info.type = type;
                info.node = decl;
                info.typeParams = params;
                structs.put(key, info);
                structList.add(info);
                scope.define(decl.name(),
                        new Binding(decl.name(), Scheme.mono(new Type.Meta(type, Type.Kind.STRUCT)), false));
            } else if (statement instanceof UnionDeclNode decl) {
                String key = internalTypeName(decl.name());
                if (namedTypes.containsKey(key)) {
                    throw error(decl, "duplicate type declaration: " + decl.name());
                }
                List<Type.Param> params = declaredTypeParams(decl, decl.name(), decl.typeParams());
                Type.Named type = templateNamed(key, Type.Kind.UNION, params);
                namedTypes.put(key, type);
                UnionInfo info = new UnionInfo();
                info.type = type;
                info.node = decl;
                info.typeParams = params;
                for (rasta.lang.RastaUnionVariant variant : decl.variants()) {
                    info.variants.add(variant.name());
                    info.payloadTypes.put(variant.name(), new ArrayList<>());
                }
                Type.Named tag = new Type.Named(key + ".Tag", Type.Kind.ENUM);
                namedTypes.put(tag.name, tag);
                EnumInfo tagInfo = new EnumInfo();
                tagInfo.type = tag;
                tagInfo.variants = List.copyOf(info.variants);
                enums.put(tag.name, tagInfo);
                info.tagType = tag;
                unions.put(key, info);
                unionList.add(info);
                scope.define(decl.name(),
                        new Binding(decl.name(), Scheme.mono(new Type.Meta(type, Type.Kind.UNION)), false));
            } else if (statement instanceof TraitDeclNode decl && decl.interfaceDecl()) {
                String key = internalTypeName(decl.name());
                if (namedTypes.containsKey(key)) {
                    throw error(decl, "duplicate type declaration: " + decl.name());
                }
                namedTypes.put(key, new Type.Named(key, Type.Kind.INTERFACE));
            }
        }
    }

    private void resolveTypeDeclBodies(ExprNode[] statements) {
        for (ExprNode rawStatement : statements) {
            ExprNode statement = unwrap(rawStatement);
            if (statement instanceof StructDeclNode decl) {
                StructInfo info = structs.get(internalTypeName(decl.name()));
                Map<String, Type> paramScope = paramScope(info.typeParams);
                TypeSyntax[] syntaxes = decl.fieldTypeSyntaxes();
                for (int i = 0; i < decl.fieldNames().length; i++) {
                    Type fieldType = resolveType(syntaxes[i], false, paramScope);
                    info.fieldNames.add(decl.fieldNames()[i]);
                    info.fieldTypes.add(fieldType);
                    info.fieldMap.put(decl.fieldNames()[i], fieldType);
                }
            } else if (statement instanceof UnionDeclNode decl) {
                UnionInfo info = unions.get(internalTypeName(decl.name()));
                Map<String, Type> paramScope = paramScope(info.typeParams);
                List<List<TypeSyntax>> allPayloads = decl.variantPayloadTypes();
                if (allPayloads == null) {
                    continue;
                }
                for (int i = 0; i < decl.variants().size(); i++) {
                    String name = decl.variants().get(i).name();
                    List<Type> resolved = new ArrayList<>();
                    for (TypeSyntax syntax : allPayloads.get(i)) {
                        resolved.add(resolveType(syntax, false, paramScope));
                    }
                    info.payloadTypes.put(name, resolved);
                }
            }
        }
    }

    private void collectTraits(ExprNode[] statements) {
        for (ExprNode rawStatement : statements) {
            ExprNode statement = unwrap(rawStatement);
            if (!(statement instanceof TraitDeclNode decl)) {
                continue;
            }
            String traitKey = internalTraitName(decl.name());
            if (traits.containsKey(traitKey)) {
                throw error(decl, (decl.interfaceDecl() ? "duplicate interface declaration: "
                        : "duplicate trait declaration: ") + decl.name());
            }
            if (!decl.interfaceDecl() && namedTypes.containsKey(traitKey)) {
                throw error(decl, "trait name conflicts with type: " + decl.name());
            }
            String kind = decl.interfaceDecl() ? "interface" : "trait";
            if (decl.methods().isEmpty()) {
                throw error(decl, kind + " " + decl.name() + " wants at least one method");
            }
            TraitInfo info = new TraitInfo();
            info.name = traitKey;
            info.isInterface = decl.interfaceDecl();
            info.node = decl;
            for (MethodDeclNode method : decl.methods()) {
                if (decl.interfaceDecl() && method.body() != null) {
                    throw error(method, "interface method " + decl.name() + "." + method.name()
                            + " is bodyless; implement it in give " + decl.name() + " for Type");
                }
                if (info.methods.containsKey(method.name())) {
                    throw error(method, "duplicate " + kind + " method: " + method.name());
                }
                String[] params = method.params();
                TypeSyntax[] annotations = method.paramTypes();
                if (params.length == 0 || !"self".equals(params[0])) {
                    throw error(method, kind + " method " + decl.name() + "." + method.name()
                            + " needs self as first parameter");
                }
                if (annotations != null && annotations.length > 0
                        && annotations[0] != null) {
                    throw error(method, kind + " method " + decl.name() + "." + method.name()
                            + " self parameter is untyped");
                }
                List<Type> tailParamTypes = new ArrayList<>();
                for (int i = 1; i < params.length; i++) {
                    TypeSyntax annotation = annotations == null || i >= annotations.length
                            ? null : annotations[i];
                    if (annotation == null) {
                        throw error(method, kind + " method " + decl.name() + "." + method.name()
                                + " parameter " + params[i] + " needs a type");
                    }
                    tailParamTypes.add(resolveType(annotation, false));
                }
                if (method.returnType() == null) {
                    throw error(method, kind + " method " + decl.name() + "." + method.name()
                            + " needs a return type");
                }
                TraitMethodInfo methodInfo = new TraitMethodInfo();
                methodInfo.node = method;
                methodInfo.name = method.name();
                methodInfo.tailParamTypes = tailParamTypes;
                methodInfo.returnType = resolveType(method.returnType(), false);
                methodInfo.hasDefault = method.body() != null;
                info.methods.put(method.name(), methodInfo);
            }
            traits.put(traitKey, info);
        }
    }

    private void collectGives(ExprNode[] statements) {
        for (ExprNode rawStatement : statements) {
            ExprNode statement = unwrap(rawStatement);
            if (!(statement instanceof GiveDeclNode decl)) {
                continue;
            }
            TraitInfo trait = traits.get(internalTraitName(decl.traitName()));
            if (trait == null) {
                throw error(decl, "unknown trait: " + decl.traitName());
            }
            Type resolvedTarget = resolveType(decl.targetType(), false);
            if (!(resolvedTarget instanceof Type.Named target) || !target.args.isEmpty()) {
                throw error(decl, "give target must be a non-generic named type: "
                        + decl.targetType().format());
            }
            Map<String, GiveInfo> byTrait = givesByType.computeIfAbsent(target.name,
                    ignored -> new LinkedHashMap<>());
            if (byTrait.containsKey(trait.name)) {
                throw error(decl, "duplicate give: " + trait.name + " for " + target.name);
            }
            GiveInfo give = new GiveInfo();
            give.node = decl;
            give.trait = trait;
            give.targetName = target.name;
            give.targetType = target;
            for (MethodDeclNode method : decl.methods()) {
                if (give.methods.containsKey(method.name())) {
                    throw error(method, "duplicate give method: " + method.name());
                }
                if (method.body() == null) {
                    throw error(method, "give method " + method.name() + " needs a body");
                }
                TraitMethodInfo signature = trait.methods.get(method.name());
                if (signature == null) {
                    throw error(method, "trait " + trait.name + " has no method "
                            + method.name());
                }
                validateGiveSignature(decl, trait, target, signature, method);
                give.methods.put(method.name(), method);
            }
            List<String> missing = new ArrayList<>();
            for (TraitMethodInfo signature : trait.methods.values()) {
                if (!give.methods.containsKey(signature.name) && !signature.hasDefault) {
                    missing.add(signature.name);
                }
            }
            if (!missing.isEmpty()) {
                throw error(decl, "give " + trait.name + " for " + target.name
                        + " misses methods: " + String.join(", ", missing));
            }
            for (String methodName : trait.methods.keySet()) {
                for (GiveInfo existing : byTrait.values()) {
                    if (existing.trait.methods.containsKey(methodName)) {
                        throw error(decl, "ambiguous trait method ." + methodName + " for "
                                + target.name + " from " + existing.trait.name + " and "
                                + trait.name);
                    }
                }
            }
            byTrait.put(trait.name, give);
            giveInfos.put(decl, give);
        }
    }

    private void validateGiveSignature(GiveDeclNode decl, TraitInfo trait, Type.Named target,
            TraitMethodInfo signature, MethodDeclNode method) {
        String label = "give " + trait.name + " for " + target.name + ": method " + signature.name;
        String[] params = method.params();
        int wantedParams = signature.tailParamTypes.size() + 1;
        if (params.length != wantedParams) {
            throw error(method, label + " wants " + wantedParams + " params, got "
                    + params.length);
        }
        if (!"self".equals(params[0])) {
            throw error(method, label + " needs self as first parameter");
        }
        TypeSyntax[] annotations = method.paramTypes();
        if (annotations != null && annotations.length > 0 && annotations[0] != null) {
            Type selfType = resolveType(annotations[0], false);
            if (!sameTypeNoBind(selfType, target)) {
                throw error(method, label + " self wants " + format(target) + ", got "
                        + format(selfType));
            }
        }
        for (int i = 1; i < params.length; i++) {
            TypeSyntax annotation = annotations == null || i >= annotations.length
                    ? null : annotations[i];
            if (annotation == null) {
                continue;
            }
            Type actual = resolveType(annotation, false);
            Type expected = signature.tailParamTypes.get(i - 1);
            if (!sameTypeNoBind(actual, expected)) {
                throw error(method, label + " parameter " + (i + 1) + " wants "
                        + format(expected) + ", got " + format(actual));
            }
        }
        if (method.returnType() != null) {
            Type actual = resolveType(method.returnType(), false);
            if (!sameTypeNoBind(actual, signature.returnType)) {
                throw error(method, label + " wants return " + format(signature.returnType)
                        + ", got " + format(actual));
            }
        }
    }

    private List<Type.Param> declaredTypeParams(ExprNode decl, String declName, String[] names) {
        List<Type.Param> params = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (names != null) {
            for (String name : names) {
                if (!seen.add(name)) {
                    throw error(decl, "duplicate type parameter: " + name);
                }
                if (isPredefinedTypeName(name)) {
                    throw error(decl, "type parameter cannot use builtin type name: " + name);
                }
                if (name.equals(declName)) {
                    throw error(decl, "type parameter cannot have the type name: " + name);
                }
                params.add(new Type.Param(name));
            }
        }
        return params;
    }

    private boolean isPredefinedTypeName(String name) {
        return switch (name) {
            case "Int", "Float", "Bool", "Text", "Fn", "Dynamic", "Any", "Never", "Err",
                    "Atomic", "Channel", "Reflection", "JavaClass", "JavaObject", "Foreign",
                    "Bytes", "BytesBuilder", "Path", "Reader", "Writer", "Command", "Process",
                    "ProcessOutput", "PathIter", "ZipWriter", "ZipReader" -> true;
            default -> false;
        };
    }

    private Type.Named templateNamed(String name, Type.Kind kind, List<Type.Param> params) {
        List<Type> args = new ArrayList<>();
        args.addAll(params);
        return new Type.Named(name, kind, args);
    }

    private Map<String, Type> paramScope(List<Type.Param> params) {
        Map<String, Type> scope = new LinkedHashMap<>();
        for (Type.Param param : params) {
            scope.put(param.name, param);
        }
        return scope;
    }

    private void precollectFunctions(ExprNode[] statements, Env scope) {
        for (ExprNode rawStatement : statements) {
            ExprNode statement = unwrap(rawStatement);
            if (statement instanceof FunctionDeclNode decl) {
                FunctionInfo info = functionInfos.get(decl);
                if (info == null) {
                    info = buildFunctionInfo(decl);
                    functionInfos.put(decl, info);
                }
                Scheme scheme = info.declaredTypeVars.isEmpty()
                        ? Scheme.mono(info.fnType)
                        : new Scheme(info.declaredTypeVars, info.fnType);
                info.binding = new Binding(decl.name(), scheme, false);
                scope.define(decl.name(), info.binding);
            }
        }
    }

    private FunctionInfo buildFunctionInfo(FunctionDeclNode decl) {
        Map<String, Type> typeScope = functionTypeParams(decl);
        FunctionInfo info = new FunctionInfo();
        for (Type type : typeScope.values()) {
            if (type instanceof Type.Var var) {
                info.declaredTypeVars.add(var);
            }
        }
        info.node = decl;
        info.name = decl.name();
        info.paramNames = decl.params();
        info.paramTypes = new ArrayList<>();
        TypeSyntax[] annotations = decl.paramTypes();
        for (int i = 0; i < decl.params().length; i++) {
            TypeSyntax annotation = annotations == null ? null : annotations[i];
            info.paramTypes.add(annotation == null
                    ? freshVar() : resolveType(annotation, false, typeScope));
        }
        if (decl.returnType() != null) {
            info.returnType = resolveType(decl.returnType(), false, typeScope);
            info.annotatedReturn = true;
        } else {
            info.returnType = freshVar();
            info.annotatedReturn = false;
        }
        info.fnType = new Type.FnType(info.paramTypes, info.returnType);
        return info;
    }

    private Map<String, Type> functionTypeParams(FunctionDeclNode decl) {
        Map<String, Type> scope = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        for (TypeParamDecl typeParam : decl.typeParams()) {
            if (!seen.add(typeParam.name())) {
                throw error(decl, "duplicate type parameter: " + typeParam.name());
            }
            if (isPredefinedTypeName(typeParam.name())) {
                throw error(decl, "type parameter cannot use builtin type name: "
                        + typeParam.name());
            }
            Type.Var var = freshVar();
            var.rigid = true;
            var.label = typeParam.name();
            Set<String> bounds = new HashSet<>();
            for (String bound : typeParam.bounds()) {
                String boundKey = internalTraitName(bound);
                TraitInfo trait = traits.get(boundKey);
                if (trait == null) {
                    throw error(decl, "unknown trait: " + bound);
                }
                if (trait.isInterface) {
                    throw error(decl, "interface " + bound
                            + " is a value type; use it directly or give a trait bound");
                }
                if (!bounds.add(boundKey)) {
                    throw error(decl, "duplicate trait bound: " + bound);
                }
                var.constraints.add(TRAIT_PREFIX + boundKey);
            }
            scope.put(typeParam.name(), var);
        }
        return scope;
    }

    // ------------------------------------------------------------------
    // Type resolution / unification / helpers
    // ------------------------------------------------------------------

    private Type.Var freshVar() {
        return new Type.Var(nextVarId++);
    }

    private Type.Var freshVarWithConstraints(Type.Var source) {
        Type.Var fresh = freshVar();
        fresh.constraints.addAll(source.constraints);
        return fresh;
    }

    private Type prune(Type type) {
        int guard = 0;
        while (type instanceof Type.Var v && v.instance != null && guard++ < 10000) {
            type = v.instance;
        }
        return type;
    }

    private Type simplify(Type type) {
        type = prune(type);
        if (type instanceof Type.Var) {
            return type;
        }
        if (type instanceof Type.Named named) {
            if (named.args.isEmpty()) {
                return named;
            }
            List<Type> args = new ArrayList<>(named.args.size());
            boolean changed = false;
            for (Type arg : named.args) {
                Type simplified = simplify(arg);
                changed |= simplified != arg;
                args.add(simplified);
            }
            return changed ? new Type.Named(named.name, named.kind, args) : named;
        }
        if (type instanceof Type.TupleType tuple) {
            List<Type> items = new ArrayList<>(tuple.items.size());
            boolean changed = false;
            for (Type item : tuple.items) {
                Type simplified = simplify(item);
                changed |= simplified != item;
                items.add(simplified);
            }
            return changed ? new Type.TupleType(items) : tuple;
        }
        if (type instanceof Type.FnType fn) {
            List<Type> params = new ArrayList<>(fn.params.size());
            boolean changed = false;
            for (Type param : fn.params) {
                Type simplified = simplify(param);
                changed |= simplified != param;
                params.add(simplified);
            }
            Type result = simplify(fn.result);
            changed |= result != fn.result;
            return changed ? new Type.FnType(params, result) : fn;
        }
        if (type instanceof Type.ErrType err) {
            if (err.payload == null) {
                return err;
            }
            Type payload = simplify(err.payload);
            return payload == err.payload ? err : new Type.ErrType(payload);
        }
        if (type instanceof Type.RefType ref) {
            Type inner = simplify(ref.inner);
            return inner == ref.inner ? ref : new Type.RefType(inner);
        }
        if (type instanceof Type.UnionType union) {
            List<Type> members = new ArrayList<>();
            for (Type member : union.members) {
                Type simplified = simplify(member);
                if (simplified == Type.NEVER) {
                    continue;
                }
                if (simplified == Type.DYNAMIC) {
                    return Type.DYNAMIC;
                }
                if (simplified instanceof Type.UnionType nested) {
                    for (Type inner : nested.members) {
                        addUniqueType(members, inner);
                    }
                } else {
                    addUniqueType(members, simplified);
                }
            }
            if (members.isEmpty()) {
                return Type.NEVER;
            }
            if (members.size() == 1) {
                return members.get(0);
            }
            if (members.size() == union.members.size()) {
                boolean sameOrder = true;
                for (int i = 0; i < members.size(); i++) {
                    if (union.members.get(i) != members.get(i)) {
                        sameOrder = false;
                        break;
                    }
                }
                if (sameOrder) {
                    return union;
                }
            }
            return new Type.UnionType(members);
        }
        return type;
    }

    private void addUniqueType(List<Type> list, Type candidate) {
        for (Type existing : list) {
            if (sameTypeNoBind(existing, candidate)) {
                return;
            }
        }
        list.add(candidate);
    }

    private Type makeUnion(List<Type> raw) {
        List<Type> flat = new ArrayList<>();
        for (Type item : raw) {
            Type simplified = simplify(item);
            if (simplified == Type.NEVER) {
                continue;
            }
            if (simplified == Type.DYNAMIC) {
                return Type.DYNAMIC;
            }
            if (simplified instanceof Type.UnionType nested) {
                for (Type inner : nested.members) {
                    addUniqueType(flat, simplify(inner));
                }
            } else {
                addUniqueType(flat, simplified);
            }
        }
        if (flat.isEmpty()) {
            return Type.NEVER;
        }
        if (flat.size() == 1) {
            return flat.get(0);
        }
        return new Type.UnionType(flat);
    }

    private boolean sameTypeNoBind(Type a, Type b) {
        a = simplify(a);
        b = simplify(b);
        if (a == b) {
            return true;
        }
        if (a instanceof Type.Named na && b instanceof Type.Named nb) {
            if (na.kind != nb.kind || !na.name.equals(nb.name)
                    || na.args.size() != nb.args.size()) {
                return false;
            }
            for (int i = 0; i < na.args.size(); i++) {
                if (!sameTypeNoBind(na.args.get(i), nb.args.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (a instanceof Type.Param pa && b instanceof Type.Param pb) {
            return pa == pb;
        }
        if (a instanceof Type.Meta ma && b instanceof Type.Meta mb) {
            return ma.kind == mb.kind && sameTypeNoBind(ma.target, mb.target);
        }
        if (a instanceof Type.Var && b instanceof Type.Var) {
            return a == b;
        }
        if (a instanceof Type.UnitType && b instanceof Type.UnitType) {
            return true;
        }
        if (a instanceof Type.NeverType && b instanceof Type.NeverType) {
            return true;
        }
        if (a instanceof Type.DynamicType && b instanceof Type.DynamicType) {
            return true;
        }
        if (a instanceof Type.TupleType ta && b instanceof Type.TupleType tb) {
            if (ta.items.size() != tb.items.size()) {
                return false;
            }
            for (int i = 0; i < ta.items.size(); i++) {
                if (!sameTypeNoBind(ta.items.get(i), tb.items.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (a instanceof Type.FnType fa && b instanceof Type.FnType fb) {
            if (fa.params.size() != fb.params.size()) {
                return false;
            }
            for (int i = 0; i < fa.params.size(); i++) {
                if (!sameTypeNoBind(fa.params.get(i), fb.params.get(i))) {
                    return false;
                }
            }
            return sameTypeNoBind(fa.result, fb.result);
        }
        if (a instanceof Type.ErrType ea && b instanceof Type.ErrType eb) {
            if (ea.payload == null || eb.payload == null) {
                return ea.payload == eb.payload;
            }
            return sameTypeNoBind(ea.payload, eb.payload);
        }
        if (a instanceof Type.UnionType ua && b instanceof Type.UnionType ub) {
            if (ua.members.size() != ub.members.size()) {
                return false;
            }
            for (Type ma : ua.members) {
                boolean found = false;
                for (Type mb : ub.members) {
                    if (sameTypeNoBind(ma, mb)) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    return false;
                }
            }
            return true;
        }
        if (a instanceof Type.RefType ra && b instanceof Type.RefType rb) {
            return sameTypeNoBind(ra.inner, rb.inner);
        }
        if (a instanceof Type.BitsetType ba && b instanceof Type.BitsetType bb) {
            if (ba.min != bb.min || ba.max != bb.max || ba.width != bb.width) {
                return false;
            }
            if (ba.enumType == null || bb.enumType == null) {
                return ba.enumType == null && bb.enumType == null;
            }
            return sameTypeNoBind(ba.enumType, bb.enumType);
        }
        if (a instanceof Type.BuiltinType ba && b instanceof Type.BuiltinType bb) {
            return ba.name.equals(bb.name);
        }
        if (a instanceof Type.BoundBuiltinType ba && b instanceof Type.BoundBuiltinType bb) {
            return ba.name.equals(bb.name) && sameTypeNoBind(ba.receiver, bb.receiver);
        }
        if (a instanceof Type.JavaCallableType ja && b instanceof Type.JavaCallableType jb) {
            return ja == jb;
        }
        return false;
    }

    private String format(Type type) {
        type = simplify(type);
        if (type instanceof Type.Named named) {
            if (named.args.isEmpty()) {
                return named.name;
            }
            StringBuilder sb = new StringBuilder(named.name).append('<');
            for (int i = 0; i < named.args.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(format(named.args.get(i)));
            }
            return sb.append('>').toString();
        }
        if (type instanceof Type.Param param) {
            return param.name;
        }
        if (type instanceof Type.Meta meta) {
            return meta.target.name;
        }
        if (type instanceof Type.UnitType) {
            return "()";
        }
        if (type instanceof Type.NeverType) {
            return "Never";
        }
        if (type instanceof Type.DynamicType) {
            return "Dynamic";
        }
        if (type instanceof Type.Var v) {
            if (v.label != null) {
                return v.label;
            }
            if (v.hasConstraint(Type.NUMERIC)) {
                return "a number";
            }
            if (v.hasConstraint(Type.ENUM)) {
                return "an enum";
            }
            if (v.hasConstraint(Type.UNION)) {
                return "a union";
            }
            return "unknown type";
        }
        if (type instanceof Type.TupleType tuple) {
            StringBuilder sb = new StringBuilder("(");
            for (int i = 0; i < tuple.items.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(format(tuple.items.get(i)));
            }
            if (tuple.items.size() == 1) {
                sb.append(',');
            }
            return sb.append(')').toString();
        }
        if (type instanceof Type.FnType fn) {
            StringBuilder sb = new StringBuilder();
            if (fn.params.size() == 1) {
                sb.append(format(fn.params.get(0)));
            } else {
                sb.append('(');
                for (int i = 0; i < fn.params.size(); i++) {
                    if (i > 0) {
                        sb.append(", ");
                    }
                    sb.append(format(fn.params.get(i)));
                }
                sb.append(')');
            }
            return sb.append(" -> ").append(format(fn.result)).toString();
        }
        if (type instanceof Type.ErrType err) {
            return err.payload == null ? "Err" : "Err<" + format(err.payload) + ">";
        }
        if (type instanceof Type.UnionType union) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < union.members.size(); i++) {
                if (i > 0) {
                    sb.append(" | ");
                }
                sb.append(format(union.members.get(i)));
            }
            return sb.toString();
        }
        if (type instanceof Type.RefType ref) {
            return "ref " + format(ref.inner);
        }
        if (type instanceof Type.BitsetType bitset) {
            return bitset.enumType != null
                    ? "bitset of " + format(bitset.enumType)
                    : "bitset of " + bitset.min + ".." + bitset.max;
        }
        if (type instanceof Type.BuiltinType builtin) {
            return "fn " + builtin.name;
        }
        if (type instanceof Type.BoundBuiltinType builtin) {
            return "fn " + builtin.name;
        }
        if (type instanceof Type.JavaCallableType callable) {
            return "java fn " + callable.owner.getName() + "." + callable.name;
        }
        return type.toString();
    }

    private String withContext(String context, String message) {
        return context == null || context.isEmpty() ? message : context + ": " + message;
    }

    private RastaTypeException error(ExprNode node, String message) {
        int line = node.line() > 0 ? node.line() : 1;
        int col = node.column() > 0 ? node.column() : 1;
        return new RastaTypeException(sourceName, line, col, message);
    }

    private RastaTypeException error(RastaPattern pattern, String message) {
        int line = pattern.line() > 0 ? pattern.line() : 1;
        int col = pattern.column() > 0 ? pattern.column() : 1;
        return new RastaTypeException(sourceName, line, col, message);
    }

    private RastaTypeException error(TypeSyntax syntax, String message) {
        int line = syntax.line() > 0 ? syntax.line() : 1;
        int col = syntax.column() > 0 ? syntax.column() : 1;
        return new RastaTypeException(sourceName, line, col, message);
    }

    private RastaTypeException mismatchError(Type actual, Type expected, int line, int col,
            String context) {
        return new RastaTypeException(sourceName, Math.max(1, line), Math.max(1, col),
                withContext(context, "expected " + format(expected) + ", got " + format(actual)));
    }

    private RastaTypeException constraintError(String constraint, Type actual, int line, int col,
            String context) {
        String msg;
        if (constraint.startsWith(TRAIT_PREFIX)) {
            String traitName = constraint.substring(TRAIT_PREFIX.length());
            msg = "type " + format(actual) + " does not implement trait " + traitName;
        } else {
            msg = switch (constraint) {
                case Type.NUMERIC -> "want numbers, got " + format(actual);
                case Type.ENUM -> "want enum, got " + format(actual);
                case Type.UNION -> "want union, got " + format(actual);
                default -> "unsupported type, got " + format(actual);
            };
        }
        return new RastaTypeException(sourceName, Math.max(1, line), Math.max(1, col),
                withContext(context, msg));
    }

    private RastaTypeException errorAt(int line, int col, String message) {
        return new RastaTypeException(sourceName, Math.max(1, line), Math.max(1, col), message);
    }

    private Type resolveType(TypeSyntax syntax, boolean allowErrWildcard) {
        return resolveType(syntax, allowErrWildcard, Map.of());
    }

    private Type resolveType(TypeSyntax syntax, boolean allowErrWildcard,
            Map<String, Type> typeParams) {
        if (syntax instanceof TypeSyntax.Named named) {
            String name = named.name();
            List<TypeSyntax> args = named.args();
            Type param = typeParams.get(name);
            if (param != null) {
                if (!args.isEmpty()) {
                    throw error(named, "type parameter " + name + " does not take type arguments");
                }
                return param;
            }
            switch (name) {
                case "Int":
                    requireNoArgs(named, args);
                    return Type.INT;
                case "Float":
                    requireNoArgs(named, args);
                    return Type.FLOAT;
                case "Bool":
                    requireNoArgs(named, args);
                    return Type.BOOL;
                case "Text":
                    requireNoArgs(named, args);
                    return Type.TEXT;
                case "Fn":
                    requireNoArgs(named, args);
                    return Type.FN;
                case "Dynamic":
                case "Any":
                    requireNoArgs(named, args);
                    return Type.DYNAMIC;
                case "Never":
                    requireNoArgs(named, args);
                    return Type.NEVER;
                case "Err":
                    if (args.isEmpty()) {
                        return Type.ERR_ANY;
                    }
                    if (args.size() != 1) {
                        throw error(named, "Err takes one payload type: Err<Text>");
                    }
                    return new Type.ErrType(resolveType(args.get(0), false, typeParams));
                case "Atomic":
                    requireNoArgs(named, args);
                    return Type.ATOMIC;
                case "Channel":
                    requireNoArgs(named, args);
                    return Type.CHANNEL;
                case "Reflection":
                    requireNoArgs(named, args);
                    return Type.REFLECTION;
                case "JavaClass":
                    requireNoArgs(named, args);
                    return Type.JAVA_CLASS;
                case "JavaObject":
                case "Foreign":
                    requireNoArgs(named, args);
                    return Type.JAVA_OBJECT;
                case "Bytes":
                    requireNoArgs(named, args);
                    return Type.BYTES;
                case "BytesBuilder":
                    requireNoArgs(named, args);
                    return Type.BYTES_BUILDER;
                case "Path":
                    requireNoArgs(named, args);
                    return Type.PATH;
                case "Reader":
                    requireNoArgs(named, args);
                    return Type.READER;
                case "Writer":
                    requireNoArgs(named, args);
                    return Type.WRITER;
                case "Command":
                    requireNoArgs(named, args);
                    return Type.COMMAND;
                case "Process":
                    requireNoArgs(named, args);
                    return Type.PROCESS;
                case "ProcessOutput":
                    requireNoArgs(named, args);
                    return Type.PROCESS_OUTPUT;
                case "PathIter":
                    requireNoArgs(named, args);
                    return Type.PATH_ITER;
                case "ZipWriter":
                    requireNoArgs(named, args);
                    return Type.ZIP_WRITER;
                case "ZipReader":
                    requireNoArgs(named, args);
                    return Type.ZIP_READER;
                default:
                    break;
            }
            String typeKey = internalTypeName(name);
            Type.Named registered = namedTypes.get(typeKey);
            if (registered == null && !typeKey.equals(name)) {
                registered = namedTypes.get(name);
            }
            if (registered != null) {
                int expected = registered.args.size();
                if (expected == 0) {
                    requireNoArgs(named, args);
                    return registered;
                }
                if (args.size() != expected) {
                    throw error(named, "type " + name + " wants " + expected
                            + " type arguments, got " + args.size());
                }
                List<Type> resolvedArgs = new ArrayList<>();
                for (TypeSyntax arg : args) {
                    resolvedArgs.add(resolveType(arg, allowErrWildcard, typeParams));
                }
                return new Type.Named(registered.name, registered.kind, resolvedArgs);
            }
            if (traits.containsKey(internalTraitName(name))) {
                throw error(named, "trait " + name
                        + " is a contract, not a value type; use a bound <T: " + name + ">");
            }
            if (looksExceptionType(name)) {
                requireNoArgs(named, args);
                discoverJavaClass(name);
                Type.Named existing = namedTypes.get(name);
                if (existing == null) {
                    existing = new Type.Named(name, Type.Kind.EXCEPTION);
                    namedTypes.put(name, existing);
                }
                return existing;
            }
            throw error(named, "unknown type: " + name
                    + "; use Int, Float, Bool, Text, (), Err<T>, a declared type, or a union A | B");
        }
        if (syntax instanceof TypeSyntax.Bitset bitset) {
            if (bitset.range()) {
                long min = bitset.min();
                long max = bitset.max();
                if (min < 0 || max < min) {
                    throw error(bitset, "bitset range wants 0 <= min <= max, got "
                            + min + ".." + max);
                }
                long width = max - min + 1;
                if (width > 4096) {
                    throw error(bitset, "bitset range width must be 1..4096, got " + width);
                }
                return new Type.BitsetType(null, min, max, (int) width);
            }
            Type domain = simplify(resolveType(bitset.enumDomain(), false, typeParams));
            if (!(domain instanceof Type.Named named) || named.kind != Type.Kind.ENUM
                    || !named.args.isEmpty()) {
                throw error(bitset, "bitset domain must be an enum or non-negative range, got "
                        + format(domain));
            }
            EnumInfo info = enums.get(named.name);
            if (info == null) {
                throw error(bitset, "unknown enum for bitset: " + named.name);
            }
            int width = info.variants.size();
            if (width < 1 || width > 4096) {
                throw error(bitset, "bitset enum domain wants 1..4096 variants, got " + width);
            }
            return new Type.BitsetType(named, 0, width - 1, width);
        }
        if (syntax instanceof TypeSyntax.Unit) {
            return Type.UNIT;
        }
        if (syntax instanceof TypeSyntax.Tuple tuple) {
            List<Type> items = new ArrayList<>();
            for (TypeSyntax item : tuple.items()) {
                items.add(resolveType(item, allowErrWildcard, typeParams));
            }
            return new Type.TupleType(items);
        }
        if (syntax instanceof TypeSyntax.Union union) {
            List<Type> members = new ArrayList<>();
            for (TypeSyntax member : union.members()) {
                members.add(resolveType(member, allowErrWildcard, typeParams));
            }
            return makeUnion(members);
        }
        if (syntax instanceof TypeSyntax.Function fn) {
            Type from = resolveType(fn.from(), allowErrWildcard, typeParams);
            Type to = resolveType(fn.to(), false, typeParams);
            return new Type.FnType(List.of(from), to);
        }
        if (syntax instanceof TypeSyntax.Ref ref) {
            return new Type.RefType(resolveType(ref.inner(), allowErrWildcard, typeParams));
        }
        throw error(syntax, "unknown type syntax: " + syntax.format());
    }

    private void requireNoArgs(TypeSyntax syntax, List<TypeSyntax> args) {
        if (!args.isEmpty()) {
            throw error(syntax, "type " + syntax.format() + " does not take type arguments");
        }
    }

    private boolean looksExceptionType(String name) {
        return name.equals("Throwable") || name.endsWith("Exception") || name.endsWith("Error");
    }

    private Set<Type.Var> freeVars(Type type) {
        Set<Type.Var> out = Collections.newSetFromMap(new IdentityHashMap<>());
        collectFreeVars(type, out);
        return out;
    }

    private void collectFreeVars(Type type, Set<Type.Var> out) {
        type = prune(type);
        if (type instanceof Type.Var v) {
            out.add(v);
            return;
        }
        if (type instanceof Type.Named named) {
            for (Type arg : named.args) {
                collectFreeVars(arg, out);
            }
        } else if (type instanceof Type.TupleType tuple) {
            for (Type item : tuple.items) {
                collectFreeVars(item, out);
            }
        } else if (type instanceof Type.FnType fn) {
            for (Type param : fn.params) {
                collectFreeVars(param, out);
            }
            collectFreeVars(fn.result, out);
        } else if (type instanceof Type.ErrType err) {
            if (err.payload != null) {
                collectFreeVars(err.payload, out);
            }
        } else if (type instanceof Type.UnionType union) {
            for (Type member : union.members) {
                collectFreeVars(member, out);
            }
        } else if (type instanceof Type.RefType ref) {
            collectFreeVars(ref.inner, out);
        } else if (type instanceof Type.BoundBuiltinType bound) {
            collectFreeVars(bound.receiver, out);
        }
    }

    private Set<Type.Var> envFreeVars(Env env) {
        Set<Type.Var> out = Collections.newSetFromMap(new IdentityHashMap<>());
        Env current = env;
        while (current != null) {
            for (Binding binding : current.bindings.values()) {
                Set<Type.Var> vars = freeVars(binding.scheme.type);
                for (Type.Var quantified : binding.scheme.vars) {
                    vars.remove(quantified);
                }
                out.addAll(vars);
            }
            current = current.parent;
        }
        return out;
    }

    private Scheme generalize(Env env, Type type) {
        Set<Type.Var> envVars = envFreeVars(env);
        Set<Type.Var> free = freeVars(type);
        List<Type.Var> quantified = new ArrayList<>();
        for (Type.Var var : free) {
            if (!envVars.contains(var)) {
                quantified.add(var);
            }
        }
        quantified.sort((a, b) -> Integer.compare(a.id, b.id));
        return new Scheme(quantified, type);
    }

    private Type instantiate(Scheme scheme) {
        if (scheme.vars.isEmpty()) {
            return scheme.type;
        }
        IdentityHashMap<Type.Var, Type.Var> mapping = new IdentityHashMap<>();
        for (Type.Var var : scheme.vars) {
            mapping.put(var, freshVarWithConstraints(var));
        }
        return replaceVars(scheme.type, mapping);
    }

    private Type replaceVars(Type type, IdentityHashMap<Type.Var, Type.Var> mapping) {
        type = prune(type);
        if (type instanceof Type.Var v) {
            Type.Var mapped = mapping.get(v);
            return mapped != null ? mapped : v;
        }
        if (type instanceof Type.Named named) {
            if (named.args.isEmpty()) {
                return named;
            }
            List<Type> args = new ArrayList<>();
            for (Type arg : named.args) {
                args.add(replaceVars(arg, mapping));
            }
            return new Type.Named(named.name, named.kind, args);
        }
        if (type instanceof Type.TupleType tuple) {
            List<Type> items = new ArrayList<>();
            for (Type item : tuple.items) {
                items.add(replaceVars(item, mapping));
            }
            return new Type.TupleType(items);
        }
        if (type instanceof Type.FnType fn) {
            List<Type> params = new ArrayList<>();
            for (Type param : fn.params) {
                params.add(replaceVars(param, mapping));
            }
            return new Type.FnType(params, replaceVars(fn.result, mapping));
        }
        if (type instanceof Type.ErrType err) {
            return err.payload == null ? err : new Type.ErrType(replaceVars(err.payload, mapping));
        }
        if (type instanceof Type.UnionType union) {
            List<Type> members = new ArrayList<>();
            for (Type member : union.members) {
                members.add(replaceVars(member, mapping));
            }
            return new Type.UnionType(members);
        }
        if (type instanceof Type.RefType ref) {
            return new Type.RefType(replaceVars(ref.inner, mapping));
        }
        if (type instanceof Type.BoundBuiltinType bound) {
            return new Type.BoundBuiltinType(bound.name, replaceVars(bound.receiver, mapping));
        }
        return type;
    }

    private Type substituteParams(Type type, IdentityHashMap<Type.Param, Type> mapping) {
        if (mapping.isEmpty()) {
            return type;
        }
        type = prune(type);
        if (type instanceof Type.Param param) {
            Type replacement = mapping.get(param);
            return replacement != null ? replacement : param;
        }
        if (type instanceof Type.Named named) {
            if (named.args.isEmpty()) {
                return named;
            }
            List<Type> args = new ArrayList<>();
            boolean changed = false;
            for (Type arg : named.args) {
                Type substituted = substituteParams(arg, mapping);
                changed |= substituted != arg;
                args.add(substituted);
            }
            return changed ? new Type.Named(named.name, named.kind, args) : named;
        }
        if (type instanceof Type.TupleType tuple) {
            List<Type> items = new ArrayList<>();
            boolean changed = false;
            for (Type item : tuple.items) {
                Type substituted = substituteParams(item, mapping);
                changed |= substituted != item;
                items.add(substituted);
            }
            return changed ? new Type.TupleType(items) : tuple;
        }
        if (type instanceof Type.FnType fn) {
            List<Type> params = new ArrayList<>();
            boolean changed = false;
            for (Type param : fn.params) {
                Type substituted = substituteParams(param, mapping);
                changed |= substituted != param;
                params.add(substituted);
            }
            Type result = substituteParams(fn.result, mapping);
            changed |= result != fn.result;
            return changed ? new Type.FnType(params, result) : fn;
        }
        if (type instanceof Type.ErrType err) {
            if (err.payload == null) {
                return err;
            }
            Type payload = substituteParams(err.payload, mapping);
            return payload == err.payload ? err : new Type.ErrType(payload);
        }
        if (type instanceof Type.UnionType union) {
            List<Type> members = new ArrayList<>();
            boolean changed = false;
            for (Type member : union.members) {
                Type substituted = substituteParams(member, mapping);
                changed |= substituted != member;
                members.add(substituted);
            }
            return changed ? new Type.UnionType(members) : union;
        }
        if (type instanceof Type.RefType ref) {
            Type inner = substituteParams(ref.inner, mapping);
            return inner == ref.inner ? ref : new Type.RefType(inner);
        }
        if (type instanceof Type.BoundBuiltinType bound) {
            Type receiver = substituteParams(bound.receiver, mapping);
            return receiver == bound.receiver ? bound
                    : new Type.BoundBuiltinType(bound.name, receiver);
        }
        if (type instanceof Type.Meta meta) {
            Type target = substituteParams(meta.target, mapping);
            return target == meta.target || !(target instanceof Type.Named named)
                    ? meta : new Type.Meta(named, meta.kind);
        }
        return type;
    }

    private IdentityHashMap<Type.Param, Type> freshParamMapping(List<Type.Param> params) {
        IdentityHashMap<Type.Param, Type> mapping = new IdentityHashMap<>();
        for (Type.Param param : params) {
            mapping.put(param, freshVar());
        }
        return mapping;
    }

    private IdentityHashMap<Type.Param, Type> paramMappingFor(Type.Named instance,
            List<Type.Param> params) {
        IdentityHashMap<Type.Param, Type> mapping = new IdentityHashMap<>();
        if (instance.args.size() == params.size()) {
            for (int i = 0; i < params.size(); i++) {
                mapping.put(params.get(i), instance.args.get(i));
            }
        } else if (!params.isEmpty()) {
            for (Type.Param param : params) {
                mapping.put(param, freshVar());
            }
        }
        return mapping;
    }

    private List<Type> substituteParams(List<Type> types,
            IdentityHashMap<Type.Param, Type> mapping) {
        List<Type> result = new ArrayList<>(types.size());
        for (Type type : types) {
            result.add(substituteParams(type, mapping));
        }
        return result;
    }

    private IdentityHashMap<Type.Param, Type> patternParamMapping(Type subject, String typeName,
            Type.Kind kind, List<Type.Param> params) {
        Type.Named named = firstNamedMember(subject, typeName, kind);
        if (named != null) {
            return paramMappingFor(named, params);
        }
        return freshParamMapping(params);
    }

    private Type.Named firstNamedMember(Type subject, String typeName, Type.Kind kind) {
        subject = simplify(subject);
        if (subject instanceof Type.Named named) {
            return named.name.equals(typeName) && named.kind == kind ? named : null;
        }
        if (subject instanceof Type.UnionType union) {
            for (Type member : union.members) {
                Type.Named found = firstNamedMember(member, typeName, kind);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private boolean implementsInterface(Type.Named actual, String interfaceName) {
        if (actual.kind == Type.Kind.INTERFACE) {
            return actual.name.equals(interfaceName);
        }
        if (!actual.args.isEmpty()) {
            return false;
        }
        Map<String, GiveInfo> byTrait = givesByType.get(actual.name);
        if (byTrait == null) {
            return false;
        }
        GiveInfo give = byTrait.get(interfaceName);
        return give != null && give.trait.isInterface;
    }

    private boolean satisfiesConstraint(String constraint, Type type) {
        type = simplify(type);
        if (type == Type.DYNAMIC || type == Type.NEVER) {
            return true;
        }
        if (type instanceof Type.Var v) {
            return v.hasConstraint(constraint);
        }
        if (type instanceof Type.UnionType union) {
            for (Type member : union.members) {
                if (!satisfiesConstraint(constraint, member)) {
                    return false;
                }
            }
            return true;
        }
        if (constraint.startsWith(TRAIT_PREFIX)) {
            String traitName = constraint.substring(TRAIT_PREFIX.length());
            if (type instanceof Type.Named named && named.args.isEmpty()) {
                Map<String, GiveInfo> byTrait = givesByType.get(named.name);
                return byTrait != null && byTrait.containsKey(traitName);
            }
            return false;
        }
        if (constraint.equals(Type.NUMERIC)) {
            return type instanceof Type.Named named
                    && (named.kind == Type.Kind.INT || named.kind == Type.Kind.FLOAT);
        }
        if (constraint.equals(Type.ENUM)) {
            return type instanceof Type.Named named && named.kind == Type.Kind.ENUM;
        }
        if (constraint.equals(Type.UNION)) {
            return type instanceof Type.Named named && named.kind == Type.Kind.UNION;
        }
        return true;
    }

    private void addConstraint(Type type, String constraint, int line, int col, String context) {
        type = prune(type);
        if (type instanceof Type.Var v) {
            v.constraints.add(constraint);
            return;
        }
        if (!satisfiesConstraint(constraint, type)) {
            throw constraintError(constraint, type, line, col, context);
        }
    }

    private boolean occurs(Type.Var needle, Type type) {
        type = prune(type);
        if (type == needle) {
            return true;
        }
        if (type instanceof Type.Var) {
            return false;
        }
        if (type instanceof Type.Named named) {
            for (Type arg : named.args) {
                if (occurs(needle, arg)) {
                    return true;
                }
            }
        } else if (type instanceof Type.TupleType tuple) {
            for (Type item : tuple.items) {
                if (occurs(needle, item)) {
                    return true;
                }
            }
        } else if (type instanceof Type.FnType fn) {
            for (Type param : fn.params) {
                if (occurs(needle, param)) {
                    return true;
                }
            }
            return occurs(needle, fn.result);
        } else if (type instanceof Type.ErrType err) {
            return err.payload != null && occurs(needle, err.payload);
        } else if (type instanceof Type.UnionType union) {
            for (Type member : union.members) {
                if (occurs(needle, member)) {
                    return true;
                }
            }
        } else if (type instanceof Type.RefType ref) {
            return occurs(needle, ref.inner);
        } else if (type instanceof Type.BoundBuiltinType bound) {
            return occurs(needle, bound.receiver);
        }
        return false;
    }

    private void bindVar(Type.Var var, Type rawTarget, int line, int col, String context) {
        var = (Type.Var) prune(var);
        Type target = simplify(rawTarget);
        if (target == var) {
            return;
        }
        if (var.rigid) {
            throw mismatchError(var, target, line, col, context);
        }
        if (target instanceof Type.Var other && other.instance == null) {
            if (!var.constraints.isEmpty()) {
                other.constraints.addAll(var.constraints);
            }
            var.instance = other;
            return;
        }
        if (occurs(var, target)) {
            throw errorAt(line, col, withContext(context,
                    "infinite type: a type variable is used inside itself"));
        }
        for (String constraint : var.constraints) {
            if (!satisfiesConstraint(constraint, target)) {
                throw constraintError(constraint, target, line, col, context);
            }
        }
        var.instance = target;
    }

    private void unify(Type a, Type b, int line, int col, String context) {
        a = simplify(a);
        b = simplify(b);
        if (sameTypeNoBind(a, b)) {
            return;
        }
        if (a == Type.NEVER || b == Type.NEVER) {
            if (a instanceof Type.Var av) {
                bindVar(av, b, line, col, context);
            } else if (b instanceof Type.Var bv) {
                bindVar(bv, a, line, col, context);
            }
            return;
        }
        if (a == Type.DYNAMIC || b == Type.DYNAMIC) {
            return;
        }
        if (a instanceof Type.Var av && b instanceof Type.Var bv) {
            if (av.rigid && bv.rigid) {
                throw mismatchError(a, b, line, col, context);
            }
            if (av.rigid) {
                bindVar(bv, av, line, col, context);
                return;
            }
            if (bv.rigid) {
                bindVar(av, bv, line, col, context);
                return;
            }
            bindVar(av, b, line, col, context);
            return;
        }
        if (a instanceof Type.Var av) {
            bindVar(av, b, line, col, context);
            return;
        }
        if (b instanceof Type.Var bv) {
            bindVar(bv, a, line, col, context);
            return;
        }
        if (a instanceof Type.Named na && b instanceof Type.Named nb) {
            if (na.kind != nb.kind || !na.name.equals(nb.name)
                    || na.args.size() != nb.args.size()) {
                throw mismatchError(a, b, line, col, context);
            }
            for (int i = 0; i < na.args.size(); i++) {
                try {
                    unify(na.args.get(i), nb.args.get(i), line, col, context);
                } catch (RastaTypeException e) {
                    throw mismatchError(a, b, line, col, context);
                }
            }
            return;
        }
        if (a instanceof Type.Param pa && b instanceof Type.Param pb) {
            if (pa == pb) {
                return;
            }
            throw mismatchError(a, b, line, col, context);
        }
        if (a instanceof Type.TupleType ta && b instanceof Type.TupleType tb) {
            if (ta.items.size() != tb.items.size()) {
                throw mismatchError(a, b, line, col, context);
            }
            for (int i = 0; i < ta.items.size(); i++) {
                unify(ta.items.get(i), tb.items.get(i), line, col, context);
            }
            return;
        }
        if (a instanceof Type.FnType fa && b instanceof Type.FnType fb) {
            if (fa.params.size() != fb.params.size()) {
                throw mismatchError(a, b, line, col, context);
            }
            for (int i = 0; i < fa.params.size(); i++) {
                unify(fa.params.get(i), fb.params.get(i), line, col, context);
            }
            unify(fa.result, fb.result, line, col, context);
            return;
        }
        if (a instanceof Type.ErrType ea && b instanceof Type.ErrType eb) {
            if (ea.payload == null || eb.payload == null) {
                return;
            }
            unify(ea.payload, eb.payload, line, col, context);
            return;
        }
        if (a instanceof Type.UnionType || b instanceof Type.UnionType) {
            checkSubtype(a, b, line, col, context);
            return;
        }
        if (a instanceof Type.RefType ra && b instanceof Type.RefType rb) {
            unify(ra.inner, rb.inner, line, col, context);
            return;
        }
        if (a instanceof Type.UnitType && b instanceof Type.UnitType) {
            return;
        }
        if (a instanceof Type.Meta ma && b instanceof Type.Meta mb) {
            if (ma.kind == mb.kind && sameTypeNoBind(ma.target, mb.target)) {
                return;
            }
            throw mismatchError(a, b, line, col, context);
        }
        if (a instanceof Type.BuiltinType ba && b instanceof Type.BuiltinType bb
                && ba.name.equals(bb.name)) {
            return;
        }
        if (a instanceof Type.BoundBuiltinType ba && b instanceof Type.BoundBuiltinType bb
                && ba.name.equals(bb.name)) {
            unify(ba.receiver, bb.receiver, line, col, context);
            return;
        }
        throw mismatchError(a, b, line, col, context);
    }

    private boolean isSubtype(Type actual, Type expected) {
        actual = simplify(actual);
        expected = simplify(expected);
        if (sameTypeNoBind(actual, expected)) {
            return true;
        }
        if (actual == Type.NEVER || actual == Type.DYNAMIC || expected == Type.DYNAMIC) {
            return true;
        }
        if (actual instanceof Type.Var || expected instanceof Type.Var) {
            return false;
        }
        if (actual instanceof Type.UnionType au) {
            for (Type member : au.members) {
                if (!isSubtype(member, expected)) {
                    return false;
                }
            }
            return true;
        }
        if (expected instanceof Type.UnionType eu) {
            for (Type member : eu.members) {
                if (isSubtype(actual, member)) {
                    return true;
                }
            }
            return false;
        }
        if (isFunctionLike(actual)
                && expected instanceof Type.Named ne && ne.kind == Type.Kind.FUNCTION) {
            return true;
        }
        if (actual instanceof Type.Named na && na.kind == Type.Kind.FUNCTION
                && expected instanceof Type.FnType) {
            return true;
        }
        if (actual instanceof Type.Named na && expected instanceof Type.Named ne) {
            if (ne.kind == Type.Kind.INTERFACE && implementsInterface(na, ne.name)) {
                return true;
            }
            if (na.kind == Type.Kind.JAVA_CLASS && ne == Type.JAVA_CLASS) {
                return true;
            }
            if ((na.kind == Type.Kind.JAVA_OBJECT || na.kind == Type.Kind.EXCEPTION)
                    && ne == Type.JAVA_OBJECT) {
                return true;
            }
            if (na.kind == ne.kind && na.name.equals(ne.name)
                    && na.args.size() == ne.args.size()) {
                for (int i = 0; i < na.args.size(); i++) {
                    if (!isSubtype(na.args.get(i), ne.args.get(i))) {
                        return false;
                    }
                }
                return true;
            }
            return na.args.isEmpty() && ne.args.isEmpty()
                    && na.kind == Type.Kind.INT && ne.kind == Type.Kind.FLOAT;
        }
        if (actual instanceof Type.UnitType && expected instanceof Type.UnitType) {
            return true;
        }
        if (actual instanceof Type.TupleType ta && expected instanceof Type.TupleType tb) {
            if (ta.items.size() != tb.items.size()) {
                return false;
            }
            for (int i = 0; i < ta.items.size(); i++) {
                if (!isSubtype(ta.items.get(i), tb.items.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (actual instanceof Type.FnType fa && expected instanceof Type.FnType fb) {
            if (fa.params.size() != fb.params.size()) {
                return false;
            }
            for (int i = 0; i < fa.params.size(); i++) {
                if (!isSubtype(fb.params.get(i), fa.params.get(i))) {
                    return false;
                }
            }
            return isSubtype(fa.result, fb.result);
        }
        if (actual instanceof Type.ErrType ea && expected instanceof Type.ErrType eb) {
            if (eb.payload == null || ea.payload == null) {
                return true;
            }
            return isSubtype(ea.payload, eb.payload);
        }
        if (actual instanceof Type.RefType ra && expected instanceof Type.RefType rb) {
            return isSubtype(ra.inner, rb.inner) && isSubtype(rb.inner, ra.inner);
        }
        if (actual instanceof Type.Meta ma && expected instanceof Type.Meta mb) {
            return ma.kind == mb.kind && sameTypeNoBind(ma.target, mb.target);
        }
        if (actual instanceof Type.BuiltinType ba && expected instanceof Type.BuiltinType bb) {
            return ba.name.equals(bb.name);
        }
        if (actual instanceof Type.BoundBuiltinType ba && expected instanceof Type.BoundBuiltinType bb) {
            return ba.name.equals(bb.name) && isSubtype(ba.receiver, bb.receiver);
        }
        return false;
    }

    private boolean containsUnboundVar(Type type) {
        type = simplify(type);
        if (type instanceof Type.Var) {
            return true;
        }
        if (type instanceof Type.Named named) {
            for (Type arg : named.args) {
                if (containsUnboundVar(arg)) {
                    return true;
                }
            }
        } else if (type instanceof Type.TupleType tuple) {
            for (Type item : tuple.items) {
                if (containsUnboundVar(item)) {
                    return true;
                }
            }
        } else if (type instanceof Type.FnType fn) {
            for (Type param : fn.params) {
                if (containsUnboundVar(param)) {
                    return true;
                }
            }
            return containsUnboundVar(fn.result);
        } else if (type instanceof Type.ErrType err) {
            return err.payload != null && containsUnboundVar(err.payload);
        } else if (type instanceof Type.UnionType union) {
            for (Type member : union.members) {
                if (containsUnboundVar(member)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean shapeCompatible(Type actual, Type expected) {
        actual = simplify(actual);
        expected = simplify(expected);
        if (expected instanceof Type.Var) {
            return true;
        }
        if (expected instanceof Type.UnionType eu) {
            for (Type member : eu.members) {
                if (shapeCompatible(actual, member)) {
                    return true;
                }
            }
            return false;
        }
        if (actual instanceof Type.Var) {
            return true;
        }
        if (actual instanceof Type.Named na && expected instanceof Type.Named ne) {
            if (na.kind != ne.kind || !na.name.equals(ne.name)
                    || na.args.size() != ne.args.size()) {
                return false;
            }
            for (int i = 0; i < na.args.size(); i++) {
                if (!shapeCompatible(na.args.get(i), ne.args.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (actual instanceof Type.TupleType ta && expected instanceof Type.TupleType tb) {
            return ta.items.size() == tb.items.size();
        }
        if (actual instanceof Type.FnType fa && expected instanceof Type.FnType fb) {
            return fa.params.size() == fb.params.size();
        }
        if (actual instanceof Type.ErrType && expected instanceof Type.ErrType) {
            return true;
        }
        return sameTypeNoBind(actual, expected);
    }

    private boolean isFunctionLike(Type type) {
        type = simplify(type);
        return type instanceof Type.FnType || type instanceof Type.BuiltinType
                || type instanceof Type.BoundBuiltinType
                || type instanceof Type.JavaCallableType
                || (type instanceof Type.Named named && named.kind == Type.Kind.FUNCTION);
    }

    private void checkSubtype(Type actual, Type expected, int line, int col, String context) {
        actual = simplify(actual);
        expected = simplify(expected);
        if (sameTypeNoBind(actual, expected)) {
            return;
        }
        if (actual == Type.NEVER || actual == Type.DYNAMIC || expected == Type.DYNAMIC) {
            return;
        }
        if (actual instanceof Type.Var av) {
            if (av.rigid && !(expected instanceof Type.Var)) {
                throw mismatchError(actual, expected, line, col, context);
            }
            unify(av, expected, line, col, context);
            return;
        }
        if (expected instanceof Type.Var ev) {
            if (ev.rigid && !(actual instanceof Type.Var)) {
                throw mismatchError(actual, expected, line, col, context);
            }
            unify(ev, actual, line, col, context);
            return;
        }
        if (actual instanceof Type.UnionType au) {
            for (Type member : au.members) {
                checkSubtype(member, expected, line, col, context);
            }
            return;
        }
        if (expected instanceof Type.UnionType eu) {
            for (Type member : eu.members) {
                Type concrete = simplify(member);
                if (!containsUnboundVar(concrete) && isSubtype(actual, concrete)) {
                    return;
                }
            }
            for (Type member : eu.members) {
                Type generic = simplify(member);
                if (!(generic instanceof Type.Var) && containsUnboundVar(generic)
                        && shapeCompatible(actual, generic)) {
                    checkSubtype(actual, generic, line, col, context);
                    return;
                }
            }
            for (Type member : eu.members) {
                Type generic = simplify(member);
                if (generic instanceof Type.Var && shapeCompatible(actual, generic)) {
                    checkSubtype(actual, generic, line, col, context);
                    return;
                }
            }
            if (isSubtype(actual, eu)) {
                return;
            }
            throw mismatchError(actual, expected, line, col, context);
        }
        if (isFunctionLike(actual)
                && expected instanceof Type.Named ne && ne.kind == Type.Kind.FUNCTION) {
            return;
        }
        if (actual instanceof Type.Named na && na.kind == Type.Kind.FUNCTION
                && expected instanceof Type.FnType) {
            return;
        }
        if (actual instanceof Type.Named na && expected instanceof Type.Named ne) {
            if (ne.kind == Type.Kind.INTERFACE && implementsInterface(na, ne.name)) {
                return;
            }
            if (na.kind == Type.Kind.JAVA_CLASS && ne == Type.JAVA_CLASS) {
                return;
            }
            if ((na.kind == Type.Kind.JAVA_OBJECT || na.kind == Type.Kind.EXCEPTION)
                    && ne == Type.JAVA_OBJECT) {
                return;
            }
            if (na.kind == ne.kind && na.name.equals(ne.name)
                    && na.args.size() == ne.args.size()) {
                for (int i = 0; i < na.args.size(); i++) {
                    try {
                        checkSubtype(na.args.get(i), ne.args.get(i), line, col, context);
                    } catch (RastaTypeException e) {
                        throw mismatchError(actual, expected, line, col, context);
                    }
                }
                return;
            }
            if (na.args.isEmpty() && ne.args.isEmpty()
                    && na.kind == Type.Kind.INT && ne.kind == Type.Kind.FLOAT) {
                return;
            }
            throw mismatchError(actual, expected, line, col, context);
        }
        if (actual instanceof Type.Param pa && expected instanceof Type.Param pb) {
            if (pa == pb) {
                return;
            }
            throw mismatchError(actual, expected, line, col, context);
        }
        if (actual instanceof Type.UnitType && expected instanceof Type.UnitType) {
            return;
        }
        if (actual instanceof Type.TupleType ta && expected instanceof Type.TupleType tb) {
            if (ta.items.size() != tb.items.size()) {
                throw mismatchError(actual, expected, line, col, context);
            }
            for (int i = 0; i < ta.items.size(); i++) {
                checkSubtype(ta.items.get(i), tb.items.get(i), line, col, context);
            }
            return;
        }
        if (actual instanceof Type.FnType fa && expected instanceof Type.FnType fb) {
            if (fa.params.size() != fb.params.size()) {
                throw mismatchError(actual, expected, line, col, context);
            }
            for (int i = 0; i < fa.params.size(); i++) {
                checkSubtype(fb.params.get(i), fa.params.get(i), line, col, context);
            }
            checkSubtype(fa.result, fb.result, line, col, context);
            return;
        }
        if (actual instanceof Type.ErrType ea && expected instanceof Type.ErrType eb) {
            if (eb.payload == null || ea.payload == null) {
                return;
            }
            checkSubtype(ea.payload, eb.payload, line, col, context);
            return;
        }
        if (actual instanceof Type.RefType ra && expected instanceof Type.RefType rb) {
            checkSubtype(ra.inner, rb.inner, line, col, context);
            checkSubtype(rb.inner, ra.inner, line, col, context);
            return;
        }
        if (actual instanceof Type.Meta ma && expected instanceof Type.Meta mb) {
            if (ma.kind == mb.kind && sameTypeNoBind(ma.target, mb.target)) {
                return;
            }
            throw mismatchError(actual, expected, line, col, context);
        }
        if (actual instanceof Type.BuiltinType ba && expected instanceof Type.BuiltinType bb
                && ba.name.equals(bb.name)) {
            return;
        }
        if (actual instanceof Type.BoundBuiltinType ba && expected instanceof Type.BoundBuiltinType bb
                && ba.name.equals(bb.name)) {
            checkSubtype(ba.receiver, bb.receiver, line, col, context);
            return;
        }
        throw mismatchError(actual, expected, line, col, context);
    }

    private Type joinTypes(Type a, Type b) {
        a = simplify(a);
        b = simplify(b);
        if (sameTypeNoBind(a, b)) {
            return a;
        }
        if (a == Type.NEVER) {
            return b;
        }
        if (b == Type.NEVER) {
            return a;
        }
        if (a == Type.DYNAMIC || b == Type.DYNAMIC) {
            return Type.DYNAMIC;
        }
        List<Type> members = new ArrayList<>();
        addUniqueType(members, a);
        addUniqueType(members, b);
        return makeUnion(members);
    }

    private boolean eqCompatible(Type a, Type b) {
        a = simplify(a);
        b = simplify(b);
        if (sameTypeNoBind(a, b)) {
            return true;
        }
        if (a == Type.DYNAMIC || b == Type.DYNAMIC || a == Type.NEVER || b == Type.NEVER) {
            return true;
        }
        if (a instanceof Type.Var || b instanceof Type.Var) {
            return true;
        }
        if (a instanceof Type.UnionType || b instanceof Type.UnionType) {
            return true;
        }
        if ((isFunctionLike(a) && b instanceof Type.Named nb
                && nb.kind == Type.Kind.FUNCTION)
                || (isFunctionLike(b) && a instanceof Type.Named na
                && na.kind == Type.Kind.FUNCTION)) {
            return true;
        }
        if (a instanceof Type.Named na && b instanceof Type.Named nb) {
            if (na.kind != nb.kind || !na.name.equals(nb.name)
                    || na.args.size() != nb.args.size()) {
                return false;
            }
            for (int i = 0; i < na.args.size(); i++) {
                if (!eqCompatible(na.args.get(i), nb.args.get(i))) {
                    return false;
                }
            }
            if (na.kind == Type.Kind.ENUM || nb.kind == Type.Kind.ENUM) {
                return true;
            }
            boolean aNum = na.kind == Type.Kind.INT || na.kind == Type.Kind.FLOAT;
            boolean bNum = nb.kind == Type.Kind.INT || nb.kind == Type.Kind.FLOAT;
            if (aNum && bNum) {
                return true;
            }
            return true;
        }
        if (a instanceof Type.TupleType ta && b instanceof Type.TupleType tb) {
            if (ta.items.size() != tb.items.size()) {
                return false;
            }
            for (int i = 0; i < ta.items.size(); i++) {
                if (!eqCompatible(ta.items.get(i), tb.items.get(i))) {
                    return false;
                }
            }
            return true;
        }
        if (a instanceof Type.ErrType ea && b instanceof Type.ErrType eb) {
            if (ea.payload == null || eb.payload == null) {
                return true;
            }
            return eqCompatible(ea.payload, eb.payload);
        }
        if (a instanceof Type.RefType && b instanceof Type.RefType) {
            return true;
        }
        if (a instanceof Type.UnitType && b instanceof Type.UnitType) {
            return true;
        }
        if (a instanceof Type.FnType || b instanceof Type.FnType) {
            return shapeCompatible(a, b);
        }
        return false;
    }

    // ------------------------------------------------------------------
    // Statements / expressions
    // ------------------------------------------------------------------

    private Type checkStatement(ExprNode rawStatement, Env scope, FunctionContext ctx) {
        ExprNode statement = unwrap(rawStatement);
        if (statement instanceof UseDeclNode) {
            return Type.UNIT;
        }
        if (statement instanceof VarDeclNode decl) {
            return checkVarDecl(decl, scope, ctx);
        }
        if (statement instanceof AssignNode assign) {
            return checkAssign(assign, scope, ctx);
        }
        if (statement instanceof FunctionDeclNode decl) {
            return checkFunctionStatement(decl, scope);
        }
        if (statement instanceof TraitDeclNode decl) {
            checkTraitDecl(decl, scope);
            return Type.UNIT;
        }
        if (statement instanceof GiveDeclNode decl) {
            checkGiveDecl(decl, scope);
            return Type.UNIT;
        }
        if (statement instanceof EnumDeclNode || statement instanceof StructDeclNode
                || statement instanceof UnionDeclNode) {
            return Type.UNIT;
        }
        return inferExpr(statement, scope, ctx);
    }

    private Type checkVarDecl(VarDeclNode decl, Env scope, FunctionContext ctx) {
        Type expected = null;
        if (decl.typeAnnotation() != null) {
            expected = resolveType(decl.typeAnnotation(), false);
        }
        Type initType = expected != null
                ? inferExprExpecting(decl.init(), expected, scope, ctx)
                : inferExpr(decl.init(), scope, ctx);
        Type bindingType;
        if (expected != null) {
            checkSubtype(initType, expected, decl.init().line(), decl.init().column(),
                    "type annotation on " + decl.name());
            bindingType = expected;
        } else {
            bindingType = initType;
        }
        Scheme scheme = decl.mutable()
                ? Scheme.mono(bindingType)
                : generalize(scope, bindingType);
        scope.define(decl.name(), new Binding(decl.name(), scheme, decl.mutable()));
        return Type.UNIT;
    }

    private Type checkAssign(AssignNode assign, Env scope, FunctionContext ctx) {
        Binding binding = scope.lookup(assign.name());
        if (binding == null) {
            throw error(assign, "assign to unbound: " + assign.name());
        }
        if (!binding.mutable) {
            throw error(assign, assign.name()
                    + " is immutable (let); use mut " + assign.name() + " = ... to allow reassignment");
        }
        Type bindingType = binding.widenedType != null
                ? simplify(binding.widenedType)
                : simplify(instantiate(binding.scheme));
        Type valueType = inferExprExpecting(assign.value(), bindingType, scope, ctx);
        checkSubtype(valueType, bindingType, assign.value().line(), assign.value().column(),
                "assignment to " + assign.name());
        if (binding.widenedType != null) {
            widenFlowOverrides(scope, assign.name(), bindingType);
        }
        return Type.UNIT;
    }

    private void widenFlowOverrides(Env scope, String name, Type widenedType) {
        Env current = scope;
        while (current != null) {
            Binding binding = current.bindings.get(name);
            if (binding == null) {
                current = current.parent;
                continue;
            }
            if (!binding.flowOverride) {
                return;
            }
            binding.scheme = Scheme.mono(widenedType);
            current = current.parent;
        }
    }

    private void checkTraitDecl(TraitDeclNode decl, Env scope) {
        TraitInfo info = traits.get(internalTraitName(decl.name()));
        if (info == null) {
            return;
        }
        for (TraitMethodInfo signature : info.methods.values()) {
            MethodDeclNode method = signature.node;
            if (method.body() == null) {
                continue;
            }
            Type.Var selfType = freshVar();
            selfType.rigid = true;
            selfType.label = "Self";
            selfType.constraints.add(TRAIT_PREFIX + info.name);
            Env methodEnv = new Env(scope);
            methodEnv.define(method.params()[0],
                    new Binding(method.params()[0], Scheme.mono(selfType), false));
            for (int i = 1; i < method.params().length; i++) {
                methodEnv.define(method.params()[i], new Binding(method.params()[i],
                        Scheme.mono(signature.tailParamTypes.get(i - 1)), false));
            }
            FunctionContext fctx = new FunctionContext(info.name + "." + signature.name,
                    signature.returnType, true);
            int savedLoopDepth = loopDepth;
            Type bodyType;
            loopDepth = 0;
            try {
                bodyType = checkBlock(method.body(), methodEnv, fctx);
            } finally {
                loopDepth = savedLoopDepth;
            }
            checkSubtype(bodyType, signature.returnType, method.body().line(),
                    method.body().column(), "method " + info.name + "." + signature.name);
        }
    }

    private void checkGiveDecl(GiveDeclNode decl, Env scope) {
        GiveInfo give = giveInfos.get(decl);
        if (give == null) {
            return;
        }
        for (MethodDeclNode method : decl.methods()) {
            TraitMethodInfo signature = give.trait.methods.get(method.name());
            Env methodEnv = new Env(scope);
            methodEnv.define(method.params()[0], new Binding(method.params()[0],
                    Scheme.mono(give.targetType), false));
            for (int i = 1; i < method.params().length; i++) {
                methodEnv.define(method.params()[i], new Binding(method.params()[i],
                        Scheme.mono(signature.tailParamTypes.get(i - 1)), false));
            }
            FunctionContext fctx = new FunctionContext(give.trait.name + "." + signature.name,
                    signature.returnType, true);
            int savedLoopDepth = loopDepth;
            Type bodyType;
            loopDepth = 0;
            try {
                bodyType = checkBlock(method.body(), methodEnv, fctx);
            } finally {
                loopDepth = savedLoopDepth;
            }
            checkSubtype(bodyType, signature.returnType, method.body().line(),
                    method.body().column(), "method " + give.trait.name + "." + signature.name
                            + " for " + give.targetName);
        }
    }

    private Type checkFunctionStatement(FunctionDeclNode decl, Env scope) {
        FunctionInfo info = functionInfos.get(decl);
        if (info == null) {
            info = buildFunctionInfo(decl);
            functionInfos.put(decl, info);
            Scheme scheme = info.declaredTypeVars.isEmpty()
                    ? Scheme.mono(info.fnType)
                    : new Scheme(info.declaredTypeVars, info.fnType);
            info.binding = new Binding(decl.name(), scheme, false);
        }
        scope.define(decl.name(), info.binding);
        if (!info.checked) {
            checkFunctionBody(info, scope);
            info.checked = true;
        }
        scope.bindings.remove(decl.name());
        Scheme scheme = generalize(scope, info.fnType);
        Binding generalized = new Binding(decl.name(), scheme, false);
        info.binding = generalized;
        scope.define(decl.name(), generalized);
        return Type.UNIT;
    }

    private void checkFunctionBody(FunctionInfo info, Env enclosing) {
        Env fnEnv = new Env(enclosing);
        fnEnv.define(info.name, new Binding(info.name, Scheme.mono(info.fnType), false));
        for (int i = 0; i < info.paramNames.length; i++) {
            String name = info.paramNames[i];
            Type type = info.paramTypes.get(i);
            fnEnv.define(name, new Binding(name, Scheme.mono(type), false));
        }
        FunctionContext fctx = new FunctionContext(info.name, info.returnType, info.annotatedReturn);
        int savedLoopDepth = loopDepth;
        Type bodyType;
        loopDepth = 0;
        try {
            bodyType = checkBlock(info.node.body(), fnEnv, fctx);
        } finally {
            loopDepth = savedLoopDepth;
        }
        finalizeReturnType(info.name, info.returnType, info.annotatedReturn, fctx.returnTypes,
                bodyType, info.node.body().line(), info.node.body().column());
    }

    private void finalizeReturnType(String name, Type declaredReturn, boolean annotated,
            List<Type> returnTypes, Type bodyType, int line, int col) {
        if (annotated) {
            checkSubtype(bodyType, declaredReturn, line, col, "fn " + name + " returns");
            return;
        }
        Type aggregated = Type.NEVER;
        for (Type returned : returnTypes) {
            aggregated = joinTypes(aggregated, returned);
        }
        aggregated = joinTypes(aggregated, bodyType);
        Type rt = simplify(declaredReturn);
        if (rt instanceof Type.Var v && v.instance == null) {
            if (aggregated == v) {
                return;
            }
            Type stripped = stripReturnVarFromUnion(aggregated, v);
            if (stripped != null) {
                unify(v, stripped, line, col, "fn " + name + " return");
                return;
            }
            unify(v, aggregated, line, col, "fn " + name + " return");
            return;
        }
        checkSubtype(aggregated, declaredReturn, line, col, "fn " + name + " returns");
    }

    private Type stripReturnVarFromUnion(Type body, Type.Var var) {
        if (!(body instanceof Type.UnionType union)) {
            return null;
        }
        List<Type> remaining = new ArrayList<>();
        boolean removed = false;
        for (Type member : union.members) {
            if (simplify(member) == var) {
                removed = true;
            } else {
                remaining.add(member);
            }
        }
        if (!removed) {
            return null;
        }
        if (remaining.isEmpty()) {
            return Type.NEVER;
        }
        return makeUnion(remaining);
    }

    private Type inferExprExpecting(ExprNode expr, Type expected, Env env, FunctionContext ctx) {
        expected = simplify(expected);
        if (expr instanceof BitsetLitNode literal && expected instanceof Type.BitsetType bitset) {
            return checkBitsetLiteral(literal, bitset, env, ctx);
        }
        return inferExpr(expr, env, ctx);
    }

    private Type checkBitsetLiteral(BitsetLitNode literal, Type.BitsetType expected,
            Env env, FunctionContext ctx) {
        ExprNode[] elements = literal.elements();
        if (expected == null) {
            if (elements.length == 0) {
                throw error(literal,
                        "bitset literal needs a type annotation or expected bitset type");
            }
            List<Type> elementTypes = new ArrayList<>();
            for (ExprNode element : elements) {
                elementTypes.add(simplify(inferExpr(element, env, ctx)));
            }
            Type first = simplify(elementTypes.get(0));
            if (!(first instanceof Type.Named named) || named.kind != Type.Kind.ENUM
                    || !named.args.isEmpty()) {
                throw error(literal,
                        "bitset literal needs a type annotation or expected bitset type: "
                                + "use bitset of 0..N or an enum domain");
            }
            EnumInfo info = enums.get(named.name);
            if (info == null) {
                throw error(literal, "unknown enum for bitset: " + named.name);
            }
            for (int i = 0; i < elements.length; i++) {
                checkSubtype(elementTypes.get(i), named, elements[i].line(),
                        elements[i].column(), "element " + (i + 1) + " of bitset literal");
            }
            int width = info.variants.size();
            literal.resolveEnumDomain(named.name, info.variants);
            return new Type.BitsetType(named, 0, width - 1, width);
        }
        if (expected.enumType != null) {
            EnumInfo info = enums.get(expected.enumType.name);
            List<String> variants = info == null ? List.of() : info.variants;
            for (int i = 0; i < elements.length; i++) {
                ExprNode element = elements[i];
                Type actual = inferExpr(element, env, ctx);
                checkSubtype(actual, expected.enumType, element.line(), element.column(),
                        "element " + (i + 1) + " of bitset literal");
            }
            literal.resolveEnumDomain(expected.enumType.name, variants);
            return expected;
        }
        for (int i = 0; i < elements.length; i++) {
            ExprNode element = elements[i];
            Type actual = inferExpr(element, env, ctx);
            checkSubtype(actual, Type.INT, element.line(), element.column(),
                    "element " + (i + 1) + " of bitset literal");
            if (element instanceof LiteralNode literalElement
                    && literalElement.value() instanceof Long value
                    && (value < expected.min || value > expected.max)) {
                throw error(element, "bitset element out of range: " + value
                        + " (want " + expected.min + ".." + expected.max + ")");
            }
        }
        literal.resolveRangeDomain(expected.min, expected.max);
        return expected;
    }

    private Type inferExpr(ExprNode expr, Env env, FunctionContext ctx) {
        if (expr instanceof BitsetLitNode literal) {
            return checkBitsetLiteral(literal, null, env, ctx);
        }
        if (expr instanceof LiteralNode literal) {
            Object value = literal.value();
            if (value instanceof Long) {
                return Type.INT;
            }
            if (value instanceof Double) {
                return Type.FLOAT;
            }
            if (value instanceof Boolean) {
                return Type.BOOL;
            }
            if (value instanceof String) {
                return Type.TEXT;
            }
            if (value instanceof RastaBytes) {
                return Type.BYTES;
            }
            if (value == RastaValues.UNIT) {
                return Type.UNIT;
            }
            return Type.DYNAMIC;
        }
        if (expr instanceof VarNode var) {
            Binding binding = env.lookup(var.name());
            if (binding == null) {
                throw error(var, "unbound: " + var.name() + "; declare it before use");
            }
            return simplify(instantiate(binding.scheme));
        }
        if (expr instanceof VarDeclNode decl) {
            return checkVarDecl(decl, env, ctx);
        }
        if (expr instanceof AssignNode assign) {
            return checkAssign(assign, env, ctx);
        }
        if (expr instanceof RefNode refNode) {
            Type inner = simplify(inferExpr(refNode.inner(), env, ctx));
            return new Type.RefType(inner);
        }
        if (expr instanceof UnaryNode unary) {
            Type operand = inferExpr(unary.operand(), env, ctx);
            return switch (unary.op()) {
                case "!" -> {
                    checkSubtype(operand, Type.BOOL, unary.operand().line(), unary.operand().column(),
                            "operand of !");
                    yield Type.BOOL;
                }
                case "-" -> unaryMinus(operand, unary);
                default -> throw error(unary, "unknown unary operator: " + unary.op());
            };
        }
        if (expr instanceof BinaryNode binary) {
            return inferBinary(binary, env, ctx);
        }
        if (expr instanceof CallNode call) {
            return inferCall(call, env, ctx);
        }
        if (expr instanceof FieldNode field) {
            return inferField(field, env, ctx);
        }
        if (expr instanceof TupleNode tuple) {
            List<Type> items = new ArrayList<>();
            for (ExprNode item : tuple.items()) {
                items.add(inferExpr(item, env, ctx));
            }
            return new Type.TupleType(items);
        }
        if (expr instanceof StructLitNode literal) {
            return inferStructLiteral(literal, env, ctx);
        }
        if (expr instanceof IfNode ifNode) {
            Cond cond = checkCondition(ifNode.cond(), env, ctx);
            Type thenType = checkBlock(ifNode.thenBranch(), cond.thenEnv, ctx);
            Type elseType;
            if (ifNode.elseBranch() == null) {
                elseType = Type.UNIT;
            } else if (ifNode.elseBranch() instanceof BlockNode elseBlock) {
                elseType = checkBlock(elseBlock, cond.elseEnv, ctx);
            } else {
                elseType = inferExpr(ifNode.elseBranch(), cond.elseEnv, ctx);
            }
            return joinTypes(thenType, elseType);
        }
        if (expr instanceof WhileNode whileNode) {
            checkCondition(whileNode.condition(), env, ctx);
            loopDepth++;
            try {
                checkBlock(whileNode.body(), env, ctx);
            } finally {
                loopDepth--;
            }
            return Type.UNIT;
        }
        if (expr instanceof ForNode forNode) {
            Type iterableType = inferExpr(forNode.iterable(), env, ctx);
            Type elementType = forElementType(iterableType, forNode);
            Env loopEnv = new Env(env);
            loopEnv.define(forNode.name(),
                    new Binding(forNode.name(), Scheme.mono(elementType), false));
            loopDepth++;
            try {
                checkBlock(forNode.body(), loopEnv, ctx);
            } finally {
                loopDepth--;
            }
            return Type.UNIT;
        }
        if (expr instanceof BreakNode breakNode) {
            if (loopDepth <= 0) {
                throw error(breakNode, "break outside loop");
            }
            return Type.NEVER;
        }
        if (expr instanceof ContinueNode continueNode) {
            if (loopDepth <= 0) {
                throw error(continueNode, "continue outside loop");
            }
            return Type.NEVER;
        }
        if (expr instanceof BlockNode block) {
            return checkBlock(block, env, ctx);
        }
        if (expr instanceof MatchNode match) {
            return inferMatch(match, env, ctx);
        }
        if (expr instanceof ReturnNode ret) {
            if (ctx == null) {
                throw error(ret, "return outside fn");
            }
            Type valueType = ctx.annotated
                    ? inferExprExpecting(ret.value(), ctx.returnType, env, ctx)
                    : inferExpr(ret.value(), env, ctx);
            if (ctx.annotated) {
                checkSubtype(valueType, ctx.returnType, ret.value().line(), ret.value().column(),
                        "return in fn " + ctx.name);
            } else {
                ctx.returnTypes.add(valueType);
            }
            return Type.NEVER;
        }
        if (expr instanceof LambdaNode lambda) {
            return inferLambda(lambda, env, ctx);
        }
        if (expr instanceof FunctionDeclNode decl) {
            return checkFunctionStatement(decl, env);
        }
        if (expr instanceof DreadNode dread) {
            int savedLoopDepth = loopDepth;
            loopDepth = 0;
            try {
                for (SpawnNode spawn : dread.spawns()) {
                    checkBlock(spawn.body(), env, ctx);
                }
            } finally {
                loopDepth = savedLoopDepth;
            }
            return Type.UNIT;
        }
        if (expr instanceof QuestionNode question) {
            return addRuntimeException(inferExpr(question.inner(), env, ctx));
        }
        if (expr instanceof TryNode tryNode) {
            if (ctx == null) {
                throw error(tryNode, "try outside fn");
            }
            return tryPropagation(inferExpr(tryNode.inner(), env, ctx), tryNode, ctx);
        }
        if (expr instanceof UnwrapNode unwrap) {
            return unwrapType(inferExpr(unwrap.inner(), env, ctx));
        }
        if (expr instanceof IsNode is) {
            inferExpr(is.expr(), env, ctx);
            resolveType(is.type(), true);
            return Type.BOOL;
        }
        if (expr instanceof EnumDeclNode || expr instanceof StructDeclNode
                || expr instanceof UnionDeclNode || expr instanceof TraitDeclNode
                || expr instanceof GiveDeclNode) {
            return Type.UNIT;
        }
        throw error(expr, "unsupported expression in type checker: "
                + expr.getClass().getSimpleName());
    }

    private Type.Named runtimeExceptionType() {
        return javaExceptionType(RuntimeException.class);
    }

    private void registerJavaClass(String name, Class<?> type) {
        javaClasses.putIfAbsent(name, type);
        javaClasses.putIfAbsent(type.getName(), type);
        String simple = type.getSimpleName();
        if (!simple.isEmpty()) {
            javaClasses.putIfAbsent(simple, type);
        }
    }

    private Class<?> discoverJavaClass(String name) {
        Class<?> cached = javaClasses.get(name);
        if (cached != null) {
            return cached;
        }
        if (name.equals("JavaClass") || name.equals("JavaObject")
                || name.equals("Foreign") || name.equals("ForeignFn")) {
            return null;
        }
        List<String> candidates = new ArrayList<>();
        if (name.contains(".")) {
            candidates.add(name);
        } else {
            candidates.add(name);
            if (looksExceptionType(name)) {
                candidates.add("java.lang." + name);
                candidates.add("java.io." + name);
                candidates.add("java.util." + name);
                candidates.add("java.nio.file." + name);
                candidates.add("java.lang.reflect." + name);
                candidates.add("java.util.concurrent." + name);
                candidates.add("java.net." + name);
            } else {
                candidates.add("java.lang." + name);
            }
        }
        for (String candidate : candidates) {
            try {
                Class<?> found = Class.forName(candidate, false, TypeChecker.class.getClassLoader());
                registerJavaClass(name, found);
                return found;
            } catch (Throwable ignored) {
                // Fall through to dynamic FFI when reflection metadata is unavailable.
            }
        }
        return null;
    }

    private Class<?> javaClassFor(Type.Named named) {
        return discoverJavaClass(named.name);
    }

    private Type.Named javaClassType(Class<?> type) {
        registerJavaClass(type.getName(), type);
        return new Type.Named(type.getName(), Type.Kind.JAVA_CLASS);
    }

    private Type.Named javaObjectType(Class<?> type) {
        registerJavaClass(type.getName(), type);
        return new Type.Named(type.getName(), Type.Kind.JAVA_OBJECT);
    }

    private Type.Named javaExceptionType(Class<?> type) {
        registerJavaClass(type.getName(), type);
        String simple = type.getSimpleName();
        String name = simple.isEmpty() ? type.getName() : simple;
        registerJavaClass(name, type);
        Type.Named existing = namedTypes.get(name);
        if (existing != null && existing.kind == Type.Kind.EXCEPTION
                && existing.args.isEmpty()) {
            return existing;
        }
        Type.Named created = new Type.Named(name, Type.Kind.EXCEPTION);
        namedTypes.put(name, created);
        return created;
    }

    private Type mapJavaType(Class<?> type) {
        if (type == void.class || type == Void.class) {
            return Type.UNIT;
        }
        if (type == boolean.class || type == Boolean.class) {
            return Type.BOOL;
        }
        if (type == byte.class || type == Byte.class
                || type == short.class || type == Short.class
                || type == int.class || type == Integer.class
                || type == long.class || type == Long.class) {
            return Type.INT;
        }
        if (type == float.class || type == Float.class
                || type == double.class || type == Double.class) {
            return Type.FLOAT;
        }
        if (type == char.class || type == Character.class
                || type == String.class || type == CharSequence.class) {
            return Type.TEXT;
        }
        return javaObjectType(type);
    }

    private Type javaClassMember(FieldNode field, Class<?> owner, String name) {
        if ("new".equals(name)) {
            Constructor<?>[] constructors = owner.getConstructors();
            if (constructors.length == 0) {
                throw error(field, "java: " + owner.getName()
                        + " has no public constructors");
            }
            return new Type.JavaCallableType(owner, name, List.of(), List.of(constructors),
                    true, true);
        }
        try {
            Field member = owner.getField(name);
            if (Modifier.isStatic(member.getModifiers())) {
                return mapJavaType(member.getType());
            }
        } catch (NoSuchFieldException | SecurityException ignored) {
            // Static method lookup below.
        }
        List<Method> methods = new ArrayList<>();
        for (Method method : owner.getMethods()) {
            if (method.getName().equals(name) && Modifier.isStatic(method.getModifiers())) {
                methods.add(method);
            }
        }
        if (!methods.isEmpty()) {
            return new Type.JavaCallableType(owner, name, methods, List.of(), true, false);
        }
        throw error(field, "java: " + owner.getName() + " has no member ." + name);
    }

    private Type javaObjectMember(FieldNode field, Class<?> owner, String name) {
        try {
            Field member = owner.getField(name);
            return mapJavaType(member.getType());
        } catch (NoSuchFieldException | SecurityException ignored) {
            // Method lookup below.
        }
        List<Method> methods = new ArrayList<>();
        for (Method method : owner.getMethods()) {
            if (method.getName().equals(name) && !Modifier.isStatic(method.getModifiers())) {
                methods.add(method);
            }
        }
        if (!methods.isEmpty()) {
            return new Type.JavaCallableType(owner, name, methods, List.of(), false, false);
        }
        throw error(field, "java: " + owner.getName() + " has no member ." + name);
    }

    private int javaBoxedCost(Object probe, Class<?> target) {
        if (probe instanceof Long) {
            if (target == long.class || target == Long.class) {
                return 0;
            }
            if (target == int.class || target == Integer.class) {
                return 1;
            }
            if (target == short.class || target == Short.class) {
                return 2;
            }
            if (target == byte.class || target == Byte.class) {
                return 3;
            }
            if (target == double.class || target == Double.class) {
                return 3;
            }
            if (target == float.class || target == Float.class) {
                return 4;
            }
            if (target == Object.class) {
                return 2;
            }
            return !target.isPrimitive() && target.isInstance(probe) ? 1 : Integer.MAX_VALUE;
        }
        if (probe instanceof Double) {
            if (target == double.class || target == Double.class) {
                return 0;
            }
            if (target == float.class || target == Float.class) {
                return 1;
            }
            if (target == Object.class) {
                return 2;
            }
            return !target.isPrimitive() && target.isInstance(probe) ? 1 : Integer.MAX_VALUE;
        }
        if (probe instanceof Boolean) {
            if (target == boolean.class || target == Boolean.class) {
                return 0;
            }
            if (target == Object.class) {
                return 2;
            }
            return !target.isPrimitive() && target.isInstance(probe) ? 1 : Integer.MAX_VALUE;
        }
        if (probe instanceof String) {
            if (target == String.class) {
                return 0;
            }
            if (target == CharSequence.class) {
                return 1;
            }
            if (target == Object.class) {
                return 2;
            }
            return !target.isPrimitive() && target.isInstance(probe) ? 1 : Integer.MAX_VALUE;
        }
        return Integer.MAX_VALUE;
    }

    private int javaConversionCost(Type argType, Class<?> target) {
        Type type = simplify(argType);
        if (type == Type.DYNAMIC || type == Type.NEVER || type instanceof Type.Var) {
            return 20;
        }
        if (type instanceof Type.UnionType union) {
            int worst = 0;
            for (Type member : union.members) {
                int cost = javaConversionCost(member, target);
                if (cost == Integer.MAX_VALUE) {
                    return Integer.MAX_VALUE;
                }
                worst = Math.max(worst, cost);
            }
            return worst;
        }
        if (type instanceof Type.UnitType) {
            return target.isPrimitive() ? Integer.MAX_VALUE : 5;
        }
        if (!(type instanceof Type.Named named)) {
            return Integer.MAX_VALUE;
        }
        switch (named.kind) {
            case INT:
                return javaBoxedCost(Long.valueOf(0L), target);
            case FLOAT:
                return javaBoxedCost(Double.valueOf(0.0), target);
            case BOOL:
                return javaBoxedCost(Boolean.FALSE, target);
            case TEXT:
                return javaBoxedCost("", target);
            case JAVA_OBJECT:
            case EXCEPTION: {
                Class<?> actual = javaClassFor(named);
                if (actual != null) {
                    if (target == Object.class) {
                        return 2;
                    }
                    return !target.isPrimitive() && target.isAssignableFrom(actual)
                            ? 0 : Integer.MAX_VALUE;
                }
                return target.isPrimitive() ? Integer.MAX_VALUE : 4;
            }
            case JAVA_CLASS: {
                if (target == Class.class) {
                    return 0;
                }
                if (!target.isPrimitive() && target.isAssignableFrom(Class.class)) {
                    return 1;
                }
                return target == Object.class ? 2 : Integer.MAX_VALUE;
            }
            default:
                return Integer.MAX_VALUE;
        }
    }

    private int javaConversionCosts(List<Type> argTypes, Class<?>[] parameterTypes) {
        if (argTypes.size() != parameterTypes.length) {
            return Integer.MAX_VALUE;
        }
        int total = 0;
        for (int i = 0; i < parameterTypes.length; i++) {
            int cost = javaConversionCost(argTypes.get(i), parameterTypes[i]);
            if (cost == Integer.MAX_VALUE) {
                return Integer.MAX_VALUE;
            }
            total += cost;
        }
        return total;
    }

    private Type javaCallResult(Type successType, Class<?>[] declaredExceptions) {
        List<Type> errors = new ArrayList<>();
        for (Class<?> exception : declaredExceptions) {
            if (RuntimeException.class.isAssignableFrom(exception)
                    || Error.class.isAssignableFrom(exception)) {
                continue;
            }
            Type.Named errorType = javaExceptionType(exception);
            addUniqueType(errors, errorType);
        }
        if (errors.isEmpty()) {
            return successType;
        }
        return makeUnion(List.of(successType,
                new Type.ErrType(makeUnion(errors))));
    }

    private Type checkJavaCallable(Type.JavaCallableType callable, List<Type> argTypes,
            CallNode call) {
        if (callable.constructor) {
            Constructor<?> best = null;
            int bestCost = Integer.MAX_VALUE;
            for (Constructor<?> candidate : callable.constructors) {
                int cost = javaConversionCosts(argTypes, candidate.getParameterTypes());
                if (cost < bestCost) {
                    bestCost = cost;
                    best = candidate;
                }
            }
            if (best == null) {
                throw error(call, "java: no matching constructor for " + callable.owner.getName()
                        + " with " + argTypes.size() + " args");
            }
            return javaCallResult(javaObjectType(callable.owner),
                    best.getExceptionTypes());
        }
        Method best = null;
        int bestCost = Integer.MAX_VALUE;
        for (Method candidate : callable.methods) {
            int cost = javaConversionCosts(argTypes, candidate.getParameterTypes());
            if (cost < bestCost) {
                bestCost = cost;
                best = candidate;
            }
        }
        if (best == null) {
            throw error(call, "java: no matching method " + callable.owner.getName() + "."
                    + callable.name + " with " + argTypes.size() + " args");
        }
        return javaCallResult(mapJavaType(best.getReturnType()), best.getExceptionTypes());
    }

    private Type addRuntimeException(Type inner) {
        inner = simplify(inner);
        if (inner == Type.DYNAMIC || inner == Type.NEVER) {
            return inner;
        }
        Type.Named runtimeType = runtimeExceptionType();
        if (inner instanceof Type.ErrType err) {
            if (err.payload == null) {
                return err;
            }
            return new Type.ErrType(makeUnion(List.of(err.payload, runtimeType)));
        }
        if (inner instanceof Type.UnionType union) {
            List<Type> remaining = new ArrayList<>();
            List<Type> payloads = new ArrayList<>();
            boolean wildcard = false;
            for (Type member : union.members) {
                Type simplified = simplify(member);
                if (simplified instanceof Type.ErrType err) {
                    if (err.payload == null) {
                        wildcard = true;
                    } else {
                        payloads.add(err.payload);
                    }
                } else {
                    addUniqueType(remaining, simplified);
                }
            }
            if (wildcard) {
                return union;
            }
            payloads.add(runtimeType);
            addUniqueType(remaining, new Type.ErrType(makeUnion(payloads)));
            return makeUnion(remaining);
        }
        return makeUnion(List.of(inner, new Type.ErrType(runtimeType)));
    }

    private Type tryPropagation(Type inner, TryNode node, FunctionContext ctx) {
        inner = simplify(inner);
        if (inner == Type.DYNAMIC || inner == Type.NEVER) {
            return inner;
        }
        List<Type> remaining = new ArrayList<>();
        List<Type> payloads = new ArrayList<>();
        boolean wildcard = false;
        boolean foundError = false;
        if (inner instanceof Type.ErrType err) {
            foundError = true;
            if (err.payload == null) {
                wildcard = true;
            } else {
                payloads.add(err.payload);
            }
        } else if (inner instanceof Type.UnionType union) {
            for (Type member : union.members) {
                Type simplified = simplify(member);
                if (simplified instanceof Type.ErrType err) {
                    foundError = true;
                    if (err.payload == null) {
                        wildcard = true;
                    } else {
                        payloads.add(err.payload);
                    }
                } else {
                    addUniqueType(remaining, simplified);
                }
            }
        }
        if (!foundError) {
            throw error(node, "try needs an expression with an Err alternative, got "
                    + format(inner));
        }
        Type errorType = wildcard
                ? Type.ERR_ANY
                : new Type.ErrType(payloads.isEmpty() ? Type.DYNAMIC : makeUnion(payloads));
        if (ctx.annotated) {
            checkSubtype(errorType, ctx.returnType, node.line(), node.column(),
                    "try in fn " + ctx.name);
        } else {
            ctx.returnTypes.add(errorType);
        }
        return makeUnion(remaining);
    }

    private Type unwrapType(Type type) {
        type = simplify(type);
        if (type == Type.DYNAMIC || type == Type.NEVER || type instanceof Type.Var) {
            return type;
        }
        if (type instanceof Type.ErrType) {
            return Type.NEVER;
        }
        if (type instanceof Type.UnionType union) {
            List<Type> remaining = new ArrayList<>();
            boolean removed = false;
            for (Type member : union.members) {
                if (member instanceof Type.ErrType) {
                    removed = true;
                } else {
                    remaining.add(member);
                }
            }
            if (!removed) {
                return union;
            }
            if (remaining.isEmpty()) {
                return Type.NEVER;
            }
            return makeUnion(remaining);
        }
        return type;
    }

    private Type unaryMinus(Type operand, UnaryNode node) {
        operand = simplify(operand);
        if (operand == Type.DYNAMIC || operand == Type.NEVER) {
            return operand;
        }
        if (operand instanceof Type.Var) {
            addConstraint(operand, Type.NUMERIC, node.line(), node.column(), "unary -");
            return operand;
        }
        if (isNumericType(operand)) {
            return operand instanceof Type.UnionType ? numericResultType(operand) : operand;
        }
        throw error(node, "-: want a number, got " + format(operand));
    }

    private Type inferLambda(LambdaNode lambda, Env env, FunctionContext ctx) {
        List<Type> paramTypes = new ArrayList<>();
        TypeSyntax[] annotations = lambda.paramTypes();
        for (int i = 0; i < lambda.params().length; i++) {
            TypeSyntax annotation = annotations == null ? null : annotations[i];
            paramTypes.add(annotation == null ? freshVar() : resolveType(annotation, false));
        }
        Type returnType = lambda.returnType() == null
                ? freshVar() : resolveType(lambda.returnType(), false);
        Env lambdaEnv = new Env(env);
        for (int i = 0; i < lambda.params().length; i++) {
            String name = lambda.params()[i];
            lambdaEnv.define(name, new Binding(name, Scheme.mono(paramTypes.get(i)), false));
        }
        boolean annotated = lambda.returnType() != null;
        FunctionContext fctx = new FunctionContext("lambda", returnType, annotated);
        int savedLoopDepth = loopDepth;
        Type bodyType;
        loopDepth = 0;
        try {
            bodyType = checkBlock(lambda.body(), lambdaEnv, fctx);
        } finally {
            loopDepth = savedLoopDepth;
        }
        finalizeReturnType("lambda", returnType, annotated, fctx.returnTypes, bodyType,
                lambda.body().line(), lambda.body().column());
        return new Type.FnType(paramTypes, returnType);
    }

    private boolean isNumericType(Type type) {
        type = simplify(type);
        if (type instanceof Type.Named named) {
            return named.kind == Type.Kind.INT || named.kind == Type.Kind.FLOAT;
        }
        if (type instanceof Type.UnionType union) {
            for (Type member : union.members) {
                if (!isNumericType(member)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private Type numericResultType(Type type) {
        type = simplify(type);
        if (type instanceof Type.Var) {
            return type;
        }
        if (type instanceof Type.UnionType union) {
            for (Type member : union.members) {
                Type resolved = simplify(member);
                if (resolved instanceof Type.Named named && named.kind == Type.Kind.FLOAT) {
                    return Type.FLOAT;
                }
            }
            return Type.INT;
        }
        return type;
    }

    private Type numericOp(String op, Type left, Type right, ExprNode node) {
        left = simplify(left);
        right = simplify(right);
        if (left == Type.NEVER || right == Type.NEVER) {
            return Type.NEVER;
        }
        if (left instanceof Type.Var lv) {
            if (right instanceof Type.Var rv) {
                addConstraint(lv, Type.NUMERIC, node.line(), node.column(), op);
                addConstraint(rv, Type.NUMERIC, node.line(), node.column(), op);
                unify(lv, rv, node.line(), node.column(), op);
                return simplify(lv);
            }
            if (!isNumericType(right)) {
                throw error(node, op + ": want numbers, got " + format(left) + " and " + format(right));
            }
            addConstraint(lv, Type.NUMERIC, node.line(), node.column(), op);
            unify(lv, right, node.line(), node.column(), op);
            return numericResultType(right);
        }
        if (right instanceof Type.Var rv) {
            if (!isNumericType(left)) {
                throw error(node, op + ": want numbers, got " + format(left) + " and " + format(right));
            }
            addConstraint(rv, Type.NUMERIC, node.line(), node.column(), op);
            unify(rv, left, node.line(), node.column(), op);
            return numericResultType(left);
        }
        if (!isNumericType(left) || !isNumericType(right)) {
            throw error(node, op + ": want numbers, got " + format(left) + " and " + format(right));
        }
        boolean hasFloat = hasFloatMember(left) || hasFloatMember(right);
        return hasFloat ? Type.FLOAT : Type.INT;
    }

    private boolean hasFloatMember(Type type) {
        type = simplify(type);
        if (type instanceof Type.Named named) {
            return named.kind == Type.Kind.FLOAT;
        }
        if (type instanceof Type.UnionType union) {
            for (Type member : union.members) {
                if (hasFloatMember(member)) {
                    return true;
                }
            }
        }
        return false;
    }

    private Type inferBinary(BinaryNode binary, Env env, FunctionContext ctx) {
        String op = binary.op();
        ExprNode leftNode = binary.left();
        ExprNode rightNode = binary.right();
        Type left;
        Type right;
        if (rightNode instanceof BitsetLitNode && !(leftNode instanceof BitsetLitNode)) {
            left = simplify(inferExpr(leftNode, env, ctx));
            right = simplify(left instanceof Type.BitsetType bitset
                    ? inferExprExpecting(rightNode, bitset, env, ctx)
                    : inferExpr(rightNode, env, ctx));
        } else if (leftNode instanceof BitsetLitNode
                && !(rightNode instanceof BitsetLitNode)) {
            right = simplify(inferExpr(rightNode, env, ctx));
            left = simplify(right instanceof Type.BitsetType bitset
                    ? inferExprExpecting(leftNode, bitset, env, ctx)
                    : inferExpr(leftNode, env, ctx));
        } else {
            left = simplify(inferExpr(leftNode, env, ctx));
            right = simplify(inferExpr(rightNode, env, ctx));
        }
        if (op.equals("|") || op.equals("&") || op.equals("-")) {
            if (left instanceof Type.BitsetType lb && right instanceof Type.BitsetType rb) {
                if (!sameTypeNoBind(lb, rb)) {
                    throw error(binary, op + ": bitset domains differ: " + format(lb)
                            + " and " + format(rb));
                }
                return lb;
            }
            if (left instanceof Type.BitsetType lb && right instanceof Type.Var rv) {
                unify(rv, lb, binary.line(), binary.column(), op);
                return lb;
            }
            if (right instanceof Type.BitsetType rb && left instanceof Type.Var lv) {
                unify(lv, rb, binary.line(), binary.column(), op);
                return rb;
            }
            if (left instanceof Type.BitsetType || right instanceof Type.BitsetType) {
                if (op.equals("|") || op.equals("&") || op.equals("-")) {
                    throw error(binary, op + ": want two bitsets of the same domain, got "
                            + format(left) + " and " + format(right));
                }
            }
        }
        return switch (op) {
            case "+" -> {
                if (left == Type.NEVER || right == Type.NEVER) {
                    yield Type.NEVER;
                }
                if (left == Type.BYTES && right == Type.BYTES) {
                    yield Type.BYTES;
                }
                if (left == Type.BYTES || right == Type.BYTES) {
                    throw error(binary, "+: want two Bytes or Text and a value, got "
                            + format(left) + " and " + format(right));
                }
                if (isText(left) || isText(right)) {
                    yield Type.TEXT;
                }
                if (left == Type.DYNAMIC || right == Type.DYNAMIC) {
                    yield Type.DYNAMIC;
                }
                yield numericOp("+", left, right, binary);
            }
            case "-", "*", "/", "%" -> {
                if (left == Type.NEVER || right == Type.NEVER) {
                    yield Type.NEVER;
                }
                if (left == Type.DYNAMIC || right == Type.DYNAMIC) {
                    yield Type.DYNAMIC;
                }
                yield numericOp(op, left, right, binary);
            }
            case "<", "<=", ">", ">=" -> {
                inferOrder(op, left, right, binary);
                yield Type.BOOL;
            }
            case "==", "!=" -> {
                inferEquality(op, left, right, binary);
                yield Type.BOOL;
            }
            case "|", "&" -> throw error(binary, op
                    + ": want two bitsets of the same domain, got " + format(left)
                    + " and " + format(right));
            case "in" -> {
                if (right instanceof Type.BitsetType bitset) {
                    Type elementType = bitset.enumType != null ? bitset.enumType : Type.INT;
                    checkSubtype(left, elementType, binary.left().line(),
                            binary.left().column(), "left operand of in");
                    yield Type.BOOL;
                }
                if (right == Type.DYNAMIC || right == Type.NEVER) {
                    yield Type.BOOL;
                }
                throw error(binary, "in: want a bitset on the right, got " + format(right));
            }
            case "&&", "||" -> {
                checkSubtype(left, Type.BOOL, binary.left().line(), binary.left().column(),
                        "left operand of " + op);
                checkSubtype(right, Type.BOOL, binary.right().line(), binary.right().column(),
                        "right operand of " + op);
                yield Type.BOOL;
            }
            default -> throw error(binary, "unknown operator: " + op);
        };
    }

    private boolean isText(Type type) {
        return type instanceof Type.Named named && named.kind == Type.Kind.TEXT;
    }

    private boolean isEnum(Type type) {
        type = simplify(type);
        if (type instanceof Type.Named named) {
            return named.kind == Type.Kind.ENUM;
        }
        if (type instanceof Type.UnionType union) {
            for (Type member : union.members) {
                if (!isEnum(member)) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private void inferOrder(String op, Type left, Type right, BinaryNode node) {
        left = simplify(left);
        right = simplify(right);
        if (left == Type.NEVER || right == Type.NEVER
                || left == Type.DYNAMIC || right == Type.DYNAMIC) {
            return;
        }
        if (left instanceof Type.Var lv) {
            if (right instanceof Type.Var rv) {
                addConstraint(lv, Type.NUMERIC, node.line(), node.column(), op);
                addConstraint(rv, Type.NUMERIC, node.line(), node.column(), op);
                unify(lv, rv, node.line(), node.column(), op);
                return;
            }
            if (isText(right)) {
                unify(lv, right, node.line(), node.column(), op);
                return;
            }
            if (isEnum(right)) {
                unify(lv, right, node.line(), node.column(), op);
                return;
            }
            if (isNumericType(right)) {
                addConstraint(lv, Type.NUMERIC, node.line(), node.column(), op);
                unify(lv, right, node.line(), node.column(), op);
                return;
            }
            throw error(node, op + ": want two numbers, Texts, or same-type enums, got "
                    + format(left) + " and " + format(right));
        }
        if (right instanceof Type.Var rv) {
            if (isText(left)) {
                unify(rv, left, node.line(), node.column(), op);
                return;
            }
            if (isEnum(left)) {
                unify(rv, left, node.line(), node.column(), op);
                return;
            }
            if (isNumericType(left)) {
                addConstraint(rv, Type.NUMERIC, node.line(), node.column(), op);
                unify(rv, left, node.line(), node.column(), op);
                return;
            }
            throw error(node, op + ": want two numbers, Texts, or same-type enums, got "
                    + format(left) + " and " + format(right));
        }
        if (isNumericType(left) && isNumericType(right)) {
            return;
        }
        if (isText(left) && isText(right)) {
            return;
        }
        if (isEnum(left) && isEnum(right)) {
            checkEnumPair(op, left, right, node);
            return;
        }
        throw error(node, op + ": want two numbers, Texts, or same-type enums, got "
                + format(left) + " and " + format(right));
    }

    private void checkEnumPair(String op, Type left, Type right, ExprNode node) {
        List<Type> leftMembers = enumMembers(left);
        List<Type> rightMembers = enumMembers(right);
        for (Type lm : leftMembers) {
            for (Type rm : rightMembers) {
                if (!sameTypeNoBind(lm, rm)) {
                    throw error(node, op + ": enum types differ: " + format(lm) + " and " + format(rm));
                }
            }
        }
    }

    private List<Type> enumMembers(Type type) {
        type = simplify(type);
        if (type instanceof Type.UnionType union) {
            return union.members;
        }
        return List.of(type);
    }

    private void inferEquality(String op, Type left, Type right, BinaryNode node) {
        left = simplify(left);
        right = simplify(right);
        if (left == Type.NEVER || right == Type.NEVER
                || left == Type.DYNAMIC || right == Type.DYNAMIC) {
            return;
        }
        if (left instanceof Type.Var lv) {
            if (right instanceof Type.Var rv && lv == rv) {
                return;
            }
            unify(lv, right, node.line(), node.column(), op);
            return;
        }
        if (right instanceof Type.Var rv) {
            unify(rv, left, node.line(), node.column(), op);
            return;
        }
        if (left instanceof Type.Named ln && right instanceof Type.Named rn) {
            if (ln.kind == Type.Kind.ENUM || rn.kind == Type.Kind.ENUM) {
                if (ln.kind != rn.kind) {
                    throw error(node, op + ": cannot compare enum " + format(left)
                            + " with " + format(right));
                }
                if (!ln.name.equals(rn.name)) {
                    throw error(node, op + ": enum types differ: " + format(left)
                            + " and " + format(right));
                }
                return;
            }
        }
        if (eqCompatible(left, right)) {
            return;
        }
        throw error(node, op + ": cannot compare " + format(left) + " with " + format(right));
    }

    // ------------------------------------------------------------------
    // Conditions and narrowing
    // ------------------------------------------------------------------

    private Cond checkCondition(ExprNode expr, Env env, FunctionContext ctx) {
        if (expr instanceof IsNode is) {
            inferExpr(is, env, ctx);
            if (is.expr() instanceof VarNode var) {
                Binding binding = env.lookup(var.name());
                if (binding != null) {
                    Type current = simplify(instantiate(binding.scheme));
                    Type widened = binding.widenedType != null
                            ? simplify(binding.widenedType) : current;
                    Type target = resolveType(is.type(), true);
                    Type thenType = narrowThen(current, is.type(), target);
                    Type elseType = narrowElse(current, is.type(), target);
                    Type widen = binding.mutable ? widened : null;
                    Env thenEnv = overrideType(env, var.name(), binding, thenType, widen);
                    Env elseEnv = overrideType(env, var.name(), binding, elseType, widen);
                    return new Cond(thenEnv, elseEnv);
                }
            }
            return new Cond(env, env);
        }
        if (expr instanceof UnaryNode unary && "!".equals(unary.op())
                && unary.operand() instanceof IsNode is) {
            Cond inner = checkCondition(is, env, ctx);
            return new Cond(inner.elseEnv, inner.thenEnv);
        }
        if (expr instanceof BinaryNode binary && "&&".equals(binary.op())) {
            Cond left = checkCondition(binary.left(), env, ctx);
            Cond right = checkCondition(binary.right(), left.thenEnv, ctx);
            return new Cond(right.thenEnv, env);
        }
        if (expr instanceof BinaryNode binary && "||".equals(binary.op())) {
            Cond left = checkCondition(binary.left(), env, ctx);
            Cond right = checkCondition(binary.right(), left.elseEnv, ctx);
            return new Cond(env, right.elseEnv);
        }
        Type type = inferExpr(expr, env, ctx);
        checkSubtype(type, Type.BOOL, expr.line(), expr.column(), "condition");
        return new Cond(env, env);
    }

    private Env overrideType(Env env, String name, Binding original, Type narrowed,
            Type widenedType) {
        Env branch = new Env(env);
        Binding overridden = new Binding(name, Scheme.mono(narrowed), original.mutable,
                true, widenedType);
        branch.define(name, overridden);
        return branch;
    }

    private boolean isErrSyntax(TypeSyntax syntax) {
        if (syntax instanceof TypeSyntax.Named named) {
            return named.name().equals("Err") && named.args().isEmpty();
        }
        return false;
    }

    private boolean matchesNarrow(Type member, TypeSyntax syntax, Type target) {
        member = simplify(member);
        if (isErrSyntax(syntax)) {
            return member instanceof Type.ErrType;
        }
        return isSubtype(member, target);
    }

    private Type narrowThen(Type current, TypeSyntax syntax, Type target) {
        current = simplify(current);
        if (current == Type.NEVER) {
            return Type.NEVER;
        }
        if (current instanceof Type.Var) {
            return isErrSyntax(syntax) ? Type.ERR_ANY : target;
        }
        if (current == Type.DYNAMIC) {
            return isErrSyntax(syntax) ? Type.ERR_ANY : target;
        }
        if (current instanceof Type.UnionType union) {
            List<Type> matching = new ArrayList<>();
            for (Type member : union.members) {
                if (matchesNarrow(member, syntax, target)) {
                    addUniqueType(matching, simplify(member));
                }
            }
            if (matching.isEmpty()) {
                return Type.NEVER;
            }
            return makeUnion(matching);
        }
        if (matchesNarrow(current, syntax, target)) {
            return current;
        }
        return Type.NEVER;
    }

    private Type narrowElse(Type current, TypeSyntax syntax, Type target) {
        current = simplify(current);
        if (current == Type.NEVER) {
            return Type.NEVER;
        }
        if (current instanceof Type.Var) {
            return current;
        }
        if (current == Type.DYNAMIC) {
            return Type.DYNAMIC;
        }
        if (current instanceof Type.UnionType union) {
            List<Type> remaining = new ArrayList<>();
            for (Type member : union.members) {
                if (!matchesNarrow(member, syntax, target)) {
                    addUniqueType(remaining, simplify(member));
                }
            }
            if (remaining.isEmpty()) {
                return Type.NEVER;
            }
            return makeUnion(remaining);
        }
        if (matchesNarrow(current, syntax, target)) {
            return Type.NEVER;
        }
        return current;
    }

    // ------------------------------------------------------------------
    // Calls, builtins, fields, struct literals
    // ------------------------------------------------------------------

    private String calleeLabel(ExprNode callee) {
        if (callee instanceof VarNode var) {
            return var.name();
        }
        if (callee instanceof FieldNode field) {
            if (field.base() instanceof VarNode base) {
                return base.name() + "." + field.field();
            }
            return field.field();
        }
        return "fn";
    }

    private Type inferCall(CallNode call, Env env, FunctionContext ctx) {
        Type calleeType = simplify(inferExpr(call.callee(), env, ctx));
        Type.FnType expectedFn = calleeType instanceof Type.FnType fn ? fn : null;
        ExprNode[] argNodes = call.args();
        List<Type> argTypes = new ArrayList<>();
        for (int i = 0; i < argNodes.length; i++) {
            ExprNode arg = argNodes[i];
            Type expectedArg = expectedFn != null && i < expectedFn.params.size()
                    ? simplify(expectedFn.params.get(i)) : null;
            argTypes.add(expectedArg != null
                    ? inferExprExpecting(arg, expectedArg, env, ctx)
                    : inferExpr(arg, env, ctx));
        }
        String label = calleeLabel(call.callee());
        return applyCallable(calleeType, argTypes, argNodes, call, label);
    }

    private Type applyCallable(Type calleeType, List<Type> argTypes, ExprNode[] argNodes,
            CallNode call, String label) {
        calleeType = simplify(calleeType);
        if (calleeType instanceof Type.BuiltinType builtin) {
            return checkBuiltin(builtin.name, null, argTypes, argNodes, call);
        }
        if (calleeType instanceof Type.BoundBuiltinType bound) {
            return checkBuiltin(bound.name, simplify(bound.receiver), argTypes, argNodes, call);
        }
        if (calleeType instanceof Type.JavaCallableType callable) {
            return checkJavaCallable(callable, argTypes, call);
        }
        if (calleeType == Type.DYNAMIC) {
            return Type.DYNAMIC;
        }
        if (calleeType == Type.NEVER) {
            return Type.NEVER;
        }
        if (calleeType instanceof Type.Var v && v.instance == null) {
            Type result = freshVar();
            Type.FnType fn = new Type.FnType(new ArrayList<>(argTypes), result);
            unify(v, fn, call.line(), call.column(), "call to " + label);
            return result;
        }
        if (calleeType instanceof Type.UnionType union) {
            List<Type> results = new ArrayList<>();
            for (Type member : union.members) {
                Type memberType = simplify(member);
                if (!(memberType instanceof Type.FnType) && !(memberType instanceof Type.Var)
                        && memberType != Type.DYNAMIC) {
                    throw error(call, label + " is not a fn: has type " + format(calleeType));
                }
                results.add(applyCallable(memberType, argTypes, argNodes, call, label));
            }
            return makeUnion(results);
        }
        if (calleeType instanceof Type.Named named && named.kind == Type.Kind.FUNCTION) {
            return Type.DYNAMIC;
        }
        if (calleeType instanceof Type.FnType fn) {
            if (fn.params.size() != argTypes.size()) {
                throw error(call, label + " wants " + fn.params.size() + " args, got "
                        + argTypes.size());
            }
            prebindNumericParams(fn, argTypes);
            for (int i = 0; i < fn.params.size(); i++) {
                ExprNode argNode = i < argNodes.length ? argNodes[i] : call;
                checkSubtype(argTypes.get(i), fn.params.get(i), argNode.line(), argNode.column(),
                        "argument " + (i + 1) + " of " + label);
            }
            return fn.result;
        }
        throw error(call, label + " is not a fn: has type " + format(calleeType));
    }

    private void prebindNumericParams(Type.FnType fn, List<Type> argTypes) {
        for (int i = 0; i < fn.params.size(); i++) {
            Type expected = simplify(fn.params.get(i));
            if (!(expected instanceof Type.Var v) || v.instance != null
                    || !v.hasConstraint(Type.NUMERIC)) {
                continue;
            }
            boolean anyFloat = false;
            boolean allNumeric = true;
            boolean sawDynamic = false;
            for (int j = i; j < fn.params.size(); j++) {
                if (simplify(fn.params.get(j)) != v) {
                    continue;
                }
                Type actual = simplify(argTypes.get(j));
                if (actual == Type.DYNAMIC || actual == Type.NEVER) {
                    sawDynamic = true;
                    continue;
                }
                if (actual instanceof Type.Var) {
                    allNumeric = false;
                    break;
                }
                if (!isNumericType(actual)) {
                    allNumeric = false;
                    break;
                }
                if (hasFloatMember(actual)) {
                    anyFloat = true;
                }
            }
            if (allNumeric && !sawDynamic) {
                bindVar(v, anyFloat ? Type.FLOAT : Type.INT, 1, 1, "numeric argument");
            }
        }
    }

    private Type checkBuiltin(String name, Type receiver, List<Type> argTypes, ExprNode[] argNodes,
            CallNode call) {
        boolean bound = receiver != null;
        List<Type> fullArgs = new ArrayList<>();
        if (bound) {
            fullArgs.add(receiver);
        }
        fullArgs.addAll(argTypes);
        int got = argTypes.size();
        switch (name) {
            case "print": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                return Type.UNIT;
            }
            case "panic": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.TEXT, pos[0], pos[1], "panic");
                return Type.NEVER;
            }
            case "Err": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                return new Type.ErrType(simplify(fullArgs.get(0)));
            }
            case "len": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                Type value = simplify(fullArgs.get(0));
                if (value == Type.DYNAMIC || value == Type.NEVER || value instanceof Type.Var) {
                    return Type.INT;
                }
                if (isText(value) || value instanceof Type.TupleType || value == Type.BYTES) {
                    return Type.INT;
                }
                if (value instanceof Type.UnionType union) {
                    for (Type member : union.members) {
                        Type simplified = simplify(member);
                        if (!isText(simplified) && !(simplified instanceof Type.TupleType)
                                && simplified != Type.BYTES && simplified != Type.DYNAMIC) {
                            throw error(call, "len: want Text or Tuple, got " + format(value));
                        }
                    }
                    return Type.INT;
                }
                throw error(call, "len: want Text or Tuple, got " + format(value));
            }
            case "ord": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                requireEnumValue("ord", simplify(fullArgs.get(0)), call);
                return Type.INT;
            }
            case "succ":
            case "pred": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                Type value = simplify(fullArgs.get(0));
                requireEnumValue(name, value, call);
                return value;
            }
            case "discriminant": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                Type value = simplify(fullArgs.get(0));
                if (value == Type.DYNAMIC || value == Type.NEVER) {
                    return Type.DYNAMIC;
                }
                if (value instanceof Type.Var v && v.instance == null) {
                    v.constraints.add(Type.UNION);
                    if (unionList.size() == 1) {
                        UnionInfo only = unionList.get(0);
                        unify(v, only.type, call.line(), call.column(), "discriminant");
                        return only.tagType;
                    }
                    return Type.DYNAMIC;
                }
                if (value instanceof Type.Named named && named.kind == Type.Kind.UNION) {
                    UnionInfo info = unions.get(named.name);
                    if (info != null) {
                        return info.tagType;
                    }
                }
                throw error(call, "discriminant: want union, got " + format(value));
            }
            case "reflect": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                return Type.REFLECTION;
            }
            case "javaClass": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.TEXT, pos[0], pos[1], "javaClass");
                if (argNodes != null && argNodes.length > 0
                        && argNodes[0] instanceof LiteralNode literal
                        && literal.value() instanceof String className) {
                    Class<?> type = discoverJavaClass(className);
                    if (type != null) {
                        return javaClassType(type);
                    }
                }
                return Type.JAVA_CLASS;
            }
            case "channel": {
                requireArity(name, 0 - (bound ? 1 : 0), got, call);
                return Type.CHANNEL;
            }
            case "atomic": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.INT, pos[0], pos[1], "atomic");
                return Type.ATOMIC;
            }
            case "readln": {
                requireArity(name, 0 - (bound ? 1 : 0), got, call);
                return makeUnion(List.of(Type.TEXT, Type.UNIT));
            }
            case "writeRaw":
            case "writeErr":
            case "writeErrLine": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                return Type.UNIT;
            }
            case "getenv": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.TEXT, pos[0], pos[1], "getenv");
                return makeUnion(List.of(Type.TEXT, Type.UNIT));
            }
            case "put":
            case "send": {
                requireArity(name, 1, got, call);
                requireChannel(name, receiver, call);
                return Type.UNIT;
            }
            case "take":
            case "recv": {
                requireArity(name, 0, got, call);
                requireChannel(name, receiver, call);
                return Type.DYNAMIC;
            }
            case "get": {
                requireArity(name, 0, got, call);
                requireAtomic(name, receiver, call);
                return Type.INT;
            }
            case "incrementAndGet": {
                requireArity(name, 0, got, call);
                requireAtomic(name, receiver, call);
                return Type.INT;
            }
            case "addAndGet": {
                requireArity(name, 1, got, call);
                requireAtomic(name, receiver, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(1), Type.INT, pos[0], pos[1], name);
                return Type.INT;
            }
            case "bytes": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.TEXT, pos[0], pos[1], "bytes");
                return Type.BYTES;
            }
            case "bytesFromHex": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.TEXT, pos[0], pos[1], "bytesFromHex");
                return makeUnion(List.of(Type.BYTES, new Type.ErrType(Type.TEXT)));
            }
            case "bytesBuilder": {
                requireArity(name, 0 - (bound ? 1 : 0), got, call);
                return Type.BYTES_BUILDER;
            }
            case "path": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.TEXT, pos[0], pos[1], "path");
                return Type.PATH;
            }
            case "cwdPath":
            case "homePath": {
                requireArity(name, 0 - (bound ? 1 : 0), got, call);
                return Type.PATH;
            }
            case "tempDir": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.TEXT, pos[0], pos[1], "tempDir");
                return makeUnion(List.of(Type.PATH, ioErrorType()));
            }
            case "tempFile": {
                requireArity(name, 2 - (bound ? 1 : 0), got, call);
                int[] p0 = argPos(argNodes, 0, call, bound);
                int[] p1 = argPos(argNodes, 1, call, bound);
                checkSubtype(fullArgs.get(0), Type.TEXT, p0[0], p0[1], "tempFile");
                checkSubtype(fullArgs.get(1), Type.TEXT, p1[0], p1[1], "tempFile");
                return makeUnion(List.of(Type.PATH, ioErrorType()));
            }
            case "command": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.TEXT, pos[0], pos[1], "command");
                return Type.COMMAND;
            }
            case "which": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.TEXT, pos[0], pos[1], "which");
                return makeUnion(List.of(Type.PATH, Type.UNIT));
            }
            case "scriptPath": {
                requireArity(name, 0 - (bound ? 1 : 0), got, call);
                return Type.PATH;
            }
            case "argCount": {
                requireArity(name, 0 - (bound ? 1 : 0), got, call);
                return Type.INT;
            }
            case "arg": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.INT, pos[0], pos[1], "arg");
                return Type.TEXT;
            }
            case "exit": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.INT, pos[0], pos[1], "exit");
                return Type.NEVER;
            }
            case "hashSha256Bytes": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.BYTES, pos[0], pos[1], "hashSha256Bytes");
                return Type.TEXT;
            }
            case "hashSha256Reader": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.READER, pos[0], pos[1], "hashSha256Reader");
                return makeUnion(List.of(Type.TEXT, ioErrorType()));
            }
            case "zipWriter": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.WRITER, pos[0], pos[1], "zipWriter");
                return Type.ZIP_WRITER;
            }
            case "zipOpen": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), makeUnion(List.of(Type.PATH, Type.TEXT)),
                        pos[0], pos[1], "zipOpen");
                return ioResult(Type.ZIP_READER);
            }
            case "zipOpenBytes": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.BYTES, pos[0], pos[1], "zipOpenBytes");
                return ioResult(Type.ZIP_READER);
            }
            case "deflateRaw": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.BYTES, pos[0], pos[1], "deflateRaw");
                return Type.BYTES;
            }
            case "inflateRaw": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.BYTES, pos[0], pos[1], "inflateRaw");
                return makeUnion(List.of(Type.BYTES, new Type.ErrType(Type.TEXT)));
            }
            case "crc32": {
                requireArity(name, 1 - (bound ? 1 : 0), got, call);
                int[] pos = argPos(argNodes, 0, call, bound);
                checkSubtype(fullArgs.get(0), Type.BYTES, pos[0], pos[1], "crc32");
                return Type.INT;
            }
            case "platformOs", "platformArch", "pathSeparator", "utcNow": {
                requireArity(name, 0 - (bound ? 1 : 0), got, call);
                return Type.TEXT;
            }
            case "formatFloat": {
                requireArity(name, 2 - (bound ? 1 : 0), got, call);
                int[] p0 = argPos(argNodes, 0, call, bound);
                int[] p1 = argPos(argNodes, 1, call, bound);
                Type value = simplify(fullArgs.get(0));
                if (value != Type.DYNAMIC && value != Type.NEVER
                        && !(value instanceof Type.Var) && !isNumericType(value)) {
                    throw error(call, "formatFloat: want Int or Float, got " + format(value));
                }
                checkSubtype(fullArgs.get(1), Type.INT, p1[0], p1[1], "formatFloat");
                return Type.TEXT;
            }
            default:
                throw error(call, "unknown builtin: " + name);
        }
    }

    private int[] argPos(ExprNode[] argNodes, int index, CallNode fallback, boolean bound) {
        if (argNodes != null && index < argNodes.length) {
            ExprNode node = argNodes[index];
            return new int[] {node.line(), node.column()};
        }
        return new int[] {fallback.line(), fallback.column()};
    }

    private void requireArity(String name, int want, int got, CallNode call) {
        if (want != got) {
            throw error(call, name + " wants " + want + " args, got " + got);
        }
    }

    private void requireChannel(String name, Type receiver, CallNode call) {
        receiver = simplify(receiver);
        if (receiver == Type.DYNAMIC || receiver == Type.NEVER) {
            return;
        }
        if (receiver instanceof Type.Var v && v.instance == null) {
            unify(v, Type.CHANNEL, call.line(), call.column(), name);
            return;
        }
        if (receiver instanceof Type.Named named && named.kind == Type.Kind.CHANNEL) {
            return;
        }
        throw error(call, name + ": want Channel, got " + format(receiver));
    }

    private void requireAtomic(String name, Type receiver, CallNode call) {
        receiver = simplify(receiver);
        if (receiver == Type.DYNAMIC || receiver == Type.NEVER) {
            return;
        }
        if (receiver instanceof Type.Var v && v.instance == null) {
            unify(v, Type.ATOMIC, call.line(), call.column(), name);
            return;
        }
        if (receiver instanceof Type.Named named && named.kind == Type.Kind.ATOMIC) {
            return;
        }
        throw error(call, name + ": want Atomic, got " + format(receiver));
    }

    private void requireEnumValue(String name, Type value, CallNode call) {
        if (value == Type.DYNAMIC || value == Type.NEVER) {
            return;
        }
        if (value instanceof Type.Var v && v.instance == null) {
            v.constraints.add(Type.ENUM);
            return;
        }
        if (isEnum(value)) {
            return;
        }
        throw error(call, name + ": want enum, got " + format(value));
    }

    private Type inferField(FieldNode field, Env env, FunctionContext ctx) {
        Type base = simplify(inferExpr(field.base(), env, ctx));
        String name = field.field();
        if (base == Type.NEVER) {
            return Type.NEVER;
        }
        if (base == Type.DYNAMIC) {
            if ("reflect".equals(name)) {
                return new Type.BoundBuiltinType("reflect", Type.DYNAMIC);
            }
            return Type.DYNAMIC;
        }
        if (base instanceof Type.Var v && v.instance == null) {
            if (hasTraitBounds(v)) {
                TraitMethodInfo traitMethod = constrainedTraitMethod(v, name, field);
                if (traitMethod != null) {
                    return traitMethodType(traitMethod);
                }
                throw error(field, "no trait method ." + name + " for " + format(v));
            }
            Type method = tryBoundMethod(field, env, base);
            if (method != null) {
                return method;
            }
            Type nativeMethod = tryNativeMethod(name, base, field);
            if (nativeMethod != null) {
                return nativeMethod;
            }
            if (isTupleIndex(name)) {
                int index = Integer.parseInt(name);
                List<Type> items = new ArrayList<>();
                for (int i = 0; i <= index; i++) {
                    items.add(freshVar());
                }
                Type.TupleType tuple = new Type.TupleType(items);
                unify(v, tuple, field.line(), field.column(), "tuple index ." + name);
                return items.get(index);
            }
            StructInfo unique = uniqueStructWithField(name);
            if (unique != null) {
                unify(v, unique.type, field.line(), field.column(), "field ." + name);
                return unique.fieldMap.get(name);
            }
            StructInfo anyStruct = structDeclaringField(name);
            if (anyStruct != null) {
                throw error(field, "cannot infer struct type for field ." + name
                        + "; annotate the value as a struct type");
            }
            // Unannotated values can come from dynamic FFI or reflection (for
            // example a clock handle passed into a helper). Keep method access
            // open on an otherwise unconstrained type variable.
            return Type.DYNAMIC;
        }
        if (base instanceof Type.Named named) {
            if (named.kind == Type.Kind.HOST) {
                Type hostMember = hostMemberType(named.name, name, field);
                if (hostMember != null) {
                    return hostMember;
                }
                TraitMethodInfo hostTrait = concreteTraitMethod(base, name, field);
                if (hostTrait != null) {
                    return traitMethodType(hostTrait);
                }
                Type method = tryBoundMethod(field, env, base);
                if (method != null) {
                    return method;
                }
                throw error(field, named.name + " has no field ." + name);
            }
            if (named.kind == Type.Kind.STRUCT) {
                StructInfo info = structs.get(named.name);
                if (info != null && info.fieldMap.containsKey(name)) {
                    Type fieldType = substituteParams(info.fieldMap.get(name),
                            paramMappingFor(named, info.typeParams));
                    return simplify(fieldType);
                }
                TraitMethodInfo traitMethod = concreteTraitMethod(base, name, field);
                if (traitMethod != null) {
                    return traitMethodType(traitMethod);
                }
                Type method = tryBoundMethod(field, env, base);
                if (method != null) {
                    return method;
                }
                throw error(field, "struct " + named.name + " has no field ." + name);
            }
            if (named.kind == Type.Kind.TEXT) {
                if ("length".equals(name)) {
                    return Type.INT;
                }
                if ("byteLength".equals(name)) {
                    return Type.INT;
                }
                switch (name) {
                    case "trim", "upper", "lower" -> {
                        return new Type.FnType(List.of(), Type.TEXT);
                    }
                    case "bytes" -> {
                        return new Type.FnType(List.of(), Type.BYTES);
                    }
                    case "contains", "startsWith", "endsWith" -> {
                        return new Type.FnType(List.of(Type.TEXT), Type.BOOL);
                    }
                    case "replace" -> {
                        return new Type.FnType(List.of(Type.TEXT, Type.TEXT), Type.TEXT);
                    }
                    case "substring" -> {
                        return new Type.FnType(List.of(Type.INT, Type.INT), Type.TEXT);
                    }
                    case "indexOf", "lastIndexOf" -> {
                        return new Type.FnType(List.of(Type.TEXT), Type.INT);
                    }
                    case "charAt" -> {
                        return new Type.FnType(List.of(Type.INT), Type.TEXT);
                    }
                    case "repeat" -> {
                        return new Type.FnType(List.of(Type.INT), Type.TEXT);
                    }
                    default -> {
                        // fall through to trait/bound methods
                    }
                }
                TraitMethodInfo traitMethod = concreteTraitMethod(base, name, field);
                if (traitMethod != null) {
                    return traitMethodType(traitMethod);
                }
                Type method = tryBoundMethod(field, env, base);
                if (method != null) {
                    return method;
                }
                throw error(field, "Text has no field ." + name);
            }
            if (named.kind == Type.Kind.ATOMIC) {
                Type nativeMethod = tryNativeMethod(name, base, field);
                if (nativeMethod != null) {
                    return nativeMethod;
                }
                TraitMethodInfo traitMethod = concreteTraitMethod(base, name, field);
                if (traitMethod != null) {
                    return traitMethodType(traitMethod);
                }
                Type method = tryBoundMethod(field, env, base);
                if (method != null) {
                    return method;
                }
                throw error(field, "Atomic has no field ." + name);
            }
            if (named.kind == Type.Kind.CHANNEL) {
                Type nativeMethod = tryNativeMethod(name, base, field);
                if (nativeMethod != null) {
                    return nativeMethod;
                }
                TraitMethodInfo traitMethod = concreteTraitMethod(base, name, field);
                if (traitMethod != null) {
                    return traitMethodType(traitMethod);
                }
                Type method = tryBoundMethod(field, env, base);
                if (method != null) {
                    return method;
                }
                throw error(field, "Channel has no field ." + name);
            }
            if (named.kind == Type.Kind.REFLECTION) {
                Type reflectionField = reflectionFieldType(name);
                if (reflectionField != null) {
                    return reflectionField;
                }
                TraitMethodInfo traitMethod = concreteTraitMethod(base, name, field);
                if (traitMethod != null) {
                    return traitMethodType(traitMethod);
                }
                Type method = tryBoundMethod(field, env, base);
                if (method != null) {
                    return method;
                }
                throw error(field, "Reflection has no field ." + name);
            }
            if (named.kind == Type.Kind.JAVA_CLASS
                    || named.kind == Type.Kind.JAVA_OBJECT
                    || named.kind == Type.Kind.EXCEPTION
                    || named.kind == Type.Kind.FOREIGN_FN) {
                if ("reflect".equals(name)) {
                    return new Type.BoundBuiltinType("reflect", base);
                }
                if (named.kind == Type.Kind.FOREIGN_FN) {
                    return Type.DYNAMIC;
                }
                Class<?> javaType = javaClassFor(named);
                if (javaType == null) {
                    return Type.DYNAMIC;
                }
                if (named.kind == Type.Kind.JAVA_CLASS) {
                    return javaClassMember(field, javaType, name);
                }
                return javaObjectMember(field, javaType, name);
            }
            if (named.kind == Type.Kind.INTERFACE) {
                TraitInfo info = traits.get(named.name);
                if (info != null) {
                    TraitMethodInfo methodInfo = info.methods.get(name);
                    if (methodInfo != null) {
                        return traitMethodType(methodInfo);
                    }
                }
                throw error(field, "interface " + named.name + " has no method ." + name);
            }
            TraitMethodInfo traitMethod = concreteTraitMethod(base, name, field);
            if (traitMethod != null) {
                return traitMethodType(traitMethod);
            }
            Type method = tryBoundMethod(field, env, base);
            if (method != null) {
                return method;
            }
            throw error(field, "no field ." + name + " on " + format(base));
        }
        if (base instanceof Type.TupleType tuple) {
            if (isTupleIndex(name)) {
                int index = Integer.parseInt(name);
                if (index >= 0 && index < tuple.items.size()) {
                    return tuple.items.get(index);
                }
                throw error(field, "tuple has no index ." + name
                        + " (size " + tuple.items.size() + ")");
            }
            TraitMethodInfo traitMethod = concreteTraitMethod(base, name, field);
            if (traitMethod != null) {
                return traitMethodType(traitMethod);
            }
            Type method = tryBoundMethod(field, env, base);
            if (method != null) {
                return method;
            }
            throw error(field, "tuple has no field ." + name
                    + " (size " + tuple.items.size() + ")");
        }
        if (base instanceof Type.RefType refType) {
            if ("get".equals(name)) {
                return new Type.FnType(List.of(), refType.inner);
            }
            if ("set".equals(name)) {
                return new Type.FnType(List.of(refType.inner), Type.UNIT);
            }
            Type method = tryBoundMethod(field, env, base);
            if (method != null) {
                return method;
            }
            throw error(field, "ref has no field ." + name);
        }
        if (base instanceof Type.ErrType err) {
            if ("value".equals(name)) {
                return err.payload == null ? Type.DYNAMIC : err.payload;
            }
            TraitMethodInfo traitMethod = concreteTraitMethod(base, name, field);
            if (traitMethod != null) {
                return traitMethodType(traitMethod);
            }
            Type method = tryBoundMethod(field, env, base);
            if (method != null) {
                return method;
            }
            throw error(field, "Err has no field ." + name);
        }
        if (base instanceof Type.Meta meta) {
            if (meta.kind == Type.Kind.UNION) {
                UnionInfo info = unions.get(meta.target.name);
                if (info != null) {
                    if ("Tag".equals(name)) {
                        return new Type.Meta(info.tagType, Type.Kind.ENUM);
                    }
                    if (info.payloadTypes.containsKey(name)) {
                        IdentityHashMap<Type.Param, Type> mapping =
                                freshParamMapping(info.typeParams);
                        Type resultType = simplify(substituteParams(info.type, mapping));
                        List<Type> payload = substituteParams(info.payloadTypes.get(name), mapping);
                        if (payload.isEmpty()) {
                            return resultType;
                        }
                        return new Type.FnType(payload, resultType);
                    }
                }
                Type method = tryBoundMethod(field, env, base);
                if (method != null) {
                    return method;
                }
                throw error(field, "union " + meta.target.name + " has no variant " + name);
            }
            if (meta.kind == Type.Kind.ENUM) {
                EnumInfo info = enums.get(meta.target.name);
                if (info != null && info.variants.contains(name)) {
                    return meta.target;
                }
                Type method = tryBoundMethod(field, env, base);
                if (method != null) {
                    return method;
                }
                throw error(field, "enum " + meta.target.name + " has no variant " + name);
            }
            if (meta.kind == Type.Kind.STRUCT) {
                Type method = tryBoundMethod(field, env, base);
                if (method != null) {
                    return method;
                }
                throw error(field, "struct type " + meta.target.name + " has no field ." + name);
            }
            Type method = tryBoundMethod(field, env, base);
            if (method != null) {
                return method;
            }
            throw error(field, "no field ." + name + " on type " + meta.target.name);
        }
        TraitMethodInfo traitMethod = concreteTraitMethod(base, name, field);
        if (traitMethod != null) {
            return traitMethodType(traitMethod);
        }
        Type method = tryBoundMethod(field, env, base);
        if (method != null) {
            return method;
        }
        throw error(field, "no field ." + name + " on " + format(base));
    }

    private boolean isTupleIndex(String name) {
        if (name.isEmpty()) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            if (!Character.isDigit(name.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private Type ioErrorType() {
        return new Type.ErrType(javaExceptionType(IOException.class));
    }

    private Type ioResult(Type value) {
        return makeUnion(List.of(value, ioErrorType()));
    }

    private Type pathArgType() {
        return makeUnion(List.of(Type.PATH, Type.TEXT));
    }

    private Type fn(Type result, Type... params) {
        return new Type.FnType(List.of(params), result);
    }

    private Type hostMemberType(String host, String field, FieldNode node) {
        Type io = ioErrorType();
        Type unitOrErr = makeUnion(List.of(Type.UNIT, io));
        Type bytesOrErr = makeUnion(List.of(Type.BYTES, io));
        Type textOrErr = makeUnion(List.of(Type.TEXT, io));
        Type intOrErr = makeUnion(List.of(Type.INT, io));
        Type pathOrErr = makeUnion(List.of(Type.PATH, io));
        Type pathMaybe = makeUnion(List.of(Type.PATH, Type.UNIT));
        Type textMaybe = makeUnion(List.of(Type.TEXT, Type.UNIT));
        Type paths = pathArgType();
        return switch (host) {
            case "Bytes" -> switch (field) {
                case "length" -> Type.INT;
                case "isEmpty" -> fn(Type.BOOL);
                case "get" -> fn(Type.INT, Type.INT);
                case "slice" -> fn(Type.BYTES, Type.INT, Type.INT);
                case "concat" -> fn(Type.BYTES, Type.BYTES);
                case "startsWith", "endsWith", "contains" -> fn(Type.BOOL, Type.BYTES);
                case "indexOf", "lastIndexOf" -> fn(Type.INT, Type.BYTES);
                case "toHex", "toTextLossy", "toString" -> fn(Type.TEXT);
                case "toText" -> fn(makeUnion(List.of(Type.TEXT, new Type.ErrType(Type.TEXT))));
                case "reader" -> fn(Type.READER);
                case "writeTo" -> fn(unitOrErr, Type.WRITER);
                case "readU16Le", "readU32Le", "readU64Le" -> fn(Type.INT, Type.INT);
                default -> null;
            };
            case "BytesBuilder" -> switch (field) {
                case "length" -> Type.INT;
                case "push" -> fn(Type.UNIT, Type.INT);
                case "extend", "write" -> fn(Type.UNIT, Type.BYTES);
                case "writeText" -> fn(Type.UNIT, Type.TEXT);
                case "writeU16Le", "writeU32Le", "writeU64Le" -> fn(Type.UNIT, Type.INT);
                case "build" -> fn(Type.BYTES);
                case "clear" -> fn(Type.UNIT);
                case "writer" -> fn(Type.WRITER);
                default -> null;
            };
            case "Path" -> switch (field) {
                case "text", "toString", "asPosix" -> fn(Type.TEXT);
                case "name", "stem", "extension" -> fn(textMaybe);
                case "parent" -> fn(pathMaybe);
                case "isAbsolute", "exists", "isFile", "isDirectory", "isExecutable" -> fn(Type.BOOL);
                case "expandUser" -> fn(Type.PATH);
                case "normalize", "absolute" -> fn(Type.PATH);
                case "real" -> fn(pathOrErr);
                case "join", "resolve" -> fn(Type.PATH, paths);
                case "relativeTo" -> fn(pathOrErr, paths);
                case "startsWith", "endsWith" -> fn(Type.BOOL, paths);
                case "size", "lastModified" -> fn(intOrErr);
                case "createDir", "createDirs", "remove", "removeTree" -> fn(unitOrErr);
                case "copyTo", "copyTree", "moveTo" -> fn(unitOrErr, paths);
                case "chmod" -> fn(unitOrErr, Type.INT);
                case "readBytes" -> fn(bytesOrErr);
                case "writeBytes", "appendBytes" -> fn(unitOrErr, Type.BYTES);
                case "readText" -> fn(textOrErr);
                case "writeText", "appendText" -> fn(unitOrErr, Type.TEXT);
                case "reader" -> fn(ioResult(Type.READER));
                case "writer", "appendWriter" -> fn(ioResult(Type.WRITER));
                case "list", "walk" -> fn(ioResult(Type.PATH_ITER));
                case "tempDir" -> fn(pathOrErr, Type.TEXT);
                case "tempFile" -> fn(pathOrErr, Type.TEXT, Type.TEXT);
                default -> null;
            };
            case "Reader" -> switch (field) {
                case "read", "readExact" -> fn(bytesOrErr, Type.INT);
                case "readAll" -> fn(bytesOrErr);
                case "readLine" -> fn(makeUnion(List.of(Type.TEXT, Type.UNIT, io)));
                case "close" -> fn(unitOrErr);
                case "copyTo" -> fn(intOrErr, Type.WRITER);
                default -> null;
            };
            case "Writer" -> switch (field) {
                case "write" -> fn(unitOrErr, Type.BYTES);
                case "writeByte" -> fn(unitOrErr, Type.INT);
                case "writeText" -> fn(unitOrErr, Type.TEXT);
                case "flush", "close" -> fn(unitOrErr);
                default -> null;
            };
            case "Command" -> switch (field) {
                case "arg" -> fn(Type.COMMAND, Type.TEXT);
                case "cwd" -> fn(Type.COMMAND, paths);
                case "env" -> fn(Type.COMMAND, Type.TEXT, Type.TEXT);
                case "envRemove" -> fn(Type.COMMAND, Type.TEXT);
                case "clearEnv" -> fn(Type.COMMAND);
                case "input" -> fn(Type.COMMAND, Type.BYTES);
                case "timeout" -> fn(Type.COMMAND, Type.INT);
                case "status" -> fn(intOrErr);
                case "output" -> fn(ioResult(Type.PROCESS_OUTPUT));
                case "spawn" -> fn(ioResult(Type.PROCESS));
                default -> null;
            };
            case "Process" -> switch (field) {
                case "stdin" -> Type.WRITER;
                case "stdout", "stderr" -> Type.READER;
                case "wait" -> fn(intOrErr);
                case "waitTimeout" -> fn(ioResult(Type.BOOL), Type.INT);
                case "exitCode" -> fn(makeUnion(List.of(Type.INT, Type.UNIT)));
                case "kill" -> fn(Type.UNIT);
                case "isAlive" -> fn(Type.BOOL);
                default -> null;
            };
            case "ProcessOutput" -> switch (field) {
                case "status" -> Type.INT;
                case "stdout", "stderr" -> Type.BYTES;
                default -> null;
            };
            case "PathIter" -> switch (field) {
                case "length" -> Type.INT;
                case "next" -> fn(makeUnion(List.of(Type.PATH, Type.UNIT)));
                default -> null;
            };
            case "ZipWriter" -> switch (field) {
                case "addBytes" -> fn(unitOrErr, Type.TEXT, Type.BYTES, Type.BOOL);
                case "addText" -> fn(unitOrErr, Type.TEXT, Type.TEXT, Type.BOOL);
                case "addFile" -> fn(unitOrErr, Type.TEXT, paths, Type.BOOL);
                case "addReader" -> fn(unitOrErr, Type.TEXT, Type.READER, Type.BOOL);
                case "finish" -> fn(unitOrErr);
                default -> null;
            };
            case "ZipReader" -> switch (field) {
                case "namesReader" -> fn(Type.READER);
                case "contains" -> fn(Type.BOOL, Type.TEXT);
                case "read" -> fn(bytesOrErr, Type.TEXT);
                case "extract" -> fn(unitOrErr, Type.TEXT, paths);
                case "extractTo" -> fn(intOrErr, paths);
                case "extractPrefix" -> fn(intOrErr, Type.TEXT, paths);
                case "close" -> fn(unitOrErr);
                default -> null;
            };
            default -> null;
        };
    }

    private Type tryNativeMethod(String name, Type receiver, FieldNode field) {
        Type simplified = simplify(receiver);
        if (simplified instanceof Type.Var v && v.instance == null) {
            switch (name) {
                case "put", "send", "take", "recv" -> {
                    unify(v, Type.CHANNEL, field.line(), field.column(), "method ." + name);
                    return new Type.BoundBuiltinType(name, Type.CHANNEL);
                }
                case "get", "incrementAndGet", "addAndGet" -> {
                    unify(v, Type.ATOMIC, field.line(), field.column(), "method ." + name);
                    return new Type.BoundBuiltinType(name, Type.ATOMIC);
                }
                default -> {
                    return null;
                }
            }
        }
        if (simplified instanceof Type.Named named) {
            if (named.kind == Type.Kind.CHANNEL
                    && (name.equals("put") || name.equals("send") || name.equals("take")
                            || name.equals("recv"))) {
                return new Type.BoundBuiltinType(name, simplified);
            }
            if (named.kind == Type.Kind.ATOMIC
                    && (name.equals("get") || name.equals("incrementAndGet")
                            || name.equals("addAndGet"))) {
                return new Type.BoundBuiltinType(name, simplified);
            }
        }
        return null;
    }

    private boolean hasTraitBounds(Type.Var var) {
        for (String constraint : var.constraints) {
            if (constraint.startsWith(TRAIT_PREFIX)) {
                return true;
            }
        }
        return false;
    }

    private TraitMethodInfo constrainedTraitMethod(Type.Var var, String methodName,
            ExprNode where) {
        TraitMethodInfo found = null;
        String foundTrait = null;
        for (String constraint : var.constraints) {
            if (!constraint.startsWith(TRAIT_PREFIX)) {
                continue;
            }
            String traitName = constraint.substring(TRAIT_PREFIX.length());
            TraitInfo trait = traits.get(traitName);
            if (trait == null) {
                continue;
            }
            TraitMethodInfo candidate = trait.methods.get(methodName);
            if (candidate == null) {
                continue;
            }
            if (found != null) {
                throw error(where, "ambiguous trait method ." + methodName + " for "
                        + format(var) + " from " + foundTrait + " and " + trait.name);
            }
            found = candidate;
            foundTrait = trait.name;
        }
        return found;
    }

    private Type traitMethodType(TraitMethodInfo method) {
        return new Type.FnType(method.tailParamTypes, method.returnType);
    }

    private TraitMethodInfo concreteTraitMethod(Type receiver, String methodName, ExprNode where) {
        receiver = simplify(receiver);
        if (receiver instanceof Type.UnionType union) {
            TraitMethodInfo found = null;
            for (Type member : union.members) {
                TraitMethodInfo candidate = concreteTraitMethod(member, methodName, where);
                if (candidate == null) {
                    return null;
                }
                if (found == null) {
                    found = candidate;
                } else if (!sameTypeNoBind(found.returnType, candidate.returnType)
                        || found.tailParamTypes.size() != candidate.tailParamTypes.size()) {
                    return null;
                } else {
                    for (int i = 0; i < found.tailParamTypes.size(); i++) {
                        if (!sameTypeNoBind(found.tailParamTypes.get(i),
                                candidate.tailParamTypes.get(i))) {
                            return null;
                        }
                    }
                }
            }
            return found;
        }
        if (!(receiver instanceof Type.Named named) || !named.args.isEmpty()) {
            return null;
        }
        Map<String, GiveInfo> byTrait = givesByType.get(named.name);
        if (byTrait == null) {
            return null;
        }
        TraitMethodInfo found = null;
        String foundTrait = null;
        for (GiveInfo give : byTrait.values()) {
            TraitMethodInfo candidate = give.trait.methods.get(methodName);
            if (candidate == null) {
                continue;
            }
            if (found != null) {
                throw error(where, "ambiguous trait method ." + methodName + " for "
                        + format(named) + " from " + foundTrait + " and " + give.trait.name);
            }
            found = candidate;
            foundTrait = give.trait.name;
        }
        return found;
    }

    private Type tryBoundMethod(FieldNode field, Env env, Type receiver) {
        Binding binding = env.lookup(field.field());
        if (binding == null) {
            return null;
        }
        Type methodType = simplify(instantiate(binding.scheme));
        if (methodType instanceof Type.BuiltinType builtin) {
            return new Type.BoundBuiltinType(builtin.name, receiver);
        }
        if (methodType instanceof Type.FnType fn) {
            if (fn.params.isEmpty()) {
                return null;
            }
            checkSubtype(receiver, fn.params.get(0), field.line(), field.column(),
                    "receiver of ." + field.field());
            List<Type> rest = new ArrayList<>(fn.params.subList(1, fn.params.size()));
            return new Type.FnType(rest, fn.result);
        }
        return null;
    }

    private StructInfo uniqueStructWithField(String name) {
        StructInfo found = null;
        for (StructInfo info : structList) {
            if (info.fieldMap.containsKey(name)) {
                if (found != null) {
                    return null;
                }
                found = info;
            }
        }
        return found;
    }

    private StructInfo structDeclaringField(String name) {
        for (StructInfo info : structList) {
            if (info.fieldMap.containsKey(name)) {
                return info;
            }
        }
        return null;
    }

    private Type reflectionFieldType(String name) {
        return switch (name) {
            case "kind", "name" -> Type.TEXT;
            case "arity", "field_count", "variant_count" -> Type.INT;
            case "field_names", "field_types", "variant_names", "variant_arities", "variant_types" ->
                    Type.DYNAMIC;
            default -> null;
        };
    }

    private Type inferStructLiteral(StructLitNode literal, Env env, FunctionContext ctx) {
        Binding binding = env.lookup(literal.typeName());
        Type type = binding == null ? null : simplify(instantiate(binding.scheme));
        if (!(type instanceof Type.Meta meta) || meta.kind != Type.Kind.STRUCT) {
            String got = type == null ? "unbound name" : format(type);
            throw error(literal, literal.typeName() + " is not a struct: expected a struct type, got "
                    + got);
        }
        StructInfo info = structs.get(meta.target.name);
        if (info == null) {
            throw error(literal, literal.typeName() + " is not a struct");
        }
        IdentityHashMap<Type.Param, Type> mapping = freshParamMapping(info.typeParams);
        Type resultType = simplify(substituteParams(info.type, mapping));
        Set<String> provided = new HashSet<>();
        String[] names = literal.fieldNames();
        ExprNode[] values = literal.values();
        for (int i = 0; i < names.length; i++) {
            String fieldName = names[i];
            if (!info.fieldMap.containsKey(fieldName)) {
                throw error(values[i], "struct " + info.type.name + " has no field " + fieldName);
            }
            provided.add(fieldName);
            Type expected = substituteParams(info.fieldMap.get(fieldName), mapping);
            Type actual = inferExpr(values[i], env, ctx);
            checkSubtype(actual, expected, values[i].line(), values[i].column(),
                    "field " + fieldName + " of " + info.type.name);
        }
        List<String> missing = new ArrayList<>();
        for (String fieldName : info.fieldNames) {
            if (!provided.contains(fieldName)) {
                missing.add(fieldName);
            }
        }
        if (!missing.isEmpty()) {
            throw error(literal, "struct " + info.type.name + " misses fields: "
                    + String.join(", ", missing));
        }
        return simplify(resultType);
    }

    // ------------------------------------------------------------------
    // Pattern matching
    // ------------------------------------------------------------------

    private Type forElementType(Type iterable, ForNode node) {
        iterable = simplify(iterable);
        if (iterable == Type.NEVER || iterable == Type.DYNAMIC) {
            return iterable;
        }
        if (iterable instanceof Type.BitsetType bitset) {
            return bitset.enumType != null ? bitset.enumType : Type.INT;
        }
        if (iterable instanceof Type.TupleType tuple) {
            Type element = Type.NEVER;
            for (Type item : tuple.items) {
                element = joinTypes(element, item);
            }
            return element;
        }
        if (iterable instanceof Type.UnionType union) {
            Type element = Type.NEVER;
            for (Type member : union.members) {
                Type simplified = simplify(member);
                if (simplified instanceof Type.UnitType) {
                    throw error(node, "for cannot iterate unit in " + format(iterable));
                }
                element = joinTypes(element, forElementType(simplified, node));
            }
            return element;
        }
        TraitMethodInfo nextMethod = null;
        if (iterable instanceof Type.Var v && v.instance == null && hasTraitBounds(v)) {
            nextMethod = constrainedTraitMethod(v, "next", node);
        } else if (iterable instanceof Type.Named named) {
            if (named.kind == Type.Kind.INTERFACE) {
                TraitInfo info = traits.get(named.name);
                if (info != null) {
                    nextMethod = info.methods.get("next");
                }
            } else {
                nextMethod = concreteTraitMethod(iterable, "next", node);
            }
        }
        if (nextMethod != null) {
            return iteratorNextElement(nextMethod, node, iterable);
        }
        throw error(node, "for cannot iterate " + format(iterable)
                + ": expected a tuple or a next(self) method returning T | ()");
    }

    private Type iteratorNextElement(TraitMethodInfo method, ForNode node, Type iterable) {
        if (!method.tailParamTypes.isEmpty()) {
            throw error(node, "iterator next wants 0 params besides self, got "
                    + method.tailParamTypes.size());
        }
        Type result = simplify(method.returnType);
        if (result == Type.DYNAMIC) {
            return Type.DYNAMIC;
        }
        if (result instanceof Type.UnionType union) {
            boolean sawUnit = false;
            List<Type> values = new ArrayList<>();
            for (Type member : union.members) {
                Type simplified = simplify(member);
                if (simplified instanceof Type.UnitType) {
                    sawUnit = true;
                } else {
                    addUniqueType(values, simplified);
                }
            }
            if (!sawUnit) {
                throw error(node, "iterator next must return T | (), got " + format(result));
            }
            if (values.isEmpty()) {
                throw error(node, "iterator next must yield a value type, got " + format(result));
            }
            return makeUnion(values);
        }
        throw error(node, "iterator next must return T | (), got " + format(result));
    }

    private Type inferMatch(MatchNode match, Env env, FunctionContext ctx) {
        Type subject = simplify(inferExpr(match.subject(), env, ctx));
        Type remaining = subject;
        Type result = null;
        List<PatternCoverage.Pat> covers = new ArrayList<>();
        for (MatchArm arm : match.arms()) {
            Type armSubject = remaining;
            Env armEnv = new Env(env);
            Set<String> names = new HashSet<>();
            checkPattern(arm.pattern(), armSubject, env, armEnv, names);
            covers.add(coverPattern(arm.pattern(), env));
            Env bodyEnv = armEnv;
            if (arm.guard() != null) {
                Cond guard = checkCondition(arm.guard(), armEnv, ctx);
                bodyEnv = guard.thenEnv;
            }
            Type bodyType = inferExpr(arm.body(), bodyEnv, ctx);
            result = result == null ? bodyType : joinTypes(result, bodyType);
            if (arm.guard() == null) {
                remaining = subtractPattern(remaining, arm.pattern());
            }
        }
        checkMatchCoverage(match, simplify(subject), covers);
        return result == null ? Type.NEVER : result;
    }

    private void checkMatchCoverage(MatchNode match, Type subject, List<PatternCoverage.Pat> covers) {
        MatchArm[] arms = match.arms();
        boolean closed = isClosedCoverageType(subject);
        PatternCoverage coverage = new PatternCoverage(this::coverConstructors, this::format);
        List<PatternCoverage.Pat> unguarded = new ArrayList<>();
        boolean priorWildcard = false;
        for (int i = 0; i < arms.length; i++) {
            MatchArm arm = arms[i];
            PatternCoverage.Pat pattern = covers.get(i);
            if (priorWildcard) {
                throw error(arm.pattern(),
                        "unreachable match arm: earlier arm matches every value");
            }
            // Existing runtime-fallback API treats a wildcard after a single
            // Unit/Err arm as a harmless fallback; keep those arms usable.
            boolean legacyWildcard = pattern.kind == PatternCoverage.Pat.Kind.WILD
                    && (subject instanceof Type.UnitType || subject instanceof Type.ErrType);
            if (closed && !legacyWildcard && !coverage.useful(subject, unguarded, pattern)) {
                throw error(arm.pattern(),
                        "unreachable match arm: pattern is already covered by earlier arms");
            }
            if (arm.guard() == null) {
                unguarded.add(pattern);
                if (pattern.kind == PatternCoverage.Pat.Kind.WILD) {
                    priorWildcard = true;
                }
            }
        }
        if (closed) {
            List<String> missing = coverage.missingWitness(subject, unguarded);
            if (missing != null) {
                throw error(match, "non-exhaustive match: missing "
                        + String.join(", ", missing));
            }
        }
    }

    private boolean isClosedCoverageType(Type type) {
        type = simplify(type);
        if (type instanceof Type.UnitType || type instanceof Type.ErrType
                || type instanceof Type.TupleType || type instanceof Type.UnionType) {
            return true;
        }
        if (type instanceof Type.Named named) {
            return named.kind == Type.Kind.BOOL
                    || named.kind == Type.Kind.ENUM
                    || named.kind == Type.Kind.STRUCT
                    || named.kind == Type.Kind.UNION;
        }
        return false;
    }

    private List<PatternCoverage.Ctor> coverConstructors(Type type) {
        type = simplify(type);
        if (type instanceof Type.Named named) {
            switch (named.kind) {
                case BOOL:
                    return List.of(
                            new PatternCoverage.Ctor(null, Boolean.FALSE, List.of(), null, "false"),
                            new PatternCoverage.Ctor(null, Boolean.TRUE, List.of(), null, "true"));
                case ENUM: {
                    EnumInfo info = enums.get(named.name);
                    if (info == null) {
                        return null;
                    }
                    List<PatternCoverage.Ctor> result = new ArrayList<>();
                    for (String variant : info.variants) {
                        result.add(new PatternCoverage.Ctor(
                                "enum:" + named.name + ":" + variant, null, List.of(), null,
                                named.name + "." + variant));
                    }
                    return result;
                }
                case UNION: {
                    UnionInfo info = unions.get(named.name);
                    if (info == null) {
                        return null;
                    }
                    IdentityHashMap<Type.Param, Type> mapping =
                            paramMappingFor(named, info.typeParams);
                    List<PatternCoverage.Ctor> result = new ArrayList<>();
                    for (String variant : info.variants) {
                        List<Type> payload = info.payloadTypes.get(variant);
                        List<Type> payloadTypes = new ArrayList<>();
                        if (payload != null) {
                            for (Type item : payload) {
                                payloadTypes.add(simplify(substituteParams(item, mapping)));
                            }
                        }
                        result.add(new PatternCoverage.Ctor(
                                "union:" + named.name + ":" + variant, null, payloadTypes, null,
                                named.name + "." + variant));
                    }
                    return result;
                }
                case STRUCT: {
                    StructInfo info = structs.get(named.name);
                    if (info == null) {
                        return null;
                    }
                    IdentityHashMap<Type.Param, Type> mapping =
                            paramMappingFor(named, info.typeParams);
                    List<Type> fieldTypes = new ArrayList<>();
                    for (Type item : info.fieldTypes) {
                        fieldTypes.add(simplify(substituteParams(item, mapping)));
                    }
                    return List.of(new PatternCoverage.Ctor(
                            "struct:" + named.name, null, fieldTypes, info.fieldNames,
                            named.name));
                }
                default:
                    return null;
            }
        }
        if (type instanceof Type.UnitType) {
            return List.of(new PatternCoverage.Ctor(
                    null, RastaValues.UNIT, List.of(), null, "()"));
        }
        if (type instanceof Type.TupleType tuple) {
            List<Type> items = new ArrayList<>();
            for (Type item : tuple.items) {
                items.add(simplify(item));
            }
            return List.of(new PatternCoverage.Ctor(
                    "tuple:" + items.size(), null, items, null, null));
        }
        if (type instanceof Type.ErrType err) {
            Type payload = err.payload == null ? Type.DYNAMIC : simplify(err.payload);
            return List.of(new PatternCoverage.Ctor(
                    "err", null, List.of(payload), null, "Err"));
        }
        return null;
    }

    private PatternCoverage.Pat coverPattern(RastaPattern pattern, Env env) {
        if (pattern instanceof RastaPattern.Wildcard || pattern instanceof RastaPattern.Bind) {
            return PatternCoverage.Pat.WILD;
        }
        if (pattern instanceof RastaPattern.Literal literal) {
            return PatternCoverage.Pat.lit(literal.literal());
        }
        if (pattern instanceof RastaPattern.Tuple tuple) {
            List<PatternCoverage.Pat> args = new ArrayList<>();
            for (RastaPattern item : tuple.items()) {
                args.add(coverPattern(item, env));
            }
            return PatternCoverage.Pat.ctor("tuple:" + args.size(), args);
        }
        if (pattern instanceof RastaPattern.Struct struct) {
            StructInfo info = structs.get(internalTypeName(struct.typeName()));
            if (info == null) {
                return PatternCoverage.Pat.WILD;
            }
            Map<String, RastaPattern> provided = new LinkedHashMap<>();
            for (RastaPattern.Field field : struct.fields()) {
                provided.put(field.name(), field.pattern());
            }
            List<PatternCoverage.Pat> args = new ArrayList<>();
            for (String fieldName : info.fieldNames) {
                RastaPattern fieldPattern = provided.get(fieldName);
                args.add(fieldPattern == null
                        ? PatternCoverage.Pat.WILD : coverPattern(fieldPattern, env));
            }
            return PatternCoverage.Pat.ctor("struct:" + info.type.name, args);
        }
        if (pattern instanceof RastaPattern.Path path) {
            List<String> parts = path.parts();
            List<RastaPattern> args = path.args();
            if (parts.size() == 1) {
                String name = parts.get(0);
                if ("Err".equals(name)) {
                    PatternCoverage.Pat payload = args == null || args.isEmpty()
                            ? PatternCoverage.Pat.WILD : coverPattern(args.get(0), env);
                    return PatternCoverage.Pat.ctor("err", List.of(payload));
                }
                Binding binding = env.lookup(name);
                if (binding != null) {
                    Type type = simplify(instantiate(binding.scheme));
                    if (type instanceof Type.Named named && named.kind == Type.Kind.ENUM) {
                        EnumInfo info = enums.get(named.name);
                        if (info != null && info.variants.contains(name)) {
                            return PatternCoverage.Pat.ctor(
                                    "enum:" + named.name + ":" + name, List.of());
                        }
                    }
                }
                return PatternCoverage.Pat.ctor("const:" + name, List.of());
            }
            if (parts.size() == 2) {
                String typeName = internalTypeName(parts.get(0));
                String variantName = parts.get(1);
                if (enums.containsKey(typeName)) {
                    return PatternCoverage.Pat.ctor(
                            "enum:" + typeName + ":" + variantName, List.of());
                }
                if (unions.containsKey(typeName)) {
                    List<PatternCoverage.Pat> payloads = new ArrayList<>();
                    if (args != null) {
                        for (RastaPattern arg : args) {
                            payloads.add(coverPattern(arg, env));
                        }
                    }
                    return PatternCoverage.Pat.ctor(
                            "union:" + typeName + ":" + variantName, payloads);
                }
            }
            return PatternCoverage.Pat.WILD;
        }
        return PatternCoverage.Pat.WILD;
    }

    private Type subtractPattern(Type current, RastaPattern pattern) {
        current = simplify(current);
        if (current == Type.NEVER) {
            return Type.NEVER;
        }
        if (pattern instanceof RastaPattern.Wildcard || pattern instanceof RastaPattern.Bind) {
            return Type.NEVER;
        }
        if (pattern instanceof RastaPattern.Literal literal) {
            if (literal.literal() == RastaValues.UNIT) {
                if (current instanceof Type.UnitType) {
                    return Type.NEVER;
                }
                if (current instanceof Type.UnionType union) {
                    List<Type> rest = new ArrayList<>();
                    for (Type member : union.members) {
                        Type simplified = simplify(member);
                        if (!(simplified instanceof Type.UnitType)) {
                            addUniqueType(rest, simplified);
                        }
                    }
                    if (rest.isEmpty()) {
                        return Type.NEVER;
                    }
                    return makeUnion(rest);
                }
            }
            return current;
        }
        if (pattern instanceof RastaPattern.Path path) {
            if (path.parts().size() == 1 && "Err".equals(path.parts().get(0))) {
                if (path.args() != null && (path.args().size() > 1
                        || (path.args().size() == 1 && !patternIrrefutable(path.args().get(0))))) {
                    return current;
                }
                if (current instanceof Type.ErrType) {
                    return Type.NEVER;
                }
                if (current instanceof Type.UnionType union) {
                    List<Type> rest = new ArrayList<>();
                    for (Type member : union.members) {
                        if (!(simplify(member) instanceof Type.ErrType)) {
                            addUniqueType(rest, simplify(member));
                        }
                    }
                    if (rest.isEmpty()) {
                        return Type.NEVER;
                    }
                    return makeUnion(rest);
                }
                return current;
            }
            return current;
        }
        if (pattern instanceof RastaPattern.Struct struct) {
            boolean allIrrefutable = true;
            for (RastaPattern.Field field : struct.fields()) {
                if (!patternIrrefutable(field.pattern())) {
                    allIrrefutable = false;
                    break;
                }
            }
            if (!allIrrefutable) {
                return current;
            }
            String structKey = internalTypeName(struct.typeName());
            if (current instanceof Type.Named named && named.kind == Type.Kind.STRUCT
                    && named.name.equals(structKey)) {
                return Type.NEVER;
            }
            if (current instanceof Type.UnionType union) {
                List<Type> rest = new ArrayList<>();
                for (Type member : union.members) {
                    Type simplified = simplify(member);
                    if (!(simplified instanceof Type.Named named
                            && named.kind == Type.Kind.STRUCT
                            && named.name.equals(structKey))) {
                        addUniqueType(rest, simplified);
                    }
                }
                if (rest.isEmpty()) {
                    return Type.NEVER;
                }
                return makeUnion(rest);
            }
            return current;
        }
        if (pattern instanceof RastaPattern.Tuple tuple) {
            for (RastaPattern item : tuple.items()) {
                if (!patternIrrefutable(item)) {
                    return current;
                }
            }
            if (current instanceof Type.TupleType) {
                return Type.NEVER;
            }
            if (current instanceof Type.UnionType union) {
                List<Type> rest = new ArrayList<>();
                for (Type member : union.members) {
                    Type simplified = simplify(member);
                    if (!(simplified instanceof Type.TupleType tupleType
                            && tupleType.items.size() == tuple.items().size())) {
                        addUniqueType(rest, simplified);
                    }
                }
                if (rest.isEmpty()) {
                    return Type.NEVER;
                }
                return makeUnion(rest);
            }
            return current;
        }
        return current;
    }

    private boolean patternIrrefutable(RastaPattern pattern) {
        if (pattern instanceof RastaPattern.Wildcard || pattern instanceof RastaPattern.Bind) {
            return true;
        }
        if (pattern instanceof RastaPattern.Tuple tuple) {
            for (RastaPattern item : tuple.items()) {
                if (!patternIrrefutable(item)) {
                    return false;
                }
            }
            return true;
        }
        if (pattern instanceof RastaPattern.Struct struct) {
            for (RastaPattern.Field field : struct.fields()) {
                if (!patternIrrefutable(field.pattern())) {
                    return false;
                }
            }
            return true;
        }
        if (pattern instanceof RastaPattern.Path path && path.parts().size() == 1
                && "Err".equals(path.parts().get(0))) {
            if (path.args() == null) {
                return true;
            }
            return path.args().size() == 1 && patternIrrefutable(path.args().get(0));
        }
        return false;
    }

    private void checkPattern(RastaPattern pattern, Type subject, Env outer, Env armEnv,
            Set<String> boundNames) {
        subject = simplify(subject);
        if (pattern instanceof RastaPattern.Wildcard) {
            return;
        }
        if (pattern instanceof RastaPattern.Bind bind) {
            bindPatternName(bind.name(), subject, pattern, armEnv, boundNames);
            return;
        }
        if (pattern instanceof RastaPattern.Literal) {
            return;
        }
        if (pattern instanceof RastaPattern.Tuple tuple) {
            List<Type> itemTypes = tuplePatternItemTypes(subject, tuple.items().size());
            for (int i = 0; i < tuple.items().size(); i++) {
                checkPattern(tuple.items().get(i), itemTypes.get(i), outer, armEnv, boundNames);
            }
            return;
        }
        if (pattern instanceof RastaPattern.Struct struct) {
            StructInfo info = structs.get(internalTypeName(struct.typeName()));
            if (info == null) {
                throw error(struct, "unknown struct type in pattern: " + struct.typeName());
            }
            IdentityHashMap<Type.Param, Type> mapping = patternParamMapping(
                    subject, info.type.name, Type.Kind.STRUCT, info.typeParams);
            for (RastaPattern.Field field : struct.fields()) {
                Type fieldType = info.fieldMap.get(field.name());
                if (fieldType == null) {
                    throw error(pattern, "struct " + info.type.name + " has no field "
                            + field.name());
                }
                checkPattern(field.pattern(), substituteParams(fieldType, mapping), outer,
                        armEnv, boundNames);
            }
            return;
        }
        if (pattern instanceof RastaPattern.Path path) {
            List<String> parts = path.parts();
            List<RastaPattern> args = path.args();
            if (parts.size() == 1) {
                String name = parts.get(0);
                if ("Err".equals(name)) {
                    if (args != null && args.size() != 1) {
                        throw error(pattern, "Err pattern wants 1 pattern, got " + args.size());
                    }
                    Type payload = errPayloadType(subject);
                    if (args != null && args.size() == 1) {
                        checkPattern(args.get(0), payload, outer, armEnv, boundNames);
                    }
                    return;
                }
                if (args != null) {
                    throw error(pattern, "unknown pattern constructor: " + name);
                }
                if (outer.lookup(name) == null) {
                    throw error(pattern, "unbound pattern name: " + name);
                }
                return;
            }
            if (parts.size() == 2) {
                String typeName = internalTypeName(parts.get(0));
                String variantName = parts.get(1);
                EnumInfo enumInfo = enums.get(typeName);
                if (enumInfo != null) {
                    if (!enumInfo.variants.contains(variantName)) {
                        throw error(pattern, "enum " + typeName + " has no variant " + variantName);
                    }
                    if (args != null && !args.isEmpty()) {
                        throw error(pattern, "enum variant " + typeName + "." + variantName
                                + " takes no payload");
                    }
                    return;
                }
                UnionInfo unionInfo = unions.get(typeName);
                if (unionInfo != null) {
                    List<Type> templatePayload = unionInfo.payloadTypes.get(variantName);
                    if (templatePayload == null) {
                        throw error(pattern, "union " + typeName + " has no variant " + variantName);
                    }
                    IdentityHashMap<Type.Param, Type> mapping = patternParamMapping(
                            subject, typeName, Type.Kind.UNION, unionInfo.typeParams);
                    List<Type> payload = new ArrayList<>();
                    for (Type item : templatePayload) {
                        payload.add(simplify(substituteParams(item, mapping)));
                    }
                    int arity = payload.size();
                    int got = args == null ? 0 : args.size();
                    if (got != arity) {
                        throw error(pattern, "pattern " + typeName + "." + variantName
                                + " wants " + arity + " payloads, got " + got);
                    }
                    if (args != null) {
                        for (int i = 0; i < args.size(); i++) {
                            checkPattern(args.get(i), payload.get(i), outer, armEnv, boundNames);
                        }
                    }
                    return;
                }
                throw error(pattern, "unknown enum or union type in pattern: " + typeName);
            }
            throw error(pattern, "unsupported qualified pattern: "
                    + String.join(".", parts));
        }
    }

    private void bindPatternName(String name, Type type, RastaPattern pattern, Env armEnv,
            Set<String> boundNames) {
        if (!boundNames.add(name)) {
            throw error(pattern, "duplicate binding in pattern: " + name);
        }
        armEnv.define(name, new Binding(name, Scheme.mono(type), false));
    }

    private List<Type> tuplePatternItemTypes(Type subject, int count) {
        subject = simplify(subject);
        if (subject instanceof Type.TupleType tuple) {
            List<Type> items = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                items.add(i < tuple.items.size() ? tuple.items.get(i) : freshVar());
            }
            return items;
        }
        if (subject instanceof Type.UnionType union) {
            for (Type member : union.members) {
                Type simplified = simplify(member);
                if (simplified instanceof Type.TupleType tuple) {
                    List<Type> items = new ArrayList<>();
                    for (int i = 0; i < count; i++) {
                        items.add(i < tuple.items.size() ? tuple.items.get(i) : freshVar());
                    }
                    return items;
                }
            }
        }
        List<Type> items = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            items.add(freshVar());
        }
        return items;
    }

    private Type errPayloadType(Type subject) {
        subject = simplify(subject);
        if (subject instanceof Type.ErrType err) {
            return err.payload == null ? Type.DYNAMIC : err.payload;
        }
        if (subject == Type.DYNAMIC) {
            return Type.DYNAMIC;
        }
        if (subject instanceof Type.UnionType union) {
            List<Type> payloads = new ArrayList<>();
            boolean found = false;
            for (Type member : union.members) {
                Type simplified = simplify(member);
                if (simplified instanceof Type.ErrType err) {
                    found = true;
                    if (err.payload == null) {
                        return Type.DYNAMIC;
                    }
                    addUniqueType(payloads, err.payload);
                }
            }
            if (found) {
                return makeUnion(payloads);
            }
        }
        if (subject instanceof Type.Var) {
            return freshVar();
        }
        return Type.DYNAMIC;
    }
}
