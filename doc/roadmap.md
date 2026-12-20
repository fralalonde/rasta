# Roadmap

Last updated: 2026-12-20

**Current focus:** local actors and supervision. Language core, modules, standard library
v0, bitsets, the debugger/DAP foundation, VS Code and IntelliJ editor integrations, and the
asdf plugin are complete: pattern coverage, generic types (`Option<T>`, `Box<T>`, recursive
`List<T>`), traits/interfaces, `try`/`?`/`!` error flow, static foreign-call error unions,
exhaustive `Err` handling, explicit `ref T` cells, structured runtime call stacks/source
spans, loop control/iteration, file-based modules with `use`/`pub` visibility, import graph
validation, enum/range bitsets with companion tag bridging, bundled `std` modules (`core`,
`math`, `collections`, `text`, `io`, `fs`, `os`, `time`, `sync`, `test`), `jah test`,
Ctrl-click definitions, and `jah debug` DAP debugging in VS Code and IntelliJ are live.
Next is local actors and supervision. The initial Rust native FFI v1 bridge is kept in
place and parked for offline review; its plan stays documented below.

Language core first. Everything else depends on stable modules, types, errors, and runtime
semantics. This file is the living tracker: move items when they land and amend the order
when measurements or user feedback change it.

## Working order

1. **Language core**
2. **Modules**
3. **Standard library v0**
4. **Debugger**
5. **Local actors and supervision**
6. **Rust native FFI** (parked for review)
7. **Distribution**
8. **Versioned modules and hot swap**

## 1. Language core — complete

The foundation already landed: Hindley-Milner inference, optional annotations,
let-polymorphism, recursion placeholders, numeric promotion, anonymous unions with joins
and `is` narrowing, declared unions/enums/structs/tuples, `Err`/`!`, dynamic FFI values,
pattern typing, and located expected/got diagnostics.

- [x] HM inference, unification, occurs check, let-generalization
- [x] Optional annotations on bindings, functions, structs, and union payloads
- [x] Union joins/subtyping and `is` narrowing, including mutable widening
- [x] Pattern payload/arity/duplicate checks and per-arm narrowing
- [x] Exhaustiveness and unreachable-arm diagnostics for closed subjects (`Bool`, `()`,
  enums, declared unions, structs, tuples, `Err`). Open subjects (`Int`, `Text`,
  untyped parameters, `Dynamic`) keep runtime fallback.
- [x] Validated release/development installers and rsdk-compatible version directories
- [x] Generic type declarations: optional `<T, ...>` parameters on `struct` and `union`
  (`union Option<T> { Some(T), None }`, `struct Box<T> { value: T }`, recursive
  `union List<T> { Nil, Cons(T, List<T>) }`), parameter template resolution, arity checks,
  inferred constructor/field/pattern instantiation, and instantiated pattern coverage.
  Generic `enum` parameters wait until enum variants can carry payloads.
- [x] Trait/contract declarations and bounds for generic code: `trait`, `give`,
  required/default methods, `fn f<T: Show + Measure>` rigid bounds, call-site satisfaction
  diagnostics, and duplicate/ambiguity/signature checks.
- [x] Interfaces as explicit dynamic value types: bodyless method sets, `give Interface for
  Type`, expected-boundary coercion, `Display | ()` narrowing, method dispatch, and `is`
  checks. Generic `give` targets and bytecode fat handles/monomorphization remain future
  work with modules/backend.
- [x] Error-flow completion: `try` early-return propagation with inferred/annotated error
  unions, `?` canonical RuntimeException catch, `!` unwrap, static foreign-call error
  unions for known `javaClass(...)` handles, and exhaustive `Err` coverage/narrowing.
- [x] Explicit `ref T` cells (`ref expr`, `.get()`, `.set(value)`), invariant reference
  types, identity equality, closure capture sharing, and documented dread snapshot vs.
  explicit shared-cell mutability rules.
- [x] Runtime call stacks and richer diagnostic spans: sourced runtime nodes, structured
  `RastaPanic` locations/frames/locals, Truffle frame capture, CLI stack output, interop
  members for tooling, and dread child frame preservation.
- [x] Loop control and iteration ergonomics: `break`/`continue` in `while`/`for`, immutable
  loop-scoped bindings, tuple element joins/narrowing, and the trait/interface iterator
  protocol `next(self) -> T | ()` with generic bound support and located diagnostics.
- [x] Bitsets: `bitset of Enum` and `bitset of min..max` with compact word masks, inferable
  enum literals, expected-type range/empty literals, `in`/`|`/`&`/`-`/equality, `for`
  iteration, display, and companion union tag enum bridging.

Exit criterion met: generic data types, contracts, error propagation, and flow rules are
specified and covered by tests, with examples that need no private runtime tricks.

## 2. Modules — complete

- [x] Review and finalize [doc/modules.md](modules.md), covering module identity,
  visibility, imports, cycles, package layout, and the standard-library namespace.
- [x] Parser/AST support for `use` imports (single/grouped) and `pub` visibility.
- [x] Compiler resolver and module graph from the entry file/source root and `Jahfile`.
- [x] Module-aware diagnostics: duplicate definitions, missing modules/items, private items,
  import cycles, nested syntax, and executable statements in library modules.
- [x] Keep single-file Rasta programs working as the trivial single-module case.
- [x] Explicit imports in v1; re-exports and aliases wait for a concrete library need.
- [x] Bundled `std` namespace plumbing with the initial `std.math` module.

