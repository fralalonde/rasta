# Modules — design draft

Status: **discussion draft** (2026-12-18). Not implemented. Update this file as decisions
are made and keep [roadmap.md](roadmap.md) in sync.

## Goals

- Support multi-file programs and reusable libraries without breaking single-file Rasta.
- Give the standard library a clean namespace instead of root-level builtin bindings.
- Make imports explicit enough that tools (`jah check`, LSP, debugger) can build a
  complete module graph and report precise errors.
- Leave room for package dependencies, versioned module artifacts, and eventually hot
  module replacement.
- Keep semantics understandable to readers of a single file: no hidden mutable globals.

## Strawman proposal

These are the recommendations to discuss first; the open questions below decide the
final syntax and semantics.

1. **File-based modules.** Each `.rasta` source file is a module. A source root (for a
   project, derived from `Jahfile`; for a single file, the file itself) maps relative
   paths to module paths: `src/math/vector.rasta` is `math.vector` (or the chosen path
   separator). Directories need no `mod` declaration boilerplate unless the design later
   needs visibility barriers.
2. **Root module.** In a single-file program the file is the root module and keeps the
   current behavior: top-level statements execute in order, and `main` runs if defined.
   In a project the configured entry module is the root; library modules export items
   and do not run top-level side effects at import time beyond constant initialization.
3. **Visibility.** Private by default. `pub` exposes a declaration to importers; a later
   `pub(crate)`/package-only form can be considered when there is a real need. Variants
   and struct fields follow their type's visibility unless explicitly marked.
4. **Explicit imports.** `use` imports named items, for example a module path and item
   list; aliases and grouped imports can come later. Avoid wildcard imports initially.
   Importing a module should not import its private bindings transitively.
5. **Declarations and order.** Items inside a module are order-independent (functions,
   types, constants). Top-level bindings retain sequential evaluation for executable
   modules. Mutual recursion between functions/types is allowed; cyclic value
   initialization is rejected with a clear error.
6. **Cycles.** Type and function references may cross modules when a cycle can be
   resolved without an initialization cycle. Value-initialization cycles are errors. A
   module cannot import itself through a cycle that has no base initialization.
7. **Standard library namespace.** A separate `std` tree is imported explicitly; a tiny
   compiler-owned core remains ambient. Existing builtins either move to std modules or
   remain compiler intrinsics with std wrappers, so `print`, `len`, etc. keep working
   while user modules can shadow/import names predictably.
8. **Packages.** A `Jahfile` describes source roots and dependencies. Dependency modules
   are addressed under package/namespace names, with dependency versions recorded in the
   package manifest/lockfile later. The module graph is compiled/checked as a unit.
9. **Tooling.** Modules carry stable IDs and source spans in the compiler, LSP, debugger,
   and future bytecode artifacts. Diagnostics name the module, file, line, and column.

## Decisions still open

- **Syntax:** module path separator and import form; whether module declaration blocks
  are needed alongside files; how to refer to current/root/sibling modules.
- **Visibility granularity:** fields/variants defaults; package-private versus module-only;
  re-exports.
- **Initialization:** whether library modules allow top-level executable statements at
  all, or only declarations/constants; how cyclic constant initialization is diagnosed.
- **`main` resolution:** entry module only, or allow an explicitly designated entry
  function/module in `Jahfile`.
- **Package names:** whether dependency modules use package names, aliases, or a
  registry/namespace prefix.
- **Single-file compatibility:** whether a single file has an implicit module name and
  whether `use` of stdlib works there.
- **Tests:** co-located test files/modules, `test` blocks, or a test root convention.
- **Build artifacts:** how the module graph maps to bytecode/IR files and version IDs for
  later hot swap.

## Non-goals for v1

- Open classes/inheritance (language-wide: no inheritance).
- Dynamic module discovery at runtime.
- Remote module loading and hot swap (later roadmap stage).
- Complex re-export/glob systems before a concrete library requires them.

## First implementation slice

Once the syntax questions above are settled, the smallest useful slice is:

1. Parse `use` and visibility annotations without changing runtime behavior.
2. Build a module graph from `Jahfile`/source root and resolve item references.
3. Type-check one imported user module from a single-file root (or two project modules).
4. Emit duplicate/private/missing-import diagnostics with source locations.
5. Add stdlib namespace plumbing so a `std` module can be imported the same way as a user
   module.
6. Cover single-file compatibility, cyclic values, and visibility in tests.
