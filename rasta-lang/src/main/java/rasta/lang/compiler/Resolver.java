package rasta.lang.compiler;

import com.oracle.truffle.api.CallTarget;
import com.oracle.truffle.api.frame.FrameDescriptor;
import com.oracle.truffle.api.frame.FrameSlotKind;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import rasta.lang.Builtins;
import rasta.lang.RastaBitset;
import rasta.lang.RastaEnumType;
import rasta.lang.RastaFunctionMetadata;
import rasta.lang.RastaLanguage;
import rasta.lang.RastaPanic;
import rasta.lang.RastaSourceLocation;
import rasta.lang.RastaValues;
import rasta.lang.modules.ModuleGraph;
import rasta.lang.modules.ModuleGraph.Declaration;
import rasta.lang.modules.ModuleGraph.ItemKind;
import rasta.lang.modules.ModuleGraph.ModuleUnit;
import rasta.lang.patterns.RastaPattern;
import rasta.lang.types.TypeSyntax;
import rasta.lang.RastaUnionVariant;
import rasta.lang.compiler.Resolver.Binding;
import rasta.lang.runtime.AddNode;
import rasta.lang.runtime.AddNodeGen;
import rasta.lang.runtime.ArgumentsNode;
import rasta.lang.runtime.AssignNode;
import rasta.lang.runtime.BindPattern;
import rasta.lang.runtime.BitsetBinaryNode;
import rasta.lang.runtime.BitsetInNode;
import rasta.lang.runtime.BitsetLitNode;
import rasta.lang.runtime.CallNode;
import rasta.lang.runtime.CallNodeGen;
import rasta.lang.runtime.ClosureNode;
import rasta.lang.runtime.CompareNodeGen;
import rasta.lang.runtime.DivNodeGen;
import rasta.lang.debug.RastaDebugger;
import rasta.lang.runtime.DebugStatementNode;
import rasta.lang.runtime.DreadNode;
import rasta.lang.runtime.EnumDeclNode;
import rasta.lang.runtime.EqualsNodeGen;
import rasta.lang.runtime.ExecBlockNode;
import rasta.lang.runtime.FieldNode;
import rasta.lang.runtime.FunctionDeclNode;
import rasta.lang.runtime.FunctionTemplate;
import rasta.lang.runtime.GiveDeclNode;
import rasta.lang.runtime.IfNode;
import rasta.lang.runtime.LenCallNode;
import rasta.lang.runtime.LiteralNode;
import rasta.lang.runtime.LiteralPattern;
import rasta.lang.runtime.LiteralTestNodeGen;
import rasta.lang.runtime.LogicalAndNode;
import rasta.lang.runtime.LogicalOrNode;
import rasta.lang.runtime.MatchArm;
import rasta.lang.runtime.MatchNode;
import rasta.lang.runtime.ModNodeGen;
import rasta.lang.runtime.ParamNode;
import rasta.lang.runtime.MulNodeGen;
import rasta.lang.runtime.NegateNodeGen;
import rasta.lang.runtime.NotEqualsNode;
import rasta.lang.runtime.NotNodeGen;
import rasta.lang.runtime.PathPattern;
import rasta.lang.runtime.PatternNode;
import rasta.lang.runtime.QuestionNode;
import rasta.lang.runtime.RastaNode;
import rasta.lang.runtime.RastaTraitRegistry;
import rasta.lang.runtime.ReturnNode;
import rasta.lang.runtime.SlotReadNode;
import rasta.lang.runtime.SlotRef;
import rasta.lang.runtime.SpawnNode;
import rasta.lang.runtime.StructDeclNode;
import rasta.lang.runtime.StructLitNode;
import rasta.lang.runtime.StructPattern;
import rasta.lang.runtime.SubNodeGen;
import rasta.lang.runtime.TruthyNode;
import rasta.lang.runtime.TruthyNodeGen;
import rasta.lang.runtime.TupleNode;
import rasta.lang.runtime.TuplePattern;
import rasta.lang.runtime.UnionDeclNode;
import rasta.lang.runtime.UnresolvedVarNode;
import rasta.lang.runtime.UnwrapNode;
import rasta.lang.runtime.VarDeclNode;
import rasta.lang.runtime.VarNode;
import rasta.lang.runtime.WhileNode;
import rasta.lang.runtime.WildcardPattern;

/** Resolves parsed syntax to a lexical-slot runtime tree. */
public final class Resolver {

    public record CompiledProgram(
            RastaNode body,
            FrameDescriptor descriptor,
            int[] builtinSlots,
            String[] builtinNames,
            SlotRef mainRef) {
    }

    static final class FrameLayout {
        final FrameLayout parent;
        final FrameDescriptor.Builder builder = FrameDescriptor.newBuilder().defaultValue(RastaValues.UNBOUND);
        FrameDescriptor descriptor;
        boolean capturesParent;
        boolean hasMutable;

        FrameLayout(FrameLayout parent) {
            this.parent = parent;
        }

        int allocateSlot(String name) {
            return builder.addSlot(FrameSlotKind.Illegal, name, name);
        }

        FrameDescriptor build() {
            if (descriptor == null) {
                descriptor = builder.build();
            }
            return descriptor;
        }

        int depthTo(FrameLayout owner) {
            int depth = 0;
            FrameLayout current = this;
            while (current != null) {
                if (current == owner) {
                    return depth;
                }
                current = current.parent;
                depth++;
            }
            throw new IllegalStateException("binding owner is not a lexical frame");
        }
    }

    static final class Binding {
        final String name;
        final FrameLayout owner;
        int slot;
        final boolean mutable;
        final int paramIndex;
        final boolean builtin;
        boolean captured;

