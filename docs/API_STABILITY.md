# API stability

**Status: pre-1.0 (`scorium-jvm` is at `0.1.0`).** This document describes
how the JVM *implementation's* API changes over time. It is unrelated to
the Scorium *language* version (`scorium-spec`'s `0.2.1`), which follows
its own scheme (`scorium-spec`'s `spec/00-overview.md`, "Versioning") and
is exposed here as `Version.SCORIUM_LANGUAGE_VERSION`, independent of
`Version.PACKAGE_VERSION`.

## Depend on a tagged version, not a branch

Not yet published to Maven Central (see "Publishing" below); until then,
depend on a specific tagged commit (`v0.1.0`, ...), never a moving branch
ref -- the same discipline this note would otherwise recommend a package
manager enforce for you.

## What a version bump means

This project states its own rule explicitly, matching every other
Scorium implementation's pre-1.0 convention: `0.x` -> `0.(x+1)` MAY break
the public API; `0.x.y` -> `0.x.(y+1)` MUST NOT. Everything `public` in
`core`, `schema`, `cli`, and `kotlin-ext` is the public surface; a
package-private or `private` member carries no compatibility promise at
all, at any version.

## Stability tiers

- **Established** -- `Parser.parse`, `Eval.evaluate`, `Format.format`,
  and their option/exception types, ported from `scorium-go`/`scorium-js`
  and exercised by the full conformance corpus from the start.
- **Newer, less exposed** -- the `schema` package, `Load.file`/
  `Load.source`, `IncludeResolver`, `kotlin-ext`'s extension functions
  and DSLs, and the CLI's `--json` output shapes. Behavior is intentional
  and tested, but has had no external consumer yet.

`scorium.ast/1` (`parse --json`) and the `check --json` diagnostic
envelope are versioned independently as part of
[scorium-spec's tooling contract](https://github.com/Scorium-lang/scorium-spec/blob/main/tooling/README.md)
rather than by this module's own version.

## Deprecation policy

Before removing a public identifier:

1. Add a `@Deprecated` annotation and a Javadoc `@deprecated` tag
   explaining the replacement -- `javac -Xlint:deprecation` and most IDEs
   surface this at every call site.
2. Note the deprecation in `CHANGELOG.md` under `### Deprecated`.
3. Keep it working for at least one further minor version.
4. Remove it in a subsequent minor version, noted under `### Removed`.

## Publishing

Maven Central publishing (GPG signing, namespace verification for
`io.github.scorium-lang`) is a separate, deliberately deferred piece of
work -- see `docs/ROADMAP.md`. Until it lands, releases are tag + GitHub
Release only (`CONTRIBUTING.md`'s "Maintainer release process"), the same
way `scorium-go` worked before any registry publish existed for it.

## Upgrading

- Read `CHANGELOG.md`'s `### Added`/`### Changed`/`### Removed` sections
  for the versions between what you have and what you're moving to.
- Pin an exact tag if you want zero surprises pre-1.0.
- `./gradlew build` fails loudly (a compile error) on a removed or
  renamed identifier; there is no silent runtime breakage from an API
  removal in a statically-typed language.
