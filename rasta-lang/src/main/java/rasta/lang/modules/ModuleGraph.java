package rasta.lang.modules;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import rasta.lang.nodes.BlockNode;
import rasta.lang.nodes.EnumDeclNode;
import rasta.lang.nodes.ExprNode;
import rasta.lang.nodes.FunctionDeclNode;
import rasta.lang.nodes.GiveDeclNode;
import rasta.lang.nodes.PublicNode;
import rasta.lang.nodes.StructDeclNode;
import rasta.lang.nodes.TraitDeclNode;
import rasta.lang.nodes.UnionDeclNode;
import rasta.lang.nodes.UseDeclNode;
import rasta.lang.nodes.VarDeclNode;
import rasta.lang.parser.Lexer;
import rasta.lang.parser.Parser;
import rasta.lang.parser.RastaSyntaxException;

/** File-based module graph loaded from a root source and explicit {@code use} imports. */
public final class ModuleGraph {

    public enum ItemKind {
        FUNCTION, VALUE, STRUCT, UNION, ENUM, INTERFACE, TRAIT
    }

    public static final class Declaration {
        public final String name;
        public final ItemKind kind;
        public final boolean isPublic;
        public final ExprNode node;
        public final int line;
        public final int column;

        Declaration(String name, ItemKind kind, boolean isPublic, ExprNode node) {
            this.name = name;
            this.kind = kind;
            this.isPublic = isPublic;
            this.node = node;
            this.line = node.line();
            this.column = node.column();
        }
    }

    public static final class ImportLink {
        public final UseDeclNode use;
        public final ModuleUnit target;
        public final List<String> items;

        ImportLink(UseDeclNode use, ModuleUnit target) {
            this.use = use;
            this.target = target;
            this.items = use.items();
        }
    }

    public static final class ModuleUnit {
        public final String name;
        public final String sourceName;
        public final String prefix;
        public final boolean root;
        public final BlockNode program;
        public final List<UseDeclNode> uses;
        public final List<ImportLink> imports;
        public final Map<String, Declaration> declarations;
        public final Map<String, Declaration> publicDeclarations;
        final List<Declaration> declarationList;

        ModuleUnit(String name, String sourceName, boolean root, BlockNode program,
                List<UseDeclNode> uses, List<ImportLink> imports,
                Map<String, Declaration> declarations, List<Declaration> declarationList) {
            this.name = name;
            this.sourceName = sourceName;
            this.root = root;
            this.prefix = root ? "" : name + ".";
            this.program = program;
            this.uses = List.copyOf(uses);
            this.imports = List.copyOf(imports);
            this.declarations = Map.copyOf(declarations);
            this.declarationList = List.copyOf(declarationList);
            Map<String, Declaration> pub = new LinkedHashMap<>();
            for (Declaration decl : declarationList) {
                if (decl.isPublic) {
                    pub.putIfAbsent(decl.name, decl);
                }
            }
            this.publicDeclarations = Map.copyOf(pub);
        }

        public Map<String, String> typeAliases() {
            Map<String, String> aliases = new LinkedHashMap<>();
            for (Declaration decl : declarations.values()) {
                if (isTypeKind(decl.kind)) {
                    aliases.put(decl.name, prefix + decl.name);
                }
            }
            for (ImportLink link : imports) {
                for (String item : link.items) {
                    Declaration target = link.target.publicDeclarations.get(item);
                    if (target != null && isTypeKind(target.kind)) {
                        aliases.put(item, link.target.prefix + item);
                    }
                }
            }
            return aliases;
        }

        public Map<String, String> traitAliases() {
            Map<String, String> aliases = new LinkedHashMap<>();
            for (Declaration decl : declarations.values()) {
                if (decl.kind == ItemKind.TRAIT || decl.kind == ItemKind.INTERFACE) {
                    aliases.put(decl.name, prefix + decl.name);
                }
            }
            for (ImportLink link : imports) {
                for (String item : link.items) {
                    Declaration target = link.target.publicDeclarations.get(item);
                    if (target != null
                            && (target.kind == ItemKind.TRAIT || target.kind == ItemKind.INTERFACE)) {
                        aliases.put(item, link.target.prefix + item);
                    }
                }
            }
            return aliases;
        }

