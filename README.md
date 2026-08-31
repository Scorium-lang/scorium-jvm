# Scorium

[![Status](https://img.shields.io/badge/status-early%20scaffold-8EDDFF?style=flat-square)](./CHANGELOG.md)
[![Source Available](https://img.shields.io/badge/source-available-8EDDFF?style=flat-square)](./LICENSE)
[![GitHub Stars](https://img.shields.io/github/stars/Scorium-lang/scorium-jvm?style=flat-square&logo=github)](https://github.com/Scorium-lang/scorium-jvm/stargazers)
[![GitHub Issues](https://img.shields.io/github/issues/Scorium-lang/scorium-jvm?style=flat-square&logo=github)](https://github.com/Scorium-lang/scorium-jvm/issues)

**Readable on the surface. Programmable when you need it.**

Scorium is a readable, programmable configuration language. It keeps
ordinary configuration declarative while allowing expressions, conditions,
loops, and functions when static data is not enough. **`scorium-jvm` is
its native JVM implementation** -- a Java core with a Kotlin-friendly API,
a peer to `scorium-rs`, `scorium-js`, and `scorium-go`, not a wrapper
around any of them.

## Status

**This is an early scaffold, not yet a working implementation.** The
Gradle multi-module layout, toolchain, formatting/CI enforcement, and
release process are in place; the language core (lexer, parser,
evaluator, formatter) has not been ported yet. See
[`scorium-go`](https://github.com/Scorium-lang/scorium-go) for a complete,
released implementation in the meantime, and
[`scorium-spec`](https://github.com/Scorium-lang/scorium-spec) for the
normative language definition every implementation, including this one,
must eventually conform to.

## Modules

- `core` -- lexer, parser, AST, evaluator, canonical formatter, and the
  entry/value types. Pure Java 21, zero runtime dependencies beyond the
  JDK.
- `schema` -- `Schema`/`NodeSchema` builders and validation, matching
  `scorium-rs`'s `scorium-schema` crate. Depends on `core`.
- `cli` -- the `scorium` command-line tool (`check`/`parse`/`fmt`/`eval`),
  matching the shared tooling contract. Depends on `core` and `schema`.
- `kotlin-ext` -- a thin idiomatic-Kotlin layer (extension functions, a
  schema-builder DSL) over `core`/`schema`. No evaluation or validation
  logic of its own -- "one shared engine, not two."

## Building

```bash
./gradlew build          # compile every module and run its tests
./gradlew spotlessCheck  # verify formatting (google-java-format / ktlint)
./gradlew spotlessApply  # fix formatting automatically
```

Requires JDK 21+ to run Gradle itself; each module's own toolchain also
targets Java 21.

## Language version

`scorium-jvm` targets Scorium language version `0.2.1` once its language
core lands, verified against `scorium-spec`'s vendored conformance corpus
the same way every other implementation is. No `script {}` (Lua)
execution is planned yet -- see
[`scorium-spec`'s conformance-levels spec](https://github.com/Scorium-lang/scorium-spec/blob/main/spec/07-conformance-levels.md)
for why that split exists and remains an open, evidence-driven decision
across the whole family, not something this port decides unilaterally.

## Contributing

See [CONTRIBUTING.md](./CONTRIBUTING.md).

## Security

See [SECURITY.md](./SECURITY.md) and report vulnerabilities privately as
described there.

## Licensing

Scorium is source-available, **not OSI-approved open source**. See
[LICENSE](./LICENSE), [COMMERCIAL.md](./COMMERCIAL.md),
[CONTRIBUTOR_TERMS.md](./CONTRIBUTOR_TERMS.md), and
[TRADEMARKS.md](./TRADEMARKS.md).