        Binding(String name, FrameLayout owner, int slot, boolean mutable) {
            this(name, owner, slot, mutable, -1, false);
        }

        Binding(String name, FrameLayout owner, int slot, boolean mutable, int paramIndex) {
            this(name, owner, slot, mutable, paramIndex, false);
        }

        Binding(String name, FrameLayout owner, int slot, boolean mutable, boolean builtin) {
            this(name, owner, slot, mutable, -1, builtin);
        }

        Binding(String name, FrameLayout owner, int slot, boolean mutable, int paramIndex,
                boolean builtin) {
            this.name = name;
            this.owner = owner;
            this.slot = slot;
            this.mutable = mutable;
            this.paramIndex = paramIndex;
            this.builtin = builtin;
        }
    }

    private static int depthAndMark(Scope scope, Binding binding) {
        int depth = scope.frame.depthTo(binding.owner);
        if (depth > 0) {
            markCaptures(scope.frame, binding.owner);
            if (binding.paramIndex >= 0) {
                binding.captured = true;
                ensureSlot(binding);
            }
        }
        return depth;
    }

    private static void markCaptures(FrameLayout from, FrameLayout owner) {
        FrameLayout current = from;
        while (current != null && current != owner) {
            current.capturesParent = true;
            current = current.parent;
        }
    }

    private static void ensureSlot(Binding binding) {
        if (binding.slot < 0) {
            binding.slot = binding.owner.allocateSlot("param:" + binding.name);
        }
    }

    private static SlotRef slotRef(Scope scope, String name, Binding binding) {
        int depth = scope.frame.depthTo(binding.owner);
        if (depth > 0) {
            markCaptures(scope.frame, binding.owner);
        }
        if (binding.paramIndex >= 0) {
            binding.captured = true;
            ensureSlot(binding);
        }
        return new SlotRef(name, depth,
                binding.slot, binding.mutable, true);
    }

    private record ScopedBinding(Binding binding, int position) {
    }

    static final class Scope {
        final Scope parent;
        final FrameLayout frame;
        final boolean functionBoundary;
        final int entryPosition;
        final Map<String, List<ScopedBinding>> bindings = new LinkedHashMap<>();

        Scope(Scope parent, FrameLayout frame, boolean functionBoundary, int entryPosition) {
            this.parent = parent;
            this.frame = frame;
            this.functionBoundary = functionBoundary;
            this.entryPosition = entryPosition;
        }

        void add(Binding binding, int position) {
            bindings.computeIfAbsent(binding.name, ignored -> new ArrayList<>())
                    .add(new ScopedBinding(binding, position));
        }

        Binding resolve(String name, int position, boolean forward) {
            List<ScopedBinding> candidates = bindings.get(name);
            if (candidates != null && !candidates.isEmpty()) {
                if (forward) {
                    return candidates.get(candidates.size() - 1).binding;
                }
                for (int i = candidates.size() - 1; i >= 0; i--) {
                    ScopedBinding candidate = candidates.get(i);
                    if (candidate.position < position) {
                        return candidate.binding;
                    }
                }
            }
            if (parent == null) {
                return null;
            }
            boolean nextForward = forward || functionBoundary;
            int nextPosition = functionBoundary ? -1 : entryPosition;
            return parent.resolve(name, nextPosition, nextForward);
        }

        Binding lastBinding(String name) {
            List<ScopedBinding> candidates = bindings.get(name);
            return candidates == null || candidates.isEmpty()
                    ? null : candidates.get(candidates.size() - 1).binding;
        }
    }

    private static final class BlockPlan {
        final IdentityHashMap<rasta.lang.nodes.ExprNode, Binding> primary = new IdentityHashMap<>();
        final IdentityHashMap<rasta.lang.nodes.EnumDeclNode, List<Binding>> enumVariants = new IdentityHashMap<>();
    }

    private static final class ModuleState {
        final ModuleUnit unit;
        final Scope scope;
        final BlockPlan plan;
        final Map<String, Binding> bindings = new LinkedHashMap<>();

        ModuleState(ModuleUnit unit, Scope scope, BlockPlan plan) {
            this.unit = unit;
            this.scope = scope;
            this.plan = plan;
        }
    }

    private String runtimeTypeName(String raw) {
        String mapped = currentTypeAliases.get(raw);
        return mapped != null ? mapped : modulePrefix + raw;
    }

    private String runtimeRefTypeName(String raw) {
        return currentTypeAliases.getOrDefault(raw, raw);
    }

    private String runtimeTraitName(String raw) {
        return currentTraitAliases.getOrDefault(raw, modulePrefix + raw);
    }

    private TypeSyntax runtimeTypeSyntax(TypeSyntax syntax) {
        if (syntax instanceof TypeSyntax.Bitset bitset) {
            if (bitset.range()) {
                return bitset;
            }
            return new TypeSyntax.Bitset(runtimeTypeSyntax(bitset.enumDomain()),
                    bitset.min(), bitset.max(), false, syntax.line(), syntax.column());
        }
        if (syntax instanceof TypeSyntax.Named named) {
            String mapped = runtimeRefTypeName(named.name());
            List<TypeSyntax> args = new ArrayList<>();
            for (TypeSyntax arg : named.args()) {
                args.add(runtimeTypeSyntax(arg));
            }
            return new TypeSyntax.Named(mapped, args, syntax.line(), syntax.column());
        }
        if (syntax instanceof TypeSyntax.Union union) {
            List<TypeSyntax> members = new ArrayList<>();
            for (TypeSyntax member : union.members()) {
                members.add(runtimeTypeSyntax(member));
            }
            return new TypeSyntax.Union(members, syntax.line(), syntax.column());
        }
        if (syntax instanceof TypeSyntax.Tuple tuple) {
            List<TypeSyntax> items = new ArrayList<>();
            for (TypeSyntax item : tuple.items()) {
                items.add(runtimeTypeSyntax(item));
            }
            return new TypeSyntax.Tuple(items, syntax.line(), syntax.column());
        }
        if (syntax instanceof TypeSyntax.Function fn) {
            return new TypeSyntax.Function(runtimeTypeSyntax(fn.from()),
                    runtimeTypeSyntax(fn.to()), syntax.line(), syntax.column());
        }
        if (syntax instanceof TypeSyntax.Ref ref) {
            return new TypeSyntax.Ref(runtimeTypeSyntax(ref.inner()),
                    syntax.line(), syntax.column());
        }
        return syntax;
    }