        public boolean hasImports() {
            return !uses.isEmpty();
        }
    }

    public final ModuleUnit root;
    public final List<ModuleUnit> modules;

    private ModuleGraph(ModuleUnit root, List<ModuleUnit> modules) {
        this.root = root;
        this.modules = List.copyOf(modules);
    }

    public boolean isPlainSingleFile() {
        return modules.size() == 1 && root.uses.isEmpty();
    }

    public boolean hasImports() {
        for (ModuleUnit unit : modules) {
            if (!unit.uses.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public static boolean isTypeKind(ItemKind kind) {
        return kind == ItemKind.STRUCT || kind == ItemKind.UNION
                || kind == ItemKind.ENUM || kind == ItemKind.INTERFACE;
    }

    public static ModuleGraph load(String sourceName, String entryText) throws IOException {
        return load(sourceName, entryText, null);
    }

    public static ModuleGraph load(String sourceName, String entryText, Path explicitRoot)
            throws IOException {
        Loader loader = new Loader(sourceName, entryText, explicitRoot);
        return loader.load();
    }

    private static final class RawModule {
        final String name;
        final String sourceName;
        final String key;
        final boolean root;
        final BlockNode program;
        final List<UseDeclNode> uses;
        final LinkedHashMap<String, Declaration> declarations;
        final List<Declaration> declarationList;

        RawModule(String name, String sourceName, String key, boolean root, BlockNode program,
                List<UseDeclNode> uses, LinkedHashMap<String, Declaration> declarations,
                List<Declaration> declarationList) {
            this.name = name;
            this.sourceName = sourceName;
            this.key = key;
            this.root = root;
            this.program = program;
            this.uses = uses;
            this.declarations = declarations;
            this.declarationList = declarationList;
        }
    }

    private static final class PendingImport {
        final UseDeclNode use;
        final ModuleUnit target;

        PendingImport(UseDeclNode use, ModuleUnit target) {
            this.use = use;
            this.target = target;
        }
    }

    private static final class Loader {
        final String rootSourceName;
        final String rootText;
        final Path sourceRoot;
        final Path entryPath;
        final LinkedHashMap<String, ModuleUnit> loadedByKey = new LinkedHashMap<>();
        final LinkedHashMap<String, ModuleUnit> loadedByName = new LinkedHashMap<>();
        final List<ModuleUnit> ordered = new ArrayList<>();
        final List<String> stackNames = new ArrayList<>();
        final List<String> stackKeys = new ArrayList<>();

        Loader(String rootSourceName, String rootText, Path explicitRoot) {
            this.rootSourceName = rootSourceName;
            this.rootText = rootText;
            this.entryPath = sourceNamePath(rootSourceName);
            Path derived = entryPath != null && entryPath.getParent() != null
                    ? entryPath.getParent() : null;
            this.sourceRoot = explicitRoot != null
                    ? explicitRoot.toAbsolutePath().normalize()
                    : (derived == null ? null : derived.toAbsolutePath().normalize());
        }

        ModuleGraph load() throws IOException {
            String rootKey = entryPath == null
                    ? "entry:" + rootSourceName
                    : entryPath.toAbsolutePath().normalize().toString();
            String rootName = rootModuleName(rootSourceName, entryPath, sourceRoot);
            RawModule raw = parseRaw(rootName, rootSourceName, rootKey, true, rootText);
            ModuleUnit root = loadUnit(raw);
            boolean moduleMode = ordered.size() > 1 || root.hasImports();
            if (moduleMode) {
                validateDuplicates(ordered);
                validateImports(ordered);
            } else {
                // Still validate imports for a single-file module that uses std.
                validateImports(ordered);
            }
            return new ModuleGraph(root, ordered);
        }

        private ModuleUnit loadUnit(RawModule raw) throws IOException {
            if (stackKeys.contains(raw.key)) {
                int start = stackKeys.indexOf(raw.key);
                List<String> cycle = new ArrayList<>(stackNames.subList(start, stackNames.size()));
                cycle.add(raw.name);
                String source = raw.sourceName;
                throw new RastaSyntaxException(source, 1, 1,
                        "import cycle: " + String.join(" -> ", cycle));
            }
            stackKeys.add(raw.key);
            stackNames.add(raw.name);
            List<ImportLink> links = new ArrayList<>();
            try {
                for (UseDeclNode use : raw.uses) {
                    ModuleUnit target = resolveAndLoad(use, raw.sourceName);
                    links.add(new ImportLink(use, target));
                }
            } finally {
                stackKeys.remove(stackKeys.size() - 1);
                stackNames.remove(stackNames.size() - 1);
            }
            ModuleUnit unit = new ModuleUnit(raw.name, raw.sourceName, raw.root, raw.program,
                    raw.uses, links, raw.declarations, raw.declarationList);
            loadedByKey.put(raw.key, unit);
            loadedByName.put(raw.name, unit);
            ordered.add(unit);
            return unit;
        }

        private ModuleUnit resolveAndLoad(UseDeclNode use, String useSourceName) throws IOException {
            List<String> path = use.modulePath();
            String moduleName = use.moduleName();
            String key;
            String sourceName;
            String text;
            if (!path.isEmpty() && path.get(0).equals("std")) {
                List<String> rest = path.subList(1, path.size());
                String resourcePath = "/std/" + String.join("/", rest) + ".rasta";
                if (rest.isEmpty()) {
                    resourcePath = "/std.rasta";
                }
                InputStream in = ModuleGraph.class.getResourceAsStream(resourcePath);
                if (in == null) {
                    throw error(useSourceName, use, "cannot find module: " + moduleName);
                }
                try (in) {
                    text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                key = "resource:" + resourcePath;
                sourceName = "std/" + String.join("/", rest) + ".rasta";
                if (rest.isEmpty()) {
                    sourceName = "std.rasta";
                }
            } else {
                if (sourceRoot == null) {
                    throw error(useSourceName, use, "cannot find module: " + moduleName);
                }
                Path file = sourceRoot.resolve(String.join("/", path) + ".rasta").normalize();
                if (!Files.isRegularFile(file)) {
                    throw error(useSourceName, use, "cannot find module: " + moduleName);
                }
                key = file.toAbsolutePath().normalize().toString();
                sourceName = file.toString();
                text = Files.readString(file, StandardCharsets.UTF_8);
            }
            ModuleUnit cached = loadedByKey.get(key);
            if (cached != null) {
                return cached;
            }
            if (stackKeys.contains(key)) {
                int start = stackKeys.indexOf(key);
                List<String> cycle = new ArrayList<>(stackNames.subList(start, stackNames.size()));
                cycle.add(moduleName);
                throw error(useSourceName, use, "import cycle: " + String.join(" -> ", cycle));
            }
            RawModule raw = parseRaw(moduleName, sourceName, key, false, text);
            return loadUnit(raw);
        }

        private RawModule parseRaw(String name, String sourceName, String key, boolean root,
                String text) {
            BlockNode parsed = new Parser(new Lexer(text, sourceName).tokenize(), sourceName)
                    .parseProgram();
            List<UseDeclNode> uses = new ArrayList<>();
            List<ExprNode> cleaned = new ArrayList<>();
            LinkedHashMap<String, Declaration> declarations = new LinkedHashMap<>();
            List<Declaration> declarationList = new ArrayList<>();
            for (ExprNode statement : parsed.statements()) {
                if (statement instanceof UseDeclNode use) {
                    uses.add(use);
                    continue;
                }
                boolean isPublic = false;
                ExprNode inner = statement;
                if (statement instanceof PublicNode pub) {
                    isPublic = true;
                    inner = pub.declaration();
                }
                Declaration decl = declarationOf(inner, isPublic);
                if (!root && !isDeclarationNode(inner)) {
                    throw new RastaSyntaxException(sourceName,
                            Math.max(1, statement.line()), Math.max(1, statement.column()),
                            "library module " + name + " permits declarations only");
                }
                if (decl != null) {
                    declarationList.add(decl);
                    declarations.putIfAbsent(decl.name, decl);
                }
                cleaned.add(inner);
            }
            BlockNode program = new BlockNode(cleaned.toArray(new ExprNode[0]));
            program.setPosition(parsed.line(), parsed.column());
            return new RawModule(name, sourceName, key, root, program, uses,
                    declarations, declarationList);
        }

        private boolean isDeclarationNode(ExprNode node) {
            return node instanceof FunctionDeclNode || node instanceof VarDeclNode
                    || node instanceof EnumDeclNode || node instanceof StructDeclNode
                    || node instanceof UnionDeclNode || node instanceof TraitDeclNode
                    || node instanceof GiveDeclNode;
        }

        private Declaration declarationOf(ExprNode node, boolean isPublic) {
            if (node instanceof FunctionDeclNode decl) {
                return new Declaration(decl.name(), ItemKind.FUNCTION, isPublic, node);
            }
            if (node instanceof VarDeclNode decl) {
                return new Declaration(decl.name(), ItemKind.VALUE, isPublic, node);
            }
            if (node instanceof StructDeclNode decl) {
                return new Declaration(decl.name(), ItemKind.STRUCT, isPublic, node);
            }
            if (node instanceof UnionDeclNode decl) {
                return new Declaration(decl.name(), ItemKind.UNION, isPublic, node);
            }
            if (node instanceof EnumDeclNode decl) {
                return new Declaration(decl.name(), ItemKind.ENUM, isPublic, node);
            }
            if (node instanceof TraitDeclNode decl) {
                return new Declaration(decl.name(),
                        decl.interfaceDecl() ? ItemKind.INTERFACE : ItemKind.TRAIT,
                        isPublic, node);
            }
            return null;
        }

        private void validateDuplicates(List<ModuleUnit> units) {
            for (ModuleUnit unit : units) {
                Set<String> names = new LinkedHashSet<>();
                for (Declaration decl : unit.declarationList) {
                    if (!names.add(decl.name)) {
                        throw new RastaSyntaxException(unit.sourceName,
                                Math.max(1, decl.line), Math.max(1, decl.column),
                                "duplicate definition: " + decl.name);
                    }
                }
                for (ImportLink link : unit.imports) {
                    for (String item : link.items) {
                        if (!names.add(item)) {
                            throw error(unit.sourceName, link.use,
                                    "duplicate definition: " + item);
                        }
                    }
                }
            }
        }

        private void validateImports(List<ModuleUnit> units) {
            for (ModuleUnit unit : units) {
                for (ImportLink link : unit.imports) {
                    for (String item : link.items) {
                        if (link.target.publicDeclarations.containsKey(item)) {
                            continue;
                        }
                        if (link.target.declarations.containsKey(item)) {
                            throw error(unit.sourceName, link.use, "item " + item
                                    + " in module " + link.target.name + " is private");
                        }
                        throw error(unit.sourceName, link.use,
                                "module " + link.target.name + " has no item " + item);
                    }
                }
            }
        }

        private static RastaSyntaxException error(String sourceName, UseDeclNode use,
                String message) {
            return new RastaSyntaxException(sourceName, Math.max(1, use.line()),
                    Math.max(1, use.column()), message);
        }

        private static Path sourceNamePath(String sourceName) {
            if (sourceName == null || sourceName.isEmpty()) {
                return null;
            }
            try {
                if (sourceName.startsWith("file:")) {
                    return Path.of(URI.create(sourceName)).toAbsolutePath().normalize();
                }
                Path path = Path.of(sourceName);
                return path.isAbsolute() ? path.normalize() : path.toAbsolutePath().normalize();
            } catch (IllegalArgumentException e) {
                return null;
            }
        }

        private static String rootModuleName(String sourceName, Path entryPath, Path sourceRoot) {
            if (entryPath != null && sourceRoot != null) {
                try {
                    Path relative = sourceRoot.relativize(entryPath);
                    if (!relative.isAbsolute() && !relative.startsWith("..")) {
                        String text = relative.toString().replace('\\', '/');
                        if (text.endsWith(".rasta")) {
                            text = text.substring(0, text.length() - ".rasta".length());
                        }
                        if (!text.isEmpty()) {
                            return text.replace('/', '.');
                        }
                    }
                } catch (IllegalArgumentException ignored) {
                    // fall back to the file stem
                }
            }
            if (entryPath != null && entryPath.getFileName() != null) {
                String file = entryPath.getFileName().toString();
                if (file.endsWith(".rasta")) {
                    file = file.substring(0, file.length() - ".rasta".length());
                }
                if (!file.isEmpty()) {
                    return file;
                }
            }
            return "main";
        }
    }
}
