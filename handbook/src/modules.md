# Modules

Rasta programs are organized as files. Every `.rasta` file is a module, imports are
explicit, and declarations are private unless exported with `pub`. This chapter explains
module paths, visibility, initialization order, and the bundled `std` namespace.

## One file, one module

A single-file program is the trivial module case:

```rasta
fn main() {
    print("standalone");
}
```

The entry file is the root module. Top-level statements in the root execute in order,
followed by a zero-argument `main` function when present. The compiler still treats the
file as one module with a single module graph.

In a multi-file program, the entry file's directory is the source root. Relative file
paths map to dotted module names:

```text
src/main.rasta           -> root entry module
src/math/vector.rasta    -> math.vector
src/text/format.rasta    -> text.format
```

For a project using `entry "src/main.rasta"` in its `Jahfile`, the source root is `src`.
The `std` namespace is reserved for bundled standard-library modules.

## Declarations and visibility

Declarations are private by default. Prefix a top-level declaration with `pub` to expose it
to importing modules:

```rasta
// examples/helpers/greeting.rasta
pub fn greeting(name: Text) -> Text {
    "one love, " + name
}

fn privateNote() -> Text {
    "kept local"
}
```

`pub` applies to top-level declarations: `fn`, `let`, `mut`, `enum`, `struct`, `union`,
`trait`, `interface`, and `give` declarations. Importing a private item reports a located
visibility error. `pub` and `use` are valid only at module top level.

Non-root library modules contain declarations only: functions, constants, types, traits,
interfaces, and `give` blocks. Top-level executable statements in a library module are
rejected with `library module <name> permits declarations only`. Put executable code in
the root module or inside functions.

## Importing with `use`

Imports name a module and the public items to bring into scope:

```rasta
use helpers.greeting.greeting;
use std.math.square;
```

Grouped imports bring in several items from one module:

```rasta
use std.math.{ square, clamp };
use std.collections.{ List, cons, map };
```

The general forms are:

```rasta
use path.to.module.item;
use path.to.module.{ itemA, itemB };
```

- `use` declarations belong at module top level.
- Imports resolve relative to the entry source root. The first segment `std` resolves
  from the bundled standard-library modules.
- Wildcard imports, aliases, and re-exports are not part of the current module system.
- A missing module reports `cannot find module: path.to.module`.
- A missing item reports `module path.to.module has no item name`.
- Importing a private item reports that the item is hidden in its module.
- Duplicate declarations in the same module report `duplicate definition: name`.

## A two-file program

Create `lib/math.rasta` next to the entry file:

```rasta
// lib/math.rasta
pub struct Vec { x: Int, y: Int }

pub fn add(a: Vec, b: Vec) -> Vec {
    Vec { x: a.x + b.x, y: a.y + b.y }
}

pub fn magnitudeSquared(v: Vec) -> Int {
    v.x * v.x + v.y * v.y
}
```

Import it from `main.rasta`:

```rasta
// main.rasta
use lib.math.{ Vec, add, magnitudeSquared };
use std.math.square;

fn main() {
    let v = add(Vec { x: 1, y: 2 }, Vec { x: 3, y: 4 });
    print(v);                         // Vec { x: 4, y: 6 }
    print(magnitudeSquared(v));       // 52
    print(square(7));                 // 49
}
```

`lib/math.rasta` is the module `lib.math` relative to the entry file's directory. The
imported `Vec` type is nominal and distinct from any other `Vec` declared elsewhere.
Module-qualified runtime identities keep types and traits from separate modules apart,
even when local names match.

## Initialization and identity

Dependency modules are checked and initialized before the modules that import them, in
topological order. Constants and `give` registrations in dependencies run first. Imported
bindings alias the dependency's binding, so functions, types, constants, traits, and
interfaces keep one identity across module boundaries.

Import cycles are rejected with a located diagnostic of the form:

```text
import cycle: a -> b -> a
```

The module loader, type checker, `jah check`, `rastac check`, and LSP diagnostics all
validate the reachable module graph as a unit. An error in a dependency reports using the
dependency's source file and location.

## Bundled `std` modules

The standard library lives under `std` and is imported explicitly:

```rasta
use std.core.unwrapOr;
use std.text.upper;
use std.collections.{ List, cons };
use std.test.assertEqual;
```

Compiler-owned builtins such as `print`, `len`, `panic`, `Err`, `channel`, `atomic`,
`reflect`, `discriminant`, and `javaClass` remain ambient and are available without an
import. The standard library modules are written in Rasta over those builtins, native
Text methods, and the Java bridge. The [Standard library](standard-library.md) chapter
describes each module.

## Modules in projects and tests

`Jahfile` selects the project entry (`entry "src/main.rasta"` by default). `jah run` and
`jah check` resolve imports from the entry file's source root, while `rasta run` and
`rasta check` use the same loader. `jah test` runs each test file as an ordinary module
root, so tests can import the code under test with normal `use` declarations.

Editor features use the same module graph: completion, hover, definition navigation, and
diagnostics resolve imported symbols and report visibility errors.

## Current scope and future work

The current module system provides file-based modules, explicit `use` imports, `pub`
visibility, dependency ordering, qualified identities, cycle diagnostics, and the bundled
`std` namespace. Package dependencies, versioned module artifacts, re-exports, wildcard
imports, aliases, and hot module replacement remain roadmap work. Keeping imports
explicit makes the current graph easy to analyze and leaves room for those extensions.

## Summary

- Every `.rasta` file is a module; relative paths from the entry file map to dotted module
  names.
- Declarations are private unless marked `pub`.
- `use module.item;` and `use module.{a, b};` import public items at module top level.
- Dependencies initialize before importers; cycles and visibility errors are reported with
  source locations.
- The bundled standard library resolves under the `std` namespace.

Next, [Standard library](standard-library.md) tours the bundled modules.