    private final RastaLanguage language;
    private String sourceName;
    private String modulePrefix = "";
    private Map<String, String> currentTypeAliases = Map.of();
    private Map<String, String> currentTraitAliases = Map.of();
    private final RastaTraitRegistry traitRegistry = new RastaTraitRegistry();
    private final Map<String, rasta.lang.nodes.TraitDeclNode> traitDecls = new LinkedHashMap<>();
    private boolean currentFunctionHasReturn;
    private boolean currentFunctionHasTry;
    private int spawnDepth;

    public Resolver(RastaLanguage language, String sourceName) {
        this.language = language;
        this.sourceName = sourceName;
    }

    public CompiledProgram compileProgram(rasta.lang.nodes.BlockNode program) {
        FrameLayout rootLayout = new FrameLayout(null);
        Scope rootScope = new Scope(null, rootLayout, false, -1);

        String[] builtinNames = Builtins.names().toArray(new String[0]);
        int[] builtinSlots = new int[builtinNames.length];
        for (int i = 0; i < builtinNames.length; i++) {
            int slot = rootLayout.allocateSlot("builtin:" + builtinNames[i]);
            rootScope.add(new Binding(builtinNames[i], rootLayout, slot, false, true), -1);
            builtinSlots[i] = slot;
        }

        BlockPlan plan = planBlock(program, rootScope);
        RastaNode body = compileStatements(program.statements(), rootScope, plan);
        rootLayout.builder.info(new RastaFunctionMetadata("<top-level>", List.of(), sourceName));
        FrameDescriptor descriptor = rootLayout.build();
        Binding main = rootScope.lastBinding("main");
        SlotRef mainRef = main == null
                ? null
                : new SlotRef(main.name, rootLayout.depthTo(main.owner), main.slot, main.mutable, true);
        return new CompiledProgram(body, descriptor, builtinSlots, builtinNames, mainRef);
    }

    /** Compile a checked module graph into one root with dependency modules initialized first. */
    public CompiledProgram compileModules(ModuleGraph graph) {
        FrameLayout rootLayout = new FrameLayout(null);
        Scope globalScope = new Scope(null, rootLayout, false, -1);
        String[] builtinNames = Builtins.names().toArray(new String[0]);
        int[] builtinSlots = new int[builtinNames.length];
        for (int i = 0; i < builtinNames.length; i++) {
            int slot = rootLayout.allocateSlot("builtin:" + builtinNames[i]);
            globalScope.add(new Binding(builtinNames[i], rootLayout, slot, false, true), -1);
            builtinSlots[i] = slot;
        }

        List<ModuleState> states = new ArrayList<>();
        Map<String, ModuleState> byName = new LinkedHashMap<>();
        for (ModuleUnit unit : graph.modules) {
            sourceName = unit.sourceName;
            modulePrefix = unit.prefix;
            currentTypeAliases = unit.typeAliases();
            currentTraitAliases = unit.traitAliases();
            Scope moduleScope = new Scope(globalScope, rootLayout, false, 0);
            BlockPlan plan = planBlock(unit.program, moduleScope);
            ModuleState state = new ModuleState(unit, moduleScope, plan);
            for (rasta.lang.nodes.ExprNode raw : unit.program.statements()) {
                rasta.lang.nodes.ExprNode statement = raw instanceof rasta.lang.nodes.PublicNode pub
                        ? pub.declaration() : raw;
                String name = null;
                if (statement instanceof rasta.lang.nodes.VarDeclNode decl) {
                    name = decl.name();
                } else if (statement instanceof rasta.lang.nodes.FunctionDeclNode decl) {
                    name = decl.name();
                } else if (statement instanceof rasta.lang.nodes.StructDeclNode decl) {
                    name = decl.name();
                } else if (statement instanceof rasta.lang.nodes.UnionDeclNode decl) {
                    name = decl.name();
                } else if (statement instanceof rasta.lang.nodes.EnumDeclNode decl) {
                    name = decl.name();
                }
                if (name != null && plan.primary.containsKey(statement)) {
                    state.bindings.put(name, plan.primary.get(statement));
                }
            }
            states.add(state);
            byName.put(unit.name, state);
        }

        for (ModuleState state : states) {
            for (ModuleGraph.ImportLink link : state.unit.imports) {
                ModuleState target = byName.get(link.target.name);
                if (target == null) {
                    continue;
                }
                for (String item : link.items) {
                    Declaration decl = link.target.publicDeclarations.get(item);
                    if (decl == null) {
                        continue;
                    }
                    if (decl.kind == ItemKind.FUNCTION || decl.kind == ItemKind.VALUE
                            || decl.kind == ItemKind.STRUCT || decl.kind == ItemKind.UNION
                            || decl.kind == ItemKind.ENUM) {
                        Binding targetBinding = target.bindings.get(item);
                        if (targetBinding != null) {
                            Binding alias = new Binding(item, targetBinding.owner,
                                    targetBinding.slot, false, -1, false);
                            state.scope.add(alias, -1);
                        }
                    }
                }
            }
        }

        RastaNode[] moduleNodes = new RastaNode[states.size()];
        for (int i = 0; i < states.size(); i++) {
            ModuleState state = states.get(i);
            sourceName = state.unit.sourceName;
            modulePrefix = state.unit.prefix;
            currentTypeAliases = state.unit.typeAliases();
            currentTraitAliases = state.unit.traitAliases();
            moduleNodes[i] = compileStatements(state.unit.program.statements(),
                    state.scope, state.plan);
        }

        sourceName = graph.root.sourceName;
        modulePrefix = graph.root.prefix;
        rootLayout.builder.info(new RastaFunctionMetadata("<top-level>", List.of(), sourceName));
        FrameDescriptor descriptor = rootLayout.build();
        ModuleState rootState = byName.get(graph.root.name);
        Binding main = rootState == null ? null : rootState.scope.lastBinding("main");
        SlotRef mainRef = main == null
                ? null
                : new SlotRef(main.name, rootLayout.depthTo(main.owner), main.slot, main.mutable, true);
        return new CompiledProgram(new ExecBlockNode(moduleNodes), descriptor, builtinSlots,
                builtinNames, mainRef);
    }

