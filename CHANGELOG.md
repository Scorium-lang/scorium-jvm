# Changelog

All notable changes to Scorium are recorded here.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html)
once it reaches 1.0. Until then, the public API may change between minor
versions.

## [Unreleased]

### Fixed

- Non-finite floats (`inf`, `-inf`, `NaN`) no longer crash `eval`, `check`,
  or `$`-interpolation; they display as `inf`, `-inf` and `NaN`.
- Deeply nested input no longer throws `StackOverflowError`. Parentheses,
  lists, call arguments, bodies (node, `fn`, and each `if`, `elseif`, `else`,
  `for` and `while` body, but not their conditions), unary operands and
  binary operands (`1 + 2 + 3` is two levels) nest at most
  `ParseOptions.maxNestingDepth` levels combined (default 256) and fail with
  the new `scorium::parse::nesting_too_deep`, also when a large limit meets a
  small thread stack; long newline runs inside a list no longer recurse in
  the lexer; a `max_function_call_depth` too large for the host stack fails
  with `scorium::eval::call_depth_exceeded`.
- A host function returning `null` (or a value containing `null`) is now
  `scorium::eval::type_error` instead of leaking `null` into entries. A host
  exception without a message reports its class name instead of `null`.
- `EvalOptions.Builder.sandbox(null)` and `includePolicy(null)` restore the
  defaults; `hostFunction`/`hostValue` with a `null` name, function or value,
  and `Parser.parse(null, ...)`, fail at once with a descriptive
  `NullPointerException` instead of a raw one deep inside evaluation.
- `parse --json` spells floats as the shortest plain decimal (`1`,
  `0.0000001`, `100000000000000000000`) like the other ports, not Java's
  `1.0` or `1.0E20`.
- Comments inside an expression or a list (`x = 1 + --[[ c ]] 2`, `[1, -- c`
  then a newline) are accepted and dropped by `fmt` instead of failing to
  parse.
- `fmt` keeps the parentheses of a unary operand that is itself unary
  (`-(-1)`, `not (not x)`; `- -y` used to print as `--y`, a comment) and of
  a comparison used as either operand of another comparison (`(1 == 1) ==
  true`).
- `fmt` drops a blank line directly after `{` or at the start of the file
  (so `"\n\nx = 1"` formats idempotently) and keeps comments that sit right
  before a closing `}`, `elseif`, `else` or `end` instead of deleting them.
  They are recorded in the new `Trivia.closing()`.
- A `script {}` body may contain braces inside Lua strings, long strings and
  comments (`local s = "}"`, `-- }`, `[[}]]`); the body is scanned the way
  scorium-rs scans it. `script {}` still raises
  `scorium::eval::script_error`.
- A `for` loop whose start, stop and step are all integers counts in exact
  64-bit integers: `for i = 9007199254740993, 9007199254740993` runs once
  instead of exhausting the loop budget, and a step that would overflow ends
  the loop. A whole float outside the integer range binds the loop variable
  as a float instead of a clamped integer.
- Include containment: an absolute include path and a symlink that escapes
  the include root are now denied even when `allowParentTraversal` is on; it
  only lets `..` move between directories inside the root. The root is the
  evaluation's starting base directory and stays fixed for nested includes.
  A relative or empty base directory is made absolute first and a filesystem
  root works as the base. A missing target (including a dangling symlink) is
  checked through its nearest existing parent directory: inside the root it
  is `scorium::eval::include_io`, outside it is denied. The file read is the
  canonical path that was checked.
- String `<`, `>`, `<=` and `>=` compare Unicode code points (the same order
  as UTF-8 bytes), not UTF-16 units, so `"😀" > "ﬀ"` is `true` as in the
  other ports.
- The `scorium` CLI always writes UTF-8 to stdout and stderr, whatever the
  platform locale; non-ASCII text in JSON output and diagnostics was mangled
  on non-UTF-8 systems.
- `--json` output has a fixed key order (`type` before `value`, `line`
  before `character`); some objects were built with `Map.of`, whose
  iteration order can change between runs.
- `parse --json` and `eval --json` print exactly one JSON value even on
  failure: a lex, parse, evaluation or read error is reported as the `check
  --json` envelope (`ok: false` plus `diagnostics`) on stdout instead of
  human text on stderr.
- A configured `max_function_call_depth` above the default (256) is
  reachable: `Eval.evaluate` then runs the evaluation on a thread whose
  stack is sized for that depth, so `f(5000)` with a limit of 10000 returns
  instead of failing with `call_depth_exceeded`. If a host thread's stack
  still runs out, the result is `call_depth_exceeded`, never a
  `StackOverflowError`.

### Changed

