# The Rasta Handbook

This handbook is the guided manual for Rasta, a language for the JVM built on
[Truffle](https://www.graalvm.org/latest/graalvm-as-a-platform/language-implementation-framework/).
It explains the language from first principles and shows how the toolchain fits together.

The book is written for people who want to write real Rasta programs. It starts with the
first file, then works through values, types, pattern matching, contracts, modules, the
standard library, structured concurrency, Java interoperability, and the command-line and
editor tools.

## Read the book

The book lives in [`src/`](src/):

- [Introduction](src/introduction.md)
- [Summary and table of contents](src/SUMMARY.md)

If you are viewing this on GitHub, start with the [Introduction](src/introduction.md) and
follow the chapter links. If you prefer a single table of contents, open
[`src/SUMMARY.md`](src/SUMMARY.md).

## Build or publish the book

The sources use [mdBook](https://rust-lang.github.io/mdBook/) so the handbook can be
served or published separately, for example through GitHub Pages:

```sh
mdbook serve handbook
mdbook build handbook
```

The book configuration is in [`book.toml`](book.toml).

## Related documentation

The handbook teaches the language. The shorter reference material stays in the repository
`doc/` directory and in the main [README](../README.md):

- [Language reference](../doc/language.md)
- [Types](../doc/types.md)
- [Errors](../doc/errors.md)
- [Traits and interfaces](../doc/traits.md)
- [Modules](../doc/modules.md)
- [Standard library](../doc/stdlib.md)
- [`rasta` CLI](../doc/rasta.md) and [`jah`](../doc/jah.md)
- [Building from source](../doc/build.md)
- [Rasta releases and artifacts](../doc/release.md)
- [`jah` versioning and release](../doc/jah-release.md)
- [Host runtime](../doc/host.md)
- [Current build](../doc/current-build.md) and [roadmap](../doc/roadmap.md)

Rasta is distributed under the GNU General Public License v3.0 or later. See
[`LICENSE`](../LICENSE).