    private BlockPlan planBlock(rasta.lang.nodes.BlockNode block, Scope scope) {
        BlockPlan plan = new BlockPlan();
        rasta.lang.nodes.ExprNode[] statements = block.statements();
        for (int i = 0; i < statements.length; i++) {
            rasta.lang.nodes.ExprNode statement = statements[i];
            if (statement instanceof rasta.lang.nodes.TraitDeclNode decl) {
                traitDecls.put(runtimeTraitName(decl.name()), decl);
            }
            if (statement instanceof rasta.lang.nodes.VarDeclNode decl) {
                Binding binding = new Binding(decl.name(), scope.frame,
                        scope.frame.allocateSlot(decl.name()), decl.mutable());
                if (decl.mutable() || spawnDepth > 0) {
                    scope.frame.hasMutable = true;
                }
                scope.add(binding, i);
                plan.primary.put(decl, binding);
            } else if (statement instanceof rasta.lang.nodes.FunctionDeclNode decl) {
                Binding binding = new Binding(decl.name(), scope.frame,
                        scope.frame.allocateSlot(decl.name()), false);
                if (spawnDepth > 0) {
                    scope.frame.hasMutable = true;
                }
                scope.add(binding, i);
                plan.primary.put(decl, binding);
            } else if (statement instanceof rasta.lang.nodes.EnumDeclNode decl) {
                Binding typeBinding = new Binding(decl.name(), scope.frame,
                        scope.frame.allocateSlot(decl.name()), false);
                if (spawnDepth > 0) {
                    scope.frame.hasMutable = true;
                }
                scope.add(typeBinding, i);
                plan.primary.put(decl, typeBinding);
                List<Binding> variantBindings = new ArrayList<>();
                for (String variant : decl.variants()) {
                    Binding binding = new Binding(variant, scope.frame,
                            scope.frame.allocateSlot(variant), false);
                    scope.add(binding, i);
                    variantBindings.add(binding);
                }
                plan.enumVariants.put(decl, variantBindings);
            } else if (statement instanceof rasta.lang.nodes.StructDeclNode decl) {
                Binding binding = new Binding(decl.name(), scope.frame,
                        scope.frame.allocateSlot(decl.name()), false);
                if (spawnDepth > 0) {
                    scope.frame.hasMutable = true;
                }
                scope.add(binding, i);
                plan.primary.put(decl, binding);
            } else if (statement instanceof rasta.lang.nodes.UnionDeclNode decl) {
                Binding binding = new Binding(decl.name(), scope.frame,
                        scope.frame.allocateSlot(decl.name()), false);
                if (spawnDepth > 0) {
                    scope.frame.hasMutable = true;
                }
                scope.add(binding, i);
                plan.primary.put(decl, binding);
            }
        }
        return plan;
    }

    private RastaNode compileStatements(rasta.lang.nodes.ExprNode[] statements, Scope scope, BlockPlan plan) {
        RastaNode[] nodes = new RastaNode[statements.length];
        for (int i = 0; i < statements.length; i++) {
            RastaNode node = compileExpr(statements[i], scope, i, plan);
            if (RastaDebugger.compileHooksEnabled() && statements[i].line() > 0) {
                node = new DebugStatementNode(node, sourceName, statements[i].line(),
                        statements[i].column());
            }
            nodes[i] = node;
        }
        return new ExecBlockNode(nodes);
    }

    private RastaNode compileScopedBlock(rasta.lang.nodes.BlockNode block, Scope parent, int position) {
        Scope child = new Scope(parent, parent.frame, false, position);
        BlockPlan plan = planBlock(block, child);
        return compileStatements(block.statements(), child, plan);
    }

    private static boolean[] frameCopyPlan(FrameLayout frame) {
        List<Boolean> flags = new ArrayList<>();
        for (FrameLayout current = frame; current != null; current = current.parent) {
            flags.add(current.hasMutable);
        }
        boolean[] plan = new boolean[flags.size()];
        for (int i = 0; i < plan.length; i++) {
            plan[i] = flags.get(i);
        }
        return plan;
    }