- A word that starts with a digit but is not exactly a number or a duration
  is now a bare string, as in scorium-rs: `1920x1080`, `10.0.0.1`,
  `2024-01-15` (previously evaluated as `2024 - 1 - 15`), `3270Medium`,
  `1st`, `1.5e3`. An unspaced `1-2` or `1+2` is the bare string `"1-2"`;
  write `1 - 2` for arithmetic. Other squeezed operators (`1*2`, `1==2`) are
  still `scorium::lex::squeezed_operator`.
- `.5` is `Float(0.5)` and `.5s` a half-second duration (scorium-spec §1).
- An integer literal above `9223372036854775807` is the new error
  `scorium::lex::integer_out_of_range` instead of being silently clamped.
  This includes `-9223372036854775808` (the minus is unary); write
  `-9223372036854775807 - 1`.
- `key = value` inside a node body only reassigns a `local` declared in that
  same body (scorium-spec §1, as in scorium-rs). A `local` from an enclosing
  node, or from the function whose body opens the node, is no longer
  overwritten; the leaf is emitted instead. Function parameters and `for`
  loop variables are still never reassigned.

### Added

- Whole-evaluation limits from scorium-spec §3 and §6 in `SandboxOptions`:
  `maxEvalSteps` (default 10,000,000 loop iterations plus Scorium and host
  function calls; `scorium::eval::step_budget_exceeded`), `maxStringBytes`
  (default 16 MiB of UTF-8 for every string produced, host results included;
  `scorium::eval::string_size_exceeded`) and `maxListItems` (default
  1,000,000 items per list, nested lists counted separately;
  `scorium::eval::list_size_exceeded`). The two-argument constructor keeps
  the new limits at their defaults.

## [0.1.0] - 2026-09-01

### Added

- Initial `scorium-jvm` scaffold: a Gradle multi-module layout (`core`,
  `schema`, `cli`, `kotlin-ext`) targeting Java 21, with google-java-format
  and ktlint enforced via Spotless in CI (Linux/macOS/Windows), and
  `PACKAGE_VERSION`/`SCORIUM_LANGUAGE_VERSION` version constants
  distinguished from day one.
- Full language core in `core`, ported from `scorium-go`/`scorium-js`:
  lexer, parser, AST (sealed interfaces + records), evaluator, and
  canonical formatter. Spans are char-indexed (UTF-16 code units), so no
  conversion pass is needed to match the tooling contract's UTF-16
  LSP-style positions.
- `schema` module: `Schema`/`NodeSchema` fluent builders, `ValueType`
  (`BuiltinType`/`ListType`/`CustomType`), duplicate-key policy, header
  validation, and Levenshtein-based typo suggestions for unknown
  nodes/keys -- matching `scorium-rs`'s `scorium-schema` crate.
- Conformance harness (`schema`'s test source set) running the full
  vendored `scorium-spec` `0.2.1` corpus: 55/56 fixtures pass, with the
  one Lua-required fixture capability-skipped, matching
  `scorium-js`/`scorium-go`.
- `cli` module: the `scorium` command (`check`/`parse`/`fmt`/`eval`)
  matching the shared tooling contract -- `check --json`'s diagnostic
  envelope, `parse --json`'s `scorium.ast/1` portable tree, `eval --json`'s
  tagged-value encoding, and exit codes 0/1/2.
- `kotlin-ext`: idiomatic Kotlin extension functions
  (`asIntOrNull`/`asStringOrNull`/etc. over `Value`, `String.parseScorium`,
  `Document.evaluate`, `Path.loadScorium`) and lambda-with-receiver DSLs
  (`evalOptions { ... }`, `schema { ... }`) over `core`/`schema`. No
  evaluation or validation logic of its own.
- `Load.file`/`Load.source` (`core`): a load facade combining parse +
  evaluate, defaulting `EvalOptions.baseDir` to the source file's own
  directory.
- `IncludeResolver` (`core`): a host-supplied alternative to
  filesystem-backed `include "..."` resolution, for content addressed by
  URL, held in a database, or open as unsaved editor buffers -- built
  ahead of a concrete consumer, on explicit request rather than observed
  friction.
- `examples/`: the four canonical `.scor` files shared across every port,
  plus a full runnable embedding example (`examples/embedding`,
  `./gradlew :examples:embedding:run`).
- `docs/EMBEDDING.md`, `docs/DIAGNOSTICS.md`, and `docs/API_STABILITY.md`,
  and a release job in `.github/workflows/ci.yml` that tags and creates a
  GitHub Release on a `PACKAGE_VERSION` bump, matching `scorium-go`'s
  process.

### Fixed

- CLI output (`println`/`printf("...%n")`) used the platform line
  separator, which is `\r\n` on Windows -- breaking the tooling
  contract's requirement for deterministic, platform-independent output.
  Caught by CI on the very first push (`windows-latest` failed,
  `ubuntu-latest`/`macos-latest` passed). All CLI output now emits a
  literal `\n` unconditionally.
