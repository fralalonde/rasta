# Debugger

Rasta ships a Debug Adapter Protocol (DAP) server in `jah debug`. It runs Rasta on the
same Truffle engine with source-level debug hooks enabled, then speaks DAP over
stdin/stdout for VS Code and other DAP clients.

## Starting

```sh
jah debug [file.rasta | dir]
```

`jah debug` accepts an explicit source file or project directory, or serves a program
supplied later in a DAP `launch` request. VS Code starts `jah debug` through the Rasta
debug adapter descriptor and launches the active file or `program` from the debug
configuration. The IntelliJ plugin connects its platform DAP UI and launch provider to
the same `jah debug` process. A VS Code launch configuration looks like:

```json
{
  "type": "rasta",
  "request": "launch",
  "name": "Debug Rasta File",
  "program": "${file}",
  "stopOnEntry": true,
  "stopOnPanic": true
}
```

## Capabilities

- **Breakpoints.** `setBreakpoints` maps source paths to line numbers across the entry
  file and imported user modules. Breakpoints pause before the matching compiled
  statement.
- **Step control.** `next` steps over calls, `stepIn` enters the next call, and
  `stepOut` returns to the caller. `pause` requests a pause at the next statement.
- **Entry.** `stopOnEntry` pauses at the first executable statement in the entry module.
- **Threads and stack.** `threads` reports the main debuggee thread; `stackTrace`
  returns function names, source paths, lines, and columns across modules and closures.
- **Locals and captured closure state.** `scopes` and `variables` expose frame locals,
  parameters, loop bindings, and captured outer locals merged into the active frame.
- **Expression evaluation.** `evaluate` parses a Rasta expression and evaluates it
  against the selected frame and top-level fallback. It supports variables, literals,
  tuples, references, arithmetic/comparison/logical operators, string concatenation,
  struct/tuple/`Err` fields, bitset operators, `len`/`ord`/`succ`/`pred`/`discriminant`,
  lambdas captured in locals, and calls to functions visible in the frame/top-level.
- **Exception stops.** `setExceptionBreakpoints` supports filters `panic` and `error`
  (or `all`). Panic/failed-unwrap and unchecked Java runtime stops show the panic stack;
  the `error` filter pauses when `Err(...)` values are created. Launch options
  `stopOnPanic` and `stopOnErr` set the initial behavior.

## Runtime

- `RastaDebugger` owns breakpoint tables, step mode/depth, pause/resume, and the
  current `Stop` snapshot. It is installed only for a debug session.
- The compiler emits `DebugStatementNode` wrappers only when
  `RastaDebugger.compileHooksEnabled()` is true, keeping normal runs and benchmarks on
  the unmodified path.
- `RastaCallStack.capture` snapshots function names, source locations, frame slots, and
  captured outer locals when a breakpoint, step, or exception pause occurs.
- `DebugExpressionEvaluator` evaluates DAP expressions against captured runtime values.
- `rasta.jah.DapServer` implements initialize/launch/configurationDone, breakpoints,
  exception filters, stack/scopes/variables/evaluate, continue/next/stepIn/stepOut,
  output events, and termination.

## Editor integration

- VS Code registers a Rasta debug configuration provider, debug adapter descriptor
  (`jah debug`), launch attributes (`program`, `stopOnEntry`, `stopOnPanic`,
  `stopOnErr`), and the `rasta.debug.command` setting.
- IntelliJ registers a `platform.dap.debugAdapterSupportProvider`, line and exception
  breakpoint types, a `Rasta` run configuration implementing/using the platform DAP
  launch API, and Debug/Run actions. Settings under **Settings | Tools | Rasta** configure
  the commands and default stop options.

## Tests

`rasta.jah.DapServerTest` drives the framed DAP protocol against a real debuggee:
- breakpoint in an imported module, closure captured locals, locals/variables, evaluate,
  `next`, `stepOut`, `continue`, and program output,
- `stepIn` into a function and `stepOut` back to the caller,
- `stopOnEntry`, panic stops, and `Err(...)` stops with filters.