    private FunctionTemplate compileFunction(String name, String[] params, rasta.lang.nodes.BlockNode body,
            Scope enclosing) {
        FrameLayout layout = new FrameLayout(enclosing.frame);
        Scope functionScope = new Scope(enclosing, layout, true, -1);
        List<Binding> paramBindings = new ArrayList<>();
        for (int i = 0; i < params.length; i++) {
            String param = params[i];
            Binding binding = new Binding(param, layout, -1, false, i);
            functionScope.add(binding, -1);
            paramBindings.add(binding);
        }
        BlockPlan plan = planBlock(body, functionScope);
        boolean previousHasReturn = currentFunctionHasReturn;
        boolean previousHasTry = currentFunctionHasTry;
        int previousSpawnDepth = spawnDepth;
        currentFunctionHasReturn = false;
        currentFunctionHasTry = false;
        spawnDepth = 0;
        RastaNode bodyNode = compileStatements(body.statements(), functionScope, plan);
        boolean hasReturn = currentFunctionHasReturn;
        boolean hasTry = currentFunctionHasTry;
        currentFunctionHasReturn = previousHasReturn;
        currentFunctionHasTry = previousHasTry;
        spawnDepth = previousSpawnDepth;
        List<Integer> capturedParams = new ArrayList<>();
        List<Integer> capturedParamSlots = new ArrayList<>();
        for (int i = 0; i < paramBindings.size(); i++) {
            Binding binding = paramBindings.get(i);
            if (binding.captured) {
                ensureSlot(binding);
                capturedParams.add(i);
                capturedParamSlots.add(binding.slot);
            }
        }
        int[] paramIndices = new int[capturedParams.size()];
        int[] paramSlots = new int[capturedParamSlots.size()];
        for (int i = 0; i < paramIndices.length; i++) {
            paramIndices[i] = capturedParams.get(i);
            paramSlots[i] = capturedParamSlots.get(i);
        }
        layout.builder.info(new RastaFunctionMetadata(name, List.of(params), sourceName));
        FrameDescriptor descriptor = layout.build();
        rasta.lang.RastaFunctionRootNode root =
                new rasta.lang.RastaFunctionRootNode(language, name, descriptor, params.length,
                        paramIndices, paramSlots, hasReturn, hasTry, bodyNode);
        CallTarget target = root.getCallTarget();
        try {
            target.call(rasta.lang.RastaFunctionRootNode.INITIALIZE);
        } catch (Throwable ignored) {
            // Eager initialization is an optimization; the first real call retries lazily.
        }
        return new FunctionTemplate(name, params.length, target, layout.capturesParent);
    }

    private RastaNode compileExpr(rasta.lang.nodes.ExprNode raw, Scope scope, int position,
            BlockPlan plan) {
        RastaNode node = compileExprRaw(raw, scope, position, plan);
        if (node != null && raw.line() > 0) {
            node.locatedAt(new RastaSourceLocation(sourceName, raw.line(), raw.column()));
        }
        return node;
    }

