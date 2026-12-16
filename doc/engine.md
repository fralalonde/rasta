# Engine

What runs today. Blunt.

## Stack

- JDK 25 target (release 21 bytecode for libs; built/tested on JDK 25)
- GraalVM Truffle `truffle-api` 25.0.5.1 (DSL processor for language registration)
- Polyglot `Context` host embed. Plain shaded jars for CLIs.
- Maven 4.0.0-rc-7 inside `jah` (embedded via `MavenCling`)
- JUnit 5 for engine tests

## rasta-lang

```
RastaLanguage (@TruffleLanguage.Registration)
  parse(ParsingRequest) -> Lexer -> Parser -> BlockNode AST
  returns RastaRootNode.getCallTarget()
RastaRootNode
  Env + Builtins.install + program.evalIn(env) + auto-call zero-arg main()
  result crosses polyglot edge via RastaValues.toInterop (Nada = TruffleObject marker)
```

- AST nodes live in `rasta.lang.nodes`, extend Truffle `Node`, carry `@Child`/`@Children`.
- Evaluation is a **bootstrap tree-walk** over lexical `Env` maps, not Truffle frames yet.
  Nodes are stateless, safe enough for dread child execution.
- `RastaFunction` = closure (`params`, `BlockNode`, captured `Env`) or builtin lambda.
  Calls catch internal `ReturnSignal` (not a Clot).
- `RastaClot extends AbstractTruffleException` = guest-visible Clot. CLI maps to `clot: msg`.
- `DreadNode` snapshots env per spawn, runs `SpawnNode` on `Executors.newThreadPerTaskExecutor`
  with named virtual threads, waits all futures, unwraps Clot from `ExecutionException`.
- Parser errors `RastaSyntaxException` and runtime Clots are guest exceptions; CLI catches
  `PolyglotException` and prints `clot: ...`.

## jah

- `rasta.jah.kdl`: hand-rolled KDL subset parser (comments, strings, numbers, bools, args,
  props, children) for `Jahfile`.
- `JahProject`: maps KDL tree to project metadata + deps + props. Used by `jah run/check`.
- `rasta.jah.maven.KdlModelParser implements org.apache.maven.api.spi.ModelParser`:
  Maven 4 SPI. Registered via `META-INF/services/org.apache.maven.api.spi.ModelParser`,
  `META-INF/sisu/javax.inject.Named`, and Maven 4 DI index
  `META-INF/maven/org.apache.maven.api.di.Inject`.
- `jah build`: bundles Maven 4 `conf/maven-system.properties`, creates temp `maven.home`,
  calls `new MavenCling().run(args, System.in, out, err, true)`. `-B` batch. Passes goals
  through. Needs `.mvn/` dir as Maven 4 root marker (`jah new` makes it).
- Fat jars: shade plugin, `Multi-Release: true`, services/sisu/DI resources appended.
  `polyglotimpl.DisableClassPathIsolation=true` in CLI mains because shaded jar drops
  `module-info` (class-path isolation sniffs modules). Fixed names via `finalName`.

## Versionless

- Root + module POMs version `0.0.0-SNAPSHOT` placeholder.
- `me.qoomon:maven-git-versioning-extension` 9.12.3 in `.mvn/extensions.xml`.
- Config `.mvn/maven-git-versioning-extension.xml`: tag `vX.Y.Z` → `X.Y.Z`;
  branch/rev → `${commit.short}${dirty.snapshot}`. No git → untouched placeholder.
- Artifact names fixed: `jah/target/jah.jar`, `rastac/target/rastac.jar`,
  `rasta-lang/target/rasta-lang.jar`.

## Known bootstrap gaps (ordered)

1. No HM inference/checker — runtime type Clots only.
2. Env maps instead of Truffle frames/DSL specializations; no PE/compilation yet.
3. No bytecode generation; `rastac` front-end only.
4. No collections/structs/loops/imports; recursion only.
5. `valahala`/`ref`/`selecta`/`marley` reserved, unimplemented.
6. Closures shared across dreads can mutate captured `vary`; direct spawn assignments
   are snapshot-isolated. Do not share mutable state.
7. KDL subset: no raw strings, no slashdash, no type annotations.
8. `jah build` requires Maven plugin download first time (Central). Engine is local.
