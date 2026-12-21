# Project status and roadmap

Rasta is a working language and toolchain in its bootstrap v0 phase. This chapter summarizes
the implemented surface, current limits, and the order of future work. The living tracker
stays in the repository's `doc/roadmap.md`, and the detailed implemented-feature list is in
`doc/current-build.md`.

## Current state

The bootstrap v0 implementation includes:

- A lexer, recursive-descent parser, and located `file:line:col` diagnostics.
- A Truffle execution engine with specialized nodes for arithmetic, calls, closures,
  pattern matching, and control flow.
- Hindley–Milner type inference with optional annotations, let-polymorphism, unions and
  `is` narrowing, generic declarations, traits, interfaces, and exhaustive pattern checks.
- Values, bindings, closures, tuples, structs, enums, declared unions, anonymous unions,
  bitsets, explicit `ref T` cells, and Java FFI.
- Errors as `Err` values with `try`, `!`, and `?`, structured panics with frames and
  locals, and exhaustive error pattern checks.
- File-based modules with explicit `use` imports, `pub` visibility, dependency
  initialization, cycle diagnostics, and bundled `std` modules.
- Structured concurrency with `dread`/`spawn` on virtual threads, snapshots, native
  channels, and atomic counters.
- Runtime reflection over values and type handles.
- `rasta`, `jah`, and `rasta-lsp` command-line tools, with `rasta` as the direct language
  interpreter (files, `-c`/`--command`, stdin REPL) and `jah` owning projects, checks,
  tests, builds, releases, and editor servers via KDL `Jahfile` and embedded Maven 4.
- VS Code and IntelliJ IDEA integrations, an asdf plugin, native executables, and a
  release pipeline with installers and checksums.

## Next focus: local actors and supervision

The next language slice is local actors and supervision on the existing virtual-thread,
`dread`, and channel runtime. The planned direction is:

- typed actor references and protocols with isolated state,
- bounded and unbounded mailboxes, channel close, select/timeouts, and backpressure,
- supervision trees with links, monitors, restart strategies, and failure propagation,
- named registries and lifecycle hooks,
- explicit delivery semantics starting with at-most-once and optional acknowledgements,
- serialization-ready messages prepared for later distribution,
- deterministic testing hooks for supervised services.

`dread` remains the tool for scoped concurrency. Actors are intended for long-lived
services with explicit supervision. The exit criterion for this slice is a supervised
multi-actor service that survives child crashes and restarts and can be tested
deterministically.

## Parked: Rust native FFI

Rust native FFI is a planned extension, parked for offline review. The earlier
implementation was rolled back so the active tree stays portable; the proposed ABI,
boundary values, handle ownership, error/panic mapping, `Jahfile` build integration, and
slice plan remain documented in `doc/rust-ffi.md` and the roadmap. No Rust FFI runtime code
is active in the current release.

## Later work

After local actors and the FFI review:

- **Distribution:** message serialization and protocol versioning, node identity,
  transport with authentication and reconnects, location-transparent actor references with
  explicit partition/failure semantics, membership and sharding when a product needs it,
  and cross-node observability.
- **Versioned modules and hot swap:** stable module identities and versioned bytecode/IR
  artifacts, two-version code loading and draining, state migration hooks for actors and
  supervisors, rejection of incompatible replacements, and deployment/rollback integrated
  with the build tool.
- **Compiler backend:** a JVM bytecode backend, static type erasure to bytecode, and
  `jah` dependency management and packaging on top of the checked model.
- **Performance:** partial-evaluation tuning and feeding static types into lowered nodes,
  with measurements tracked in `doc/performance.md`.
- **Language and library extensions:** generic `give` targets and coherence rules,
  re-exports and aliases if libraries need them, bounded/selectable channels and
  cancellation, richer standard-library text/collection APIs, and compile-time reflection
  for compiler plugins.

## Known limits

The bootstrap v0 release has deliberate limits:

- The runtime interprets through Truffle; there is no standalone bytecode compiler or
  native application emitter yet.
- Enums are closed ordered scalars without payloads; use unions when variants carry data.
  Generic declarations cover `struct` and `union`, while generic `enum` parameters await
  payload support.
- Structs, enums, and unions are final. Inheritance is absent by design; use traits,
  interfaces, and unions for abstraction.
- `give` implementations target non-generic named types in v0; generic targets and
  coherence rules are future work.
- Channels are unbounded and blocking; capacity, close semantics, select, timeouts, and
  cancellation belong to the actor/concurrency work.
- The Java bridge covers public APIs and classes addressable by name; varargs and passing
  composite Rasta values to Java await future work.
- Compile-time reflection for compiler plugins is designed but not implemented.

## Contributing

The repository keeps working code, tests, and documentation together. Before sending a
change, run the test suite with `mvn test`, check examples with `jah check`, and update
the living roadmap when a tracked slice lands. `jah` versioning and release mechanics live
in `doc/jah-release.md`, Rasta's published releases and artifacts live in
`doc/release.md`, and build instructions live in `doc/build.md`.

## License

Rasta is free software: you can redistribute it and/or modify it under the terms of the
GNU General Public License as published by the Free Software Foundation, either version 3
of the License, or (at your option) any later version. Rasta is distributed in the hope
that it will be useful, but without any warranty; without even the implied warranty of
merchantability or fitness for a particular purpose. See the `LICENSE` file in the
repository for the full license text.