    private RastaNode compileExprRaw(rasta.lang.nodes.ExprNode raw, Scope scope, int position,
            BlockPlan plan) {
        if (raw instanceof rasta.lang.nodes.PublicNode pub) {
            return compileExpr(pub.declaration(), scope, position, plan);
        }
        if (raw instanceof rasta.lang.nodes.UseDeclNode) {
            return new LiteralNode(RastaValues.UNIT);
        }
        if (raw instanceof rasta.lang.nodes.LiteralNode literal) {
            return new LiteralNode(literal.value());
        }
        if (raw instanceof rasta.lang.nodes.BitsetLitNode literal) {
            if (!literal.resolved()) {
                throw new RastaPanic("bitset literal was not type checked");
            }
            RastaBitset.Domain domain = literal.enumDomain()
                    ? RastaBitset.Domain.enumDomain(literal.enumName(), literal.enumVariants())
                    : RastaBitset.Domain.range(literal.min(), literal.max());
            rasta.lang.nodes.ExprNode[] rawItems = literal.elements();
            rasta.lang.runtime.RastaNode[] items = new rasta.lang.runtime.RastaNode[rawItems.length];
            for (int i = 0; i < rawItems.length; i++) {
                items[i] = compileExpr(rawItems[i], scope, position, plan);
            }
            return new BitsetLitNode(domain, items);
        }
        if (raw instanceof rasta.lang.nodes.VarNode var) {
            Binding binding = scope.resolve(var.name(), position, false);
            if (binding == null) {
                return new UnresolvedVarNode(var.name());
            }
            int depth = depthAndMark(scope, binding);
            if (depth == 0 && binding.paramIndex >= 0) {
                return new ParamNode(var.name(), binding.paramIndex);
            }
            return new VarNode(var.name(), depth, binding.slot);
        }
        if (raw instanceof rasta.lang.nodes.VarDeclNode decl) {
            Binding binding = plan.primary.get(decl);
            RastaNode init = compileExpr(decl.init(), scope, position, plan);
            return new VarDeclNode(decl.name(), binding.slot, binding.mutable, init);
        }
        if (raw instanceof rasta.lang.nodes.AssignNode assign) {
            Binding binding = scope.resolve(assign.name(), position, false);
            RastaNode value = compileExpr(assign.value(), scope, position, plan);
            if (binding == null) {
                return new AssignNode(assign.name(), 0, -1, false, false, value);
            }
            return new AssignNode(assign.name(), depthAndMark(scope, binding),
                    binding.slot, true, binding.mutable, value);
        }
        if (raw instanceof rasta.lang.nodes.RefNode refNode) {
            return new rasta.lang.runtime.RefNode(
                    compileExpr(refNode.inner(), scope, position, plan));
        }
        if (raw instanceof rasta.lang.nodes.BinaryNode binary) {
            String op = binary.op();
            if ("&&".equals(op)) {
                RastaNode left = compileExpr(binary.left(), scope, position, plan);
                RastaNode right = compileExpr(binary.right(), scope, position, plan);
                return new LogicalAndNode(
                        TruthyNodeGen.create(left, "&&"),
                        TruthyNodeGen.create(right, "&&"));
            }
            if ("||".equals(op)) {
                RastaNode left = compileExpr(binary.left(), scope, position, plan);
                RastaNode right = compileExpr(binary.right(), scope, position, plan);
                return new LogicalOrNode(
                        TruthyNodeGen.create(left, "||"),
                        TruthyNodeGen.create(right, "||"));
            }
            RastaNode left = compileExpr(binary.left(), scope, position, plan);
            RastaNode right = compileExpr(binary.right(), scope, position, plan);
            return switch (op) {
                case "+" -> AddNodeGen.create(left, right);
                case "-" -> SubNodeGen.create(left, right);
                case "*" -> MulNodeGen.create(left, right);
                case "/" -> DivNodeGen.create(left, right);
                case "%" -> ModNodeGen.create(left, right);
                case "==" -> EqualsNodeGen.create(left, right);
                case "!=" -> new NotEqualsNode(EqualsNodeGen.create(left, right));
                case "<", "<=", ">", ">=" -> CompareNodeGen.create(left, right, op);
                case "|", "&" -> new BitsetBinaryNode(op, left, right);
                case "in" -> new BitsetInNode(left, right);
                default -> throw new RastaPanic("unknown operator: " + op);
            };
        }
        if (raw instanceof rasta.lang.nodes.UnaryNode unary) {
            RastaNode operand = compileExpr(unary.operand(), scope, position, plan);
            return switch (unary.op()) {
                case "!" -> NotNodeGen.create(operand);
                case "-" -> NegateNodeGen.create(operand);
                default -> throw new RastaPanic("unknown unary operator: " + unary.op());
            };
        }
        if (raw instanceof rasta.lang.nodes.WhileNode whileNode) {
            TruthyNode condition = TruthyNodeGen.create(
                    compileExpr(whileNode.condition(), scope, position, plan), "while");
            RastaNode body = compileScopedBlock(whileNode.body(), scope, position);
            return new WhileNode(condition, body);
        }
        if (raw instanceof rasta.lang.nodes.ForNode forNode) {
            return compileFor(forNode, scope, position, plan);
        }
        if (raw instanceof rasta.lang.nodes.BreakNode) {
            return new rasta.lang.runtime.BreakNode();
        }
        if (raw instanceof rasta.lang.nodes.ContinueNode) {
            return new rasta.lang.runtime.ContinueNode();
        }
        if (raw instanceof rasta.lang.nodes.IfNode ifNode) {
            TruthyNode condition = TruthyNodeGen.create(
                    compileExpr(ifNode.cond(), scope, position, plan), "if");
            RastaNode thenBranch = compileScopedBlock(ifNode.thenBranch(), scope, position);
            RastaNode elseBranch = ifNode.elseBranch() == null
                    ? null
                    : compileExpr(ifNode.elseBranch(), scope, position, plan);
            return new IfNode(condition, thenBranch, elseBranch);
        }
        if (raw instanceof rasta.lang.nodes.BlockNode block) {
            return compileScopedBlock(block, scope, position);
        }
        if (raw instanceof rasta.lang.nodes.CallNode call) {
            if (call.callee() instanceof rasta.lang.nodes.FieldNode field
                    && "len".equals(field.field()) && call.args().length == 0) {
                Binding methodBinding = scope.resolve("len", position, false);
                if (methodBinding != null && methodBinding.builtin) {
                    RastaNode base = compileExpr(field.base(), scope, position, plan);
                    SlotRef methodRef = slotRef(scope, "len", methodBinding);
                    return new LenCallNode(methodRef, base);
                }
            }
            RastaNode callee = compileExpr(call.callee(), scope, position, plan);
            rasta.lang.nodes.ExprNode[] rawArgs = call.args();
            RastaNode[] argNodes = new RastaNode[rawArgs.length];
            for (int i = 0; i < rawArgs.length; i++) {
                argNodes[i] = compileExpr(rawArgs[i], scope, position, plan);
            }
            return CallNodeGen.create(callee, new ArgumentsNode(argNodes));
        }
        if (raw instanceof rasta.lang.nodes.ReturnNode ret) {
            currentFunctionHasReturn = true;
            return new ReturnNode(compileExpr(ret.value(), scope, position, plan));
        }
        if (raw instanceof rasta.lang.nodes.FunctionDeclNode decl) {
            Binding binding = plan.primary.get(decl);
            FunctionTemplate template = compileFunction(decl.name(), decl.params(), decl.body(), scope);
            return new FunctionDeclNode(decl.name(), template.arity(), template.target(), binding.slot,
                    template.capturesParent());
        }
        if (raw instanceof rasta.lang.nodes.LambdaNode lambda) {
            FunctionTemplate template = compileFunction("lambda", lambda.params(), lambda.body(), scope);
            return new ClosureNode("lambda", template.arity(), template.target(),
                    template.capturesParent());
        }
        if (raw instanceof rasta.lang.nodes.FieldNode field) {
            RastaNode base = compileExpr(field.base(), scope, position, plan);
            Binding methodBinding = scope.resolve(field.field(), position, false);
            SlotRef methodRef = methodBinding == null
                    ? null
                    : slotRef(scope, field.field(), methodBinding);
            return new FieldNode(field.field(), methodRef, base, traitRegistry);
        }
        if (raw instanceof rasta.lang.nodes.TupleNode tuple) {
            rasta.lang.nodes.ExprNode[] rawItems = tuple.items();
            RastaNode[] items = new RastaNode[rawItems.length];
            for (int i = 0; i < rawItems.length; i++) {
                items[i] = compileExpr(rawItems[i], scope, position, plan);
            }
            return new TupleNode(items);
        }
        if (raw instanceof rasta.lang.nodes.StructLitNode struct) {
            RastaNode typeLookup = compileExpr(new rasta.lang.nodes.VarNode(struct.typeName()),
                    scope, position, plan);
            rasta.lang.nodes.ExprNode[] rawValues = struct.values();
            RastaNode[] values = new RastaNode[rawValues.length];
            for (int i = 0; i < rawValues.length; i++) {
                values[i] = compileExpr(rawValues[i], scope, position, plan);
            }
            return new StructLitNode(struct.typeName(), struct.fieldNames(), typeLookup, values);
        }
        if (raw instanceof rasta.lang.nodes.MatchNode match) {
            return compileMatch(match, scope, position, plan);
        }
        if (raw instanceof rasta.lang.nodes.DreadNode dread) {
            rasta.lang.nodes.SpawnNode[] rawSpawns = dread.spawns();
            SpawnNode[] spawns = new SpawnNode[rawSpawns.length];
            spawnDepth++;
            try {
                for (int i = 0; i < rawSpawns.length; i++) {
                    spawns[i] = new SpawnNode(compileScopedBlock(rawSpawns[i].body(), scope, position));
                }
            } finally {
                spawnDepth--;
            }
            return new DreadNode(spawns, frameCopyPlan(scope.frame));
        }
        if (raw instanceof rasta.lang.nodes.QuestionNode question) {
            return new QuestionNode(compileExpr(question.inner(), scope, position, plan));
        }
        if (raw instanceof rasta.lang.nodes.TryNode tryNode) {
            currentFunctionHasTry = true;
            return new rasta.lang.runtime.TryNode(
                    compileExpr(tryNode.inner(), scope, position, plan));
        }
        if (raw instanceof rasta.lang.nodes.UnwrapNode unwrap) {
            return new UnwrapNode(compileExpr(unwrap.inner(), scope, position, plan));
        }
        if (raw instanceof rasta.lang.nodes.IsNode is) {
            return new rasta.lang.runtime.IsNode(compileExpr(is.expr(), scope, position, plan),
                    runtimeTypeSyntax(is.type()), traitRegistry);
        }
        if (raw instanceof rasta.lang.nodes.TraitDeclNode) {
            return new LiteralNode(RastaValues.UNIT);
        }
        if (raw instanceof rasta.lang.nodes.GiveDeclNode give) {
            return compileGive(give, scope, position, plan);
        }
        if (raw instanceof rasta.lang.nodes.EnumDeclNode decl) {
            Binding typeBinding = plan.primary.get(decl);
            List<Binding> variants = plan.enumVariants.get(decl);
            int[] variantSlots = new int[variants.size()];
            for (int i = 0; i < variants.size(); i++) {
                variantSlots[i] = variants.get(i).slot;
            }
            return new EnumDeclNode(runtimeTypeName(decl.name()), decl.variants(),
                    typeBinding.slot, variantSlots);
        }
        if (raw instanceof rasta.lang.nodes.StructDeclNode decl) {
            Binding binding = plan.primary.get(decl);
            return new StructDeclNode(runtimeTypeName(decl.name()), decl.fieldNames(),
                    decl.fieldTypes(), binding.slot);
        }
        if (raw instanceof rasta.lang.nodes.UnionDeclNode decl) {
            Binding binding = plan.primary.get(decl);
            return new UnionDeclNode(runtimeTypeName(decl.name()), decl.variants(), binding.slot);
        }
        throw new RastaPanic("unsupported node: " + raw.getClass().getSimpleName());
    }

