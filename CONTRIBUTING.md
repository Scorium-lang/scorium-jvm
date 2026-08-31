# Contributing to Scorium

Thank you for your interest in contributing to Scorium. This document
covers the practical side of contributing. The legal side is covered in
[CONTRIBUTION_PERMISSION.md](./CONTRIBUTION_PERMISSION.md) and
[CONTRIBUTOR_TERMS.md](./CONTRIBUTOR_TERMS.md); please read both before
opening a pull request.

## Project status and scope

`scorium-jvm` is feature-complete for the non-Lua language core: the
Gradle multi-module layout (`core`, `schema`, `cli`, `kotlin-ext`), lexer,
parser, AST, evaluator, canonical formatter, schema validator, and CLI
are all implemented and pass the full vendored `scorium-spec` `0.2.1`
conformance corpus. See `docs/ROADMAP.md` for what's next, or
`scorium-spec`'s own `ROADMAP.md` for the family-wide plan. `scorium-go`
was this port's primary source of truth during porting (itself a clean
port of `scorium-js`), not `scorium-rs` -- match its structure and
behavior, not Rust's, when extending existing code.

No `script { }` execution is planned yet -- see
`scorium-spec/spec/07-conformance-levels.md` for why that's a deliberate,
not-yet-decided scope boundary shared by every non-Rust implementation, not
a gap to casually fill.

Good first contributions:

- Bug fixes with a regression test.
- New test fixtures that exercise documented behavior.
- Documentation improvements.
- Clearer diagnostic messages.
- A real external consumer exercising `schema`, `Load`, `IncludeResolver`,
  or `kotlin-ext` -- see `docs/API_STABILITY.md`'s stability tiers for
  why that feedback matters most on this port's newer surface.

Please open an issue before large feature work, so the design can be
agreed before you invest time in it. `script { }` execution work in
particular should not be started without that decision being resolved
first -- see the House rules note in this family's other repos.

## How to contribute

1. Fork the repository on GitHub (this is explicitly permitted by
   [CONTRIBUTION_PERMISSION.md](./CONTRIBUTION_PERMISSION.md)).
2. Create a branch whose primary purpose is preparing a contribution back
   to the official project.
3. Make your change. Match the surrounding style; keep packages focused.
4. Add or update tests. Do not weaken tests to make the build pass.
5. Make sure everything passes (see "Verification" below).
6. Open a pull request describing what changed and why.

## Verification

Before submitting, run from the repository root:

```bash
./gradlew spotlessCheck
./gradlew build
```

`spotlessCheck` enforces google-java-format for `.java` sources and
ktlint for `.kt` sources (including `*.gradle.kts` build files); run
`./gradlew spotlessApply` to fix violations automatically. `./gradlew
build` compiles every module, runs its tests, and (via `schema`'s test
source set) runs the full vendored `scorium-spec` `0.2.1` conformance
corpus (55/56 fixtures; one Lua-required case is capability-skipped). The
CI workflow enforces the same, on Linux, macOS, and Windows.

## Code quality expectations

- **No unchecked casts or raw types** in library code (`core`/`schema`)
  unless the invariant is provable and documented.
- **No exceptions swallowed silently.** Every `catch` either rethrows,
  wraps into a `ScoriumException` with a `scorium::*` code, or has a
  comment explaining why the exception is genuinely safe to discard.
- **Documented public API.** Every public class and method carries a
  Javadoc comment.
- **`core` stays dependency-free** beyond the JDK -- a JSON library, a CLI
  framework, or any other dependency belongs in `cli`/`schema`'s test
  source set, never in `core`'s main source set.
- **Deterministic tests.** No network, no reliance on wall-clock time, no
  hidden filesystem assumptions beyond JUnit's `@TempDir`.

## Tests

Unit tests live alongside the code they test (`core/src/test/...`,
`schema/src/test/...`, `cli/src/test/...`, `kotlin-ext/src/test/...`).
The shared language corpus is vendored under
`schema/src/test/resources/conformance/v0.2.1/` and run by
`ConformanceTest`. When you add a feature, add a test that fails without
it.

## Commit messages and history

Write clear commit messages in the imperative mood ("add color darken
method", not "added"). Keep history readable; the maintainers may squash
or rebase before merging.

## Maintainer release process

Update `PACKAGE_VERSION` in `Version.java` (independent of
`SCORIUM_LANGUAGE_VERSION`, the language version this module implements),
and move the release notes into a non-empty
`## [<PACKAGE_VERSION>] - YYYY-MM-DD` section in `CHANGELOG.md`, then merge
or push the release commit to `main`.

Maven Central publishing is a separate, deferred piece of work (heavier
than crates.io/npm -- GPG signing, namespace verification). Until that
lands, releases are tag + GitHub Release only, the same way `scorium-go`
works: once formatting and tests pass, CI checks whether a
`v<PACKAGE_VERSION>` GitHub Release already exists, and if not creates
that tag (at the release commit) and a GitHub Release whose body is
copied from that version's changelog section -- a missing or empty
section fails release creation. Documentation-only pushes and an
unchanged `PACKAGE_VERSION` do not create tags or releases.

## Licensing of contributions

By submitting a pull request, you agree to
[CONTRIBUTOR_TERMS.md](./CONTRIBUTOR_TERMS.md), which grants @fi3w0 the
rights needed to maintain, distribute, relicense, and commercially license
Scorium. Scorium is source-available under PolyForm Strict 1.0.0; it is
**not OSI-approved open source**, and contributors must be comfortable with
that.

## Conduct

Be kind and technical. Assume good faith. Critique the work, not the
person.

---

**Legal notice.** These contribution instructions are initial project
terms. They have not been reviewed by a lawyer.
