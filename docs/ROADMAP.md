# Roadmap

The cross-language roadmap lives in `scorium-spec/ROADMAP.md`. This
document records this port's own status and near-term build order.

## Status

**Feature-complete for the non-Lua language core**, matching
`scorium-rs`/`scorium-js`/`scorium-go`. Lexer, parser, AST, evaluator,
canonical formatter, schema validator, and CLI (`check`/`parse`/`fmt`/
`eval`) are all implemented in `core`/`schema`/`cli`, verified against
the full vendored `scorium-spec` `0.2.1` conformance corpus (55/56
fixtures; the one remaining fixture requires a Lua VM and is
capability-skipped, matching every non-Rust implementation). `kotlin-ext`
provides idiomatic Kotlin extension functions and a schema-builder DSL
over `core`/`schema`, with no logic of its own. `Load.file`/`Load.source`
and `IncludeResolver` round out parity with the other three ports.
`examples/` and this documentation set are in place. No `script {}` (Lua)
execution -- see "What this port does not include yet" below.

## Build order (completed)

1. Lexer, parser, AST (`core`), ported from `scorium-go`.
2. Evaluator (`core`).
3. Canonical formatter (`core`).
4. Conformance harness (`schema`'s test source set) against
   `scorium-spec`'s vendored `0.2.1` corpus.
5. Schema module (`Schema`/`NodeSchema` builders and validation),
   extending the harness to the full 56-fixture corpus.
6. CLI (`check`/`parse`/`fmt`/`eval`, matching the shared tooling
   contract).
7. `kotlin-ext`'s extension functions and schema DSL, examples, and a
   full documentation pass (this file, `docs/EMBEDDING.md`,
   `docs/DIAGNOSTICS.md`, `docs/API_STABILITY.md`, `SECURITY.md`).
8. A high-level load facade (`Load`/`LoadedScorium`) and
   `IncludeResolver`, matching the other three ports' conventions --
   built ahead of a concrete consumer, on explicit request rather than
   observed friction (an exception to this roadmap's own evidence-first
   default elsewhere in the family, not a new default way of working).
9. Release automation (tag + GitHub Release on a `PACKAGE_VERSION` bump,
   matching `scorium-go`'s process) -- in place in `.github/workflows/
   ci.yml`.

## Next up

- A real external consumer, the same way AquaTTY exercises `scorium-go`
  -- most of this port's newer surface (`schema`, `Load`,
  `IncludeResolver`, `kotlin-ext`) has had none yet; see
  `docs/API_STABILITY.md`'s stability tiers.
- Maven Central publishing, once there's a concrete reason to prioritize
  the GPG signing / namespace verification work it requires.

## What this port does not include yet

`script {}` (Lua) execution -- deliberately deferred with the rest of the
non-Rust family; see `scorium-spec/spec/07-conformance-levels.md`. Maven
Central publishing, an async/coroutine API, and anything else not listed
above.