    private RastaNode compileFor(rasta.lang.nodes.ForNode forNode, Scope scope, int position,
            BlockPlan plan) {
        RastaNode iterable = compileExpr(forNode.iterable(), scope, position, plan);
        int slot = scope.frame.allocateSlot("for:" + forNode.name());
        Binding loopBinding = new Binding(forNode.name(), scope.frame, slot, false);
        Scope loopScope = new Scope(scope, scope.frame, false, position);
        loopScope.add(loopBinding, -1);
        Scope bodyScope = new Scope(loopScope, scope.frame, false, position);
        BlockPlan bodyPlan = planBlock(forNode.body(), bodyScope);
        RastaNode body = compileStatements(forNode.body().statements(), bodyScope, bodyPlan);
        return new rasta.lang.runtime.ForNode(forNode.name(), slot, iterable, body, traitRegistry);
    }

    private RastaNode compileGive(rasta.lang.nodes.GiveDeclNode give, Scope scope, int position,
            BlockPlan plan) {
        String traitKey = runtimeTraitName(give.traitName());
        rasta.lang.nodes.TraitDeclNode trait = traitDecls.get(traitKey);
        if (trait == null) {
            throw new RastaPanic("unknown trait: " + give.traitName());
        }
        if (!(give.targetType() instanceof rasta.lang.types.TypeSyntax.Named target)
                || !target.args().isEmpty()) {
            throw new RastaPanic("give target must be a named type: "
                    + give.targetType().format());
        }
        Map<String, rasta.lang.nodes.MethodDeclNode> overrides = new LinkedHashMap<>();
        for (rasta.lang.nodes.MethodDeclNode method : give.methods()) {
            overrides.put(method.name(), method);
        }
        List<String> names = new ArrayList<>();
        List<FunctionTemplate> templates = new ArrayList<>();
        for (rasta.lang.nodes.MethodDeclNode traitMethod : trait.methods()) {
            rasta.lang.nodes.MethodDeclNode implementation = overrides.get(traitMethod.name());
            if (implementation == null) {
                implementation = traitMethod;
            }
            if (implementation.body() == null) {
                throw new RastaPanic("give " + give.traitName() + " for " + target.name()
                        + " misses method: " + traitMethod.name());
            }
            templates.add(compileFunction(implementation.name(), implementation.params(),
                    implementation.body(), scope));
            names.add(implementation.name());
        }
        return new GiveDeclNode(traitKey, runtimeRefTypeName(target.name()),
                names.toArray(new String[0]), templates.toArray(new FunctionTemplate[0]),
                traitRegistry);
    }

