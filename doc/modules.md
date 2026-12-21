# Modules

Status: **implemented v1** (2026-12-19). Keep [roadmap.md](roadmap.md) in sync.

## Goals

- Support multi-file programs and reusable libraries without breaking single-file Rasta.
- Give the standard library a clean namespace alongside ambient compiler intrinsics.
- Make imports explicit enough that tools (`jah check`, LSP, debugger) can load and check
  the module graph and report precise errors.
- Leave room for package dependencies, versioned module artifacts, and eventually hot
  module replacement.
- Keep semantics understandable to readers of a single file: no hidden mutable globals.

## Module model

1. **File-based modules.** Each `.rasta` source file is one module. The source root is the
   entry file's parent directory (for a project using `entry "src/main.rasta"`, the root
   is `src`). Relative paths map to dotted module names: `src/math/vector.rasta` is
   `math.vector`.
2. **Root module.** Single-file programs keep the existing behavior: top-level statements
   execute in order, then zero-arg `fn main()` runs when defined. The entry module is the
   root; dependency modules initialize before the root.
3. **Library modules.** Non-root modules contain declarations only: `fn`, `let`/`mut`
   constants, `enum`, `struct`, `union`, `trait`, `interface`, and `give`. Top-level
   executable statements are rejected with
   `library module <name> permits declarations only`.
4. **Visibility.** Declarations are private by default. `pub` exposes a top-level
   declaration to importers: `pub fn`, `pub let`/`mut`, `pub enum`, `pub struct`,
   `pub union`, `pub trait`, `pub interface`, and `pub give`. Struct fields are read
   through values; enum variants are reached through the imported enum type name
   (`Color.Green`); trait/interface methods are reached through values and traits.
5. **Explicit imports.** Imports name a module and one or more items:

   ```rasta
   use math.vector.add;
   use math.vector.{ Vec, scale };
   use std.math.square;
   ```

   `use` and `pub` are top-level declarations. Imports resolve relative to the entry source
   root; the first segment `std` resolves from the bundled standard-library tree. Wildcard
   imports, aliases, and re-exports wait for a concrete library need.
6. **Declaration order and initialization.** Dependency modules are checked and initialized
   before importers in topological order. Constants and `give` registrations initialize in
   that order; imported bindings alias the dependency's slot, so imported functions, types,
   constants, traits, and interfaces keep their single identity across modules.
7. **Cycles.** v1 rejects import cycles with a located
   `import cycle: module.a -> module.b -> module.a` diagnostic. Function/type cycles can
   be added later once initialization ordering has an explicit multi-phase model.
8. **Standard library namespace.** Bundled modules live under `std` and are imported
   explicitly, for example `use std.math.square;`. Compiler-owned core builtins (`print`,
   `len`, `panic`, `Err`, `channel`, `atomic`, `javaClass`, `reflect`) remain ambient.
   The bundled standard library now covers `core`, `math`, `collections`, `text`, `io`,
   `fs`, `os`, `time`, `sync`, and `testing`; see [stdlib.md](stdlib.md).
9. **Packages and tooling.** `Jahfile` selects the entry file, and `jah run`, `jah check`,
   `jah test`, `jah eval`, `rasta` direct execution, and LSP diagnostics share the same
   module loader and type checker. The module graph reachable from the entry is validated as a unit with source
   names on every diagnostic.

## Diagnostics

- `use wants module.item` / `use only at module top level`
- `pub only at module top level` / `pub applies to declarations`
- `cannot find module: math.vector`
- `module math.vector has no item add`
- `item hidden in module math.vector is private`
- `duplicate definition: add`
- `import cycle: a -> b -> a`
- `library module math.vector permits declarations only`

Non-root module types and traits carry module-qualified runtime identities (for example
`math.vector.Vec`), so private declarations in separate modules never collide.

## Implemented slices

- [x] Parser/AST support for `use` (single and grouped items) and `pub` visibility.
- [x] Module graph loader from the entry file/source root and bundled `std` resources.
- [x] Topological dependency checking with module-qualified types, traits, interfaces,
  gives, functions, constants, enums, unions, and structs.
- [x] Unified runtime root compilation with dependency-order initialization and imported
  aliases to dependency slots.
- [x] Located diagnostics for missing modules/items, private items, duplicate definitions,
  cycles, nested module syntax, and executable statements in library modules.
- [x] Single-file compatibility preserved as the trivial root module.
- [x] `rasta`, `jah run`/`check`/`eval`/`test`, and LSP diagnostics use the module graph.
- [x] Broad test coverage in `rasta-lang` (`ModulesTest`), `rasta-cli`, `jah`, and
  `rasta-lsp`.

## Future work

- Re-exports, aliases, and grouped/wildcard conventions only when a library needs them.
- `pub(crate)`/package-only visibility and orphan/coherence rules for distributed traits.
- Explicit package dependencies and versioned module artifacts.
- Co-located tests and a test-root convention with `jah test`.
- Multi-phase initialization for function/type-only module cycles.
