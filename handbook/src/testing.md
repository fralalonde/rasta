# Testing

Rasta programs are tested by running test files that use assertions from `std.test`.
The toolchain discovers test files conventionally and reports per-file results. This
chapter covers writing tests, discovery rules, and controlling test output.

## Writing tests

A test is an ordinary Rasta program that uses `std.test` assertions. A typical test file
imports the code under test and checks results in `main`:

```rasta
use std.test.{ assertTrue, assertFalse, assertEqual, assertNotEqual };

fn add(a: Int, b: Int) -> Int {
    a + b
}

fn main() {
    assertTrue(2 + 2 == 4, "math works");
    assertFalse(1 == 2, "inequality works");
    assertEqual(add(20, 22), 42, "add returns the sum");
    assertNotEqual("one", "two", "distinct text");
    print("add tests passed");
}
```

`std.test` exports:

| Function | Behavior |
|---|---|
| `fail(message)` | Panics with `assertion failed: <message>` |
| `assertTrue(condition, message)` | Fails when the condition is false |
| `assertFalse(condition, message)` | Fails when the condition is true |
| `assertEqual(actual, expected, message)` | Fails when values differ |
| `assertNotEqual(actual, expected, message)` | Fails when values are equal |

`assertEqual` compares with `==` and appends the actual and expected values to the
failure message. `assertNotEqual` reports when both values are equal. A failed assertion
unwinds as a panic carrying the assertion message and source location, so the test runner
reports the file as failed.

Tests have access to the full language, modules, and standard library. Use `use` imports
relative to the test file's directory to import modules in the project, or import
`std.*` modules to test library behavior.

## Running tests

The test runner is available through both `rasta test` and `jah test`:

```sh
rasta test                       # discover and run tests in the project or directory
rasta test tests/math_test.rasta # run one test file
jah test                         # discover and run tests from the current project
jah test path/to/test_file.rasta # run one test file
jah test some/directory          # run tests below a directory
```

Discovery rules for a target directory:

- Every `.rasta` file under `tests/` is a test.
- Files elsewhere in the target directory whose names end with `_test.rasta` are tests.
- An explicit file passed to `rasta test` or `jah test` runs regardless of its name.
- Test files run as normal module roots with the usual checks and imports.

For a single project, put tests under `tests/`:

```text
myapp/
  Jahfile
  src/main.rasta
  tests/math_test.rasta
```

Then run them from the project directory:

```sh
jah test
```

Or with the interpreter command:

```sh
rasta test
```

`rasta test` also works in a directory containing test files even without a `Jahfile`, so
it is convenient for quick checks during development.

## Output and exit status

The runner executes each test file and prints its progress. Passing files produce:

```text
ok: tests/math_test.rasta
```

A failing file prints `not ok: <path>` followed by the failure diagnostics, including the
source location of the failed assertion. When every test passes, the summary line is:

```text
irie: 2 tests passed
```

The command exits with status 0 when all tests pass and nonzero when any test fails or a
file has parse or type errors. Test files are checked before execution, so static errors
fail the run without executing the program.

## Testing libraries and standard-library behavior

Because test files use the module system, you can create small fixtures alongside tests
and import them with ordinary `use` declarations. The repository's
`examples/stdlib/` directory contains runnable programs for each standard-library module,
and `examples/stdlib/test.rasta` demonstrates the assertion helpers directly.

```rasta
use std.test.{ assertEqual, assertTrue };
use std.math.{ square, clamp };

fn main() {
    assertEqual(square(7), 49, "square");
    assertEqual(clamp(12, 0, 10), 10, "clamp upper bound");
    assertTrue(square(3) == 9, "square of 3");
}
```

For reusable assertions, remember that `fail` returns `Never`, so you can write helper
functions that call it in branches where an error is a defect.

## Summary

- Write tests as ordinary Rasta programs using `std.test` assertions.
- `rasta test` and `jah test` discover files under `tests/`, files ending in
  `_test.rasta`, or an explicit file or directory.
- Passing files print `ok: <path>`, failures print `not ok: <path>` with diagnostics, and
  a passing run ends with `irie: <n> tests passed`.
- Static checks run before test execution.

Next, [Tooling](tooling.md) describes the command-line tools, project files, and editor
servers.