    private RastaNode compileMatch(rasta.lang.nodes.MatchNode match, Scope scope, int position, BlockPlan plan) {
        if (spawnDepth > 0) {
            // Pattern bindings and literal match slots write into this frame.
            scope.frame.hasMutable = true;
        }
        RastaNode subject = compileExpr(match.subject(), scope, position, plan);
        rasta.lang.nodes.MatchArm[] rawArms = match.arms();
        MatchArm[] arms = new MatchArm[rawArms.length];
        for (int i = 0; i < rawArms.length; i++) {
            rasta.lang.nodes.MatchArm rawArm = rawArms[i];
            Scope armScope = new Scope(scope, scope.frame, false, position);
            LinkedHashMap<String, Binding> bindings = new LinkedHashMap<>();
            collectBindings(rawArm.pattern(), armScope, bindings);
            PatternNode pattern = compilePattern(rawArm.pattern(), armScope, bindings, scope, position,
                    new HashSet<>());
            TruthyNode guard = rawArm.guard() == null
                    ? null
                    : TruthyNodeGen.create(compileExpr(rawArm.guard(), armScope, 0, plan), "match guard");
            RastaNode body = compileExpr(rawArm.body(), armScope, 0, plan);
            arms[i] = new MatchArm(pattern, guard, body);
        }
        return new MatchNode(subject, arms);
    }

    private void collectBindings(RastaPattern pattern, Scope armScope, Map<String, Binding> bindings) {
        if (pattern instanceof RastaPattern.Bind bind) {
            if (!bindings.containsKey(bind.name())) {
                Binding binding = new Binding(bind.name(), armScope.frame,
                        armScope.frame.allocateSlot("pattern:" + bind.name()), false);
                bindings.put(bind.name(), binding);
                armScope.add(binding, -1);
            }
        } else if (pattern instanceof RastaPattern.Tuple tuple) {
            for (RastaPattern item : tuple.items()) {
                collectBindings(item, armScope, bindings);
            }
        } else if (pattern instanceof RastaPattern.Struct struct) {
            for (RastaPattern.Field field : struct.fields()) {
                collectBindings(field.pattern(), armScope, bindings);
            }
        } else if (pattern instanceof RastaPattern.Path path) {
            if (path.args() != null) {
                for (RastaPattern arg : path.args()) {
                    collectBindings(arg, armScope, bindings);
                }
            }
        }
    }

    private PatternNode compilePattern(RastaPattern pattern, Scope armScope, Map<String, Binding> bindings,
            Scope outerScope, int position, Set<String> seenBindings) {
        PatternNode node = compilePatternRaw(pattern, armScope, bindings, outerScope, position,
                seenBindings);
        if (node != null && pattern.line() > 0) {
            node.locatedAt(new RastaSourceLocation(sourceName, pattern.line(), pattern.column()));
        }
        return node;
    }

    private PatternNode compilePatternRaw(RastaPattern pattern, Scope armScope,
            Map<String, Binding> bindings, Scope outerScope, int position, Set<String> seenBindings) {
        if (pattern instanceof RastaPattern.Wildcard) {
            return new WildcardPattern();
        }
        if (pattern instanceof RastaPattern.Bind bind) {
            boolean duplicate = !seenBindings.add(bind.name());
            return new BindPattern(bind.name(), bindings.get(bind.name()).slot, duplicate);
        }
        if (pattern instanceof RastaPattern.Literal literal) {
            int inputSlot = armScope.frame.allocateSlot("pattern:literal");
            return new LiteralPattern(inputSlot,
                    LiteralTestNodeGen.create(new SlotReadNode(0, inputSlot), literal.literal()));
        }
        if (pattern instanceof RastaPattern.Tuple tuple) {
            PatternNode[] items = new PatternNode[tuple.items().size()];
            for (int i = 0; i < items.length; i++) {
                items[i] = compilePattern(tuple.items().get(i), armScope, bindings, outerScope, position,
                        seenBindings);
            }
            return new TuplePattern(items);
        }
        if (pattern instanceof RastaPattern.Struct struct) {
            int size = struct.fields().size();
            String[] names = new String[size];
            PatternNode[] fields = new PatternNode[size];
            for (int i = 0; i < size; i++) {
                RastaPattern.Field field = struct.fields().get(i);
                names[i] = field.name();
                fields[i] = compilePattern(field.pattern(), armScope, bindings, outerScope, position,
                        seenBindings);
            }
            return new StructPattern(runtimeRefTypeName(struct.typeName()), names, fields);
        }
        if (pattern instanceof RastaPattern.Path path) {
            PatternNode[] args = null;
            if (path.args() != null) {
                args = new PatternNode[path.args().size()];
                for (int i = 0; i < args.length; i++) {
                    args[i] = compilePattern(path.args().get(i), armScope, bindings, outerScope, position,
                            seenBindings);
                }
            }
            SlotRef constantRef = null;
            if (path.parts().size() == 1 && !"Err".equals(path.parts().get(0)) && path.args() == null) {
                String name = path.parts().get(0);
                Binding binding = outerScope.resolve(name, position, false);
                constantRef = binding == null
                        ? SlotRef.unresolved(name)
                        : slotRef(outerScope, name, binding);
            }
            java.util.List<String> parts = new ArrayList<>(path.parts());
            if (parts.size() == 2) {
                parts.set(0, runtimeRefTypeName(parts.get(0)));
            }
            return new PathPattern(parts, constantRef, args);
        }
        throw new RastaPanic("unsupported pattern syntax");
    }
}
