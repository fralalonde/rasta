# Editors and debugging

Rasta ships two official editor integrations: a VS Code extension and an IntelliJ IDEA
plugin. Both launch `jah serve` for language-server features and `jah debug` for
debugging. This chapter explains installation, settings, and the shared debugging
workflow.

## Before installing

Install Rasta from the latest release and make sure `jah` is available on your `PATH`, or
configure the editor's Rasta settings with an absolute path to the installed `jah`
executable.

Release assets include:

- `rasta-vscode-<version>.vsix` for VS Code.
- `rasta-intellij-<version>.zip` for IntelliJ IDEA.

Each platform archive also contains the VSIX, and the Linux archive embeds the IntelliJ
plugin zip. The full reference for both integrations lives in the
[editors documentation](https://github.com/fralalonde/rasta/blob/main/doc/editors.md).

## VS Code

The `rasta-vscode` extension requires VS Code 1.90 or newer and the
[KDL extension](https://marketplace.visualstudio.com/items?itemName=kdl-org.kdl)
`kdl-org.kdl` 2.1.3, declared as a VSIX dependency. It provides:

- `.rasta` syntax highlighting, comments, and language configuration,
- KDL association for `Jahfile` and `Jahfile.kdl`,
- diagnostics, semantic tokens, completion, hover, and Ctrl-click definition through
  `jah serve`,
- a Run action for Rasta files containing `fn main()`,
- DAP debugging through `jah debug`.

Install the VSIX from a release or platform archive:

```sh
code --install-extension rasta-vscode-X.Y.Z.vsix
```

You can also install it from the VS Code Command Palette with **Extensions: Install from
VSIX...**. If `jah` is outside `PATH`, configure these settings:

```json
{
  "rasta.languageServer.command": "/absolute/path/to/jah",
  "rasta.languageServer.args": ["serve"],
  "rasta.run.command": "/absolute/path/to/jah",
  "rasta.debug.command": "/absolute/path/to/jah"
}
```

For extension development, open `rasta-vscode/` in VS Code and press F5 to launch an
extension development host. Packaging a local VSIX uses:

```sh
bin/rasta scripts/package_vsix.rasta vX.Y.Z dist
```

## IntelliJ IDEA

The `rasta-intellij` plugin uses IntelliJ's platform LSP and DAP APIs. It provides `.rasta`
syntax highlighting and comments, diagnostics, completion, hover, Ctrl-click definition,
semantic tokens, a Run Rasta File action and Run configuration, and native DAP debugging
through `jah debug`.

The release package targets IntelliJ IDEA Ultimate 2026.2 or newer (`since-build 262`),
where the platform DAP launch API is available. Building the plugin against an IntelliJ
IDEA Ultimate 2024.3 SDK produces the legacy variant (`since-build 243`). The plugin
depends on `com.intellij.modules.ultimate`.

Install `rasta-intellij-<version>.zip` from the latest release with
**Settings | Plugins | Install Plugin from Disk...**. Settings under
**Settings | Tools | Rasta** configure the `jah` command used by LSP, run, and debug, along
with default debug stop options.

To build the plugin locally from the repository root:

```sh
bin/rasta scripts/build_intellij.rasta vX.Y.Z dist
```

Set `INTELLIJ_HOME` or `IDEA_HOME` when the IDE installation is outside standard paths.

## Debugging

Both editors start the same debug adapter:

```sh
jah debug [file.rasta | dir]
```

`jah debug` accepts an explicit file, a project directory, or serves a program supplied
by a DAP `launch` request. A VS Code launch configuration looks like:

```json
{
  "type": "rasta",
  "request": "launch",
  "name": "Debug Rasta File",
  "program": "${file}",
  "stopOnEntry": true,
  "stopOnPanic": true,
  "stopOnErr": false
}
```

The debugger supports:

- source breakpoints across the entry file and imported user modules,
- stepping with `next`, `stepIn`, `stepOut`, `pause`, and `continue`,
- stopping on entry with `stopOnEntry`,
- stack traces across modules and closures,
- frame locals and captured closure state,
- expression evaluation against the selected frame and top-level functions,
- exception stops with `panic`, `error`, and `all` filters; `stopOnPanic` and `stopOnErr`
  set the initial launch behavior.

Panics and failed `!` unwraps pause under the panic filter; `Err(...)` value creation
pauses under the error filter. Template evaluation supports variables, literals, tuples,
references, arithmetic and comparison operators, string concatenation, field access,
bitset operators, selected builtins such as `len`, `ord`, `succ`, `pred`, and
`discriminant`, and calls to functions visible in the frame or top level.

## Debugger architecture

The debugger lives in `jah` and reuses the Truffle engine. Source-level hooks are installed
only for debug sessions; normal runs and benchmarks stay on the unmodified path. The DAP
server handles initialization, launch, configuration, breakpoints, exception filters,
stack traces, scopes, variables, evaluation, stepping, output, and termination events.
The [debugger reference](https://github.com/fralalonde/rasta/blob/main/doc/debugger.md)
documents the protocol surface and tests.

## Summary

- Install the VS Code VSIX or IntelliJ plugin from release assets or a platform archive.
- Both editors talk to `jah serve` for LSP features and `jah debug` for DAP debugging.
- Configure an absolute `jah` path in settings when it is not on `PATH`.
- Use the shared debugger for breakpoints, stepping, locals, expression evaluation, and
  panic/`Err` stops.

Next, [Project status and roadmap](status-and-roadmap.md) summarizes what is implemented
and what comes next.