Exit criterion met: a multi-file project imports a user library and a `std` module with
clear visibility and cycle errors, and `jah check`, `rastac check`, and LSP diagnostics
validate the module graph as a unit.

## 3. Standard library v0 — complete

Keep it small, explicit, and documented. Every module uses modules, generics, and error
unions where available. See [stdlib.md](stdlib.md).

- [x] `core`: option/result helpers (`T | ()`, `Err<E>`), generic identity/transform helpers.
- [x] `math`: integer arithmetic, min/max/clamp, parity, and power helpers.
- [x] `collections`: persistent generic `List<T>`, `Map<K, V>`, and `Set<T>`.
- [x] `text`: native Text methods (trim/case/search/replace/substring/index/repeat),
  `split`/`join`, `parseInt`, explicit `substring` bounds errors.
- [x] `io` and `fs`: `println`/`eprintln`/raw writes, `readLine`, explicit
  `Err<IOException>` file read/write/append, existence/type/mkdir/delete helpers.
- [x] `os`/`time`: environment, cwd/home/line separators, CPU count, millis/nanos clocks,
  checked sleep.
- [x] `sync`: channel and atomic constructors/send/receive/value/add/increment wrappers.
- [x] Testing support: `std.test` assertions and `jah test` discovery/runner.

Exit criterion: real CLI/file-processing programs use `std` modules with documented core
builtins and explicit error unions. Deferred refinements are tracked in
[stdlib.md](stdlib.md): generic trait iterators, bounded/selectable channels, cancellation,
richer process args, and broader collection/text APIs.

## 4. Debugger — complete

- [x] Stable source locations and call stacks through evaluator frames.
- [x] DAP server (`jah debug`) with breakpoints, `next`/`stepIn`/`stepOut`/`continue`,
  `pause`, and `stopOnEntry`.
- [x] Stop-on-panic and stop-on-`Err`/failed-unwrap controls (`panic`, `error`, `all`
  filters and launch options).
- [x] Locals, captured closure state, expression evaluation, and watch-compatible DAP
  `evaluate` requests.
- [x] VS Code integration through the Rasta debug configuration provider, adapter
  descriptor, and debugger contribution.

Exit criterion met: breakpoints and stepping work across modules and closures, with
locals and expression evaluation over real values.

## 5. Local actors and supervision — next focus

Start with local, typed actors on the existing virtual-thread/dread/channel runtime.

- [ ] Bounded/unbounded mailboxes, channel close, select/timeouts, backpressure.
- [ ] Typed actor references and protocols; isolated state; no shared mutable frames.
- [ ] Supervision trees: links, monitors, restart strategies, failure propagation.
- [ ] Named registries and lifecycle hooks.
- [ ] Choose and document delivery semantics; start at-most-once with optional acks.
- [ ] Structured `dread` stays for scoped concurrency; actors for long-lived services.
- [ ] Serialization-ready messages, even before distribution.

Exit criterion: a supervised multi-actor service survives child crashes/restarts and can
be tested deterministically.

## 6. Rust native FFI — parked for review

The initial v1 bridge below stays in the tree for offline review. Further ABI design,
handles/ownership refinements, callbacks, and bindings generation are parked until that
review is complete. Keep the current plan for reference.

- [x] ABI specification for stable Rust exports and an explicit boundary type set.
- [x] Handle/ownership model and threading rules; explicit native ownership with `.release()`.
- [x] Rust `Result`/panic mapping into Rasta `Err`/`Panic`.
- [x] Library loading, symbol lookup, and build integration through `Jahfile`.
- [x] Pure functions and opaque handles (`examples/rust-ffi/native`); callbacks stay ahead.
- [x] Bindings/generator experiment deliberately deferred until the ABI proves stable.

Exit criterion met: a real Rust cdylib crate with functions, handles, recoverable errors,
and panic mapping is importable, tested, and packaged in platform archives. Details:
[rust-ffi.md](rust-ffi.md).

## 7. Distribution

- [ ] Message serialization and protocol versioning.
- [ ] Node identity, transport (TCP/TLS), authentication, discovery/reconnect.
- [ ] Location-transparent actor references with explicit partition/failure semantics.
- [ ] Cluster membership and sharding/singletons only when a product requires them.
- [ ] Observability and failure diagnostics across nodes.

Exit criterion: two nodes exchange typed actor messages, survive reconnects, and report
partition failures clearly.

## 8. Versioned modules and hot swap

This depends on modules, a serializable bytecode/IR representation, and stable ABI rules.

- [ ] Stable module identities and versioned bytecode/IR artifacts.
- [ ] Two-version code loading and draining of old code.
- [ ] State migration hooks for actors/supervisors (`code_change` equivalent).
- [ ] Safe rejection of incompatible replacements.
- [ ] Remote deployment/rollback integrated with the build tool.

Exit criterion: a running supervised actor can upgrade its module version while keeping
declared state with explicit migration and rollback.

## Architectural guardrails

- Keep values explicit, errors typed as values (`Err<E>`), and panics for defects.
- Keep module boundaries and versioning in mind before locking serialization/ABI.
- Keep messages serialization-ready from the actor design onward.
- Do not put distributed or hot-swap assumptions into the evaluator before the module and
  bytecode/IR boundaries exist.
- Keep warm-path performance and deterministic benchmark results tracked in
  [performance.md](performance.md).
