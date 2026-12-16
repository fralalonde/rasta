# marley

**Status: reserved word. Not live in bootstrap v0. Parser rejects it and points here.**

Wordplay: Bob Marley. Tuff Gong label. Records, riddims, message. "Marley pulls records."

## Leading candidate — package registry / resolver

Companion to `jah`:

- **Marley** = registry + publish + resolve (the label that presses and ships records)
- `jah` = local build tool (the studio)
- Dependencies in KDL `Jahfile`; `jah add` asks Marley for versions; lockfile pins them
- `jah publish` presses a record to Marley
- Release version comes from git tag (versionless until tag), Marley indexes tagged records

Fits the toolchain cleanly: every language needs a package story; no overlap with jah.

## Other candidates

- **REPL**: `marley` opens talk session ("reason with I"). Nice, tiny, easy later.
  Could be `jah marley` or `rastac marley` instead of top-level word.
- **Test runner**: riddims as tests, `jah test` plays them. Weak: test is clear; marley too broad.
- **GC**: Marley collects. Funny, but GC runs and you don't; nobody names a GC out loud.
- **Stdlib**: `livity` is better for stdlib (see [glossary.md](glossary.md)).

## Lean

Package registry/dependency resolver + publishing under `marley`. Keep `jah` for local
build/run. Maybe `marley` REPL as a bonus subcommand. Decide after `jah add`/lockfile design.

## More wordplay on the shelf

| Word | Candidate |
|---|---|
| `livity` | standard library / runtime mode |
| `ital` | pure/no-side-effect stdlib subset |
| `reasoning` | compiler diagnostics / error explanations |
| `riddim` | IR / bytecode |
| `dub` | optimizer pass (dubs the riddim) |
| `soundclash` | benchmark / test tournament |
| `groundings` | test suite / discussion docs |
| `babylon` | unsafe / Java interop boundary |
| `zion` | native target / pure Rasta backend |
| `I-and-I` | self / unary identity? use sparingly |

Reserve only what has a real concept. No word salad.
