# Roadmap

The cross-language roadmap lives in `scorium-spec/ROADMAP.md`. This
document records this port's own status and near-term build order; it
will grow into the fuller shape `scorium-go`'s/`scorium-rs`'s/
`scorium-js`'s `docs/ROADMAP.md` already has once there's more to say.

## Status

Early scaffold only. The Gradle multi-module layout (`core`, `schema`,
`cli`, `kotlin-ext`), Java 21 toolchain, Spotless-enforced formatting, and
CI are in place. The language core -- lexer, parser, AST, evaluator,
canonical formatter -- has not been ported yet, so nothing here parses or
evaluates a `.scor` file.

## Near-term build order

1. Lexer, parser, AST (`core`), ported from `scorium-go`.
2. Evaluator (`core`).
3. Canonical formatter (`core`).
4. Conformance harness (`schema`'s test source set) against
   `scorium-spec`'s vendored `0.2.1` corpus -- values/evaluation/
   diagnostics/formatter/sandbox categories first.
5. Schema module (`Schema`/`NodeSchema` builders and validation), then
   extend the harness to cover the `schema/` fixture category and the
   full 56-fixture corpus.
6. CLI (`check`/`parse`/`fmt`/`eval`, matching the shared tooling
   contract).
7. `kotlin-ext`'s extension functions and schema DSL, examples, and a
   full documentation pass (`docs/EMBEDDING.md`, `docs/DIAGNOSTICS.md`,
   `docs/SECURITY.md`, `docs/API_STABILITY.md`).
8. A high-level load facade and `IncludeResolver`, matching the other
   three ports' conventions.
9. Release automation (tag + GitHub Release on a `PACKAGE_VERSION` bump,
   matching `scorium-go`'s process). Maven Central publishing is a
   separate, later, deliberately deferred task.

## What this port does not include yet

`script {}` (Lua) execution -- deliberately deferred with the rest of the
non-Rust family; see `scorium-spec/spec/07-conformance-levels.md`. Maven
Central publishing, an async/coroutine API, and anything else not listed
above.
