<p align="center">
  <picture>
    <source media="(prefers-color-scheme: light)" srcset="assets/brand/lockup-light.svg">
    <img src="assets/brand/lockup.svg" alt="Scorium - JVM implementation (JDK)" width="480">
  </picture>
</p>

# Scorium

[![Status](https://img.shields.io/badge/status-pre--1.0-8EDDFF?style=flat-square)](./CHANGELOG.md)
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

```scor
@base_port = 8000

server {
    host = localhost
    port = base_port + 80
    timeout = 5s
    enabled = true
}

for i = 1, 3 do
    worker {
        name = worker-$i
        index = i
    }
end
```

A beginner writes ordinary data and never touches the programmable layer.
An advanced user adds logic without migrating to another file format --
see [Scorium's design principle](https://github.com/Scorium-lang/scorium-spec)
for why that's the language's whole point, not an incidental feature.

## Usage

```java
import io.github.scoriumlang.scorium.*;

String source = """
    server {
        port = 8080
        timeout = 5s
        enabled = true
    }
    """;

Document doc = Parser.parse(source, ParseOptions.DEFAULT);
List<Entry> entries = Eval.evaluate(doc, EvalOptions.DEFAULT);
// entries.get(0) is an Entry.NodeEntry("server", null, [...], span)

System.out.println(Format.format(doc, new FormatOptions(4)));
// canonical formatting, byte-identical to every other Scorium implementation
```

Handling errors -- every thrown exception carries a real `code()`, not just
a message to pattern-match:

```java
try {
  Eval.evaluate(doc, EvalOptions.DEFAULT);
} catch (EvalException e) {
  if (e.code().equals("scorium::eval::division_by_zero")) {
    // handle it
  }
}
```

See [`docs/EMBEDDING.md`](./docs/EMBEDDING.md) for the full walkthrough
(host functions/values, schema validation, includes, sandbox limits) and
[`examples/`](./examples) for runnable code, including
[`examples/embedding`](./examples/embedding) (`./gradlew
:examples:embedding:run`).

## Status

**Feature-complete for the non-Lua language core, pre-1.0.** Lexer,
parser, AST, evaluator, canonical formatter, schema validator, and CLI
(`check`/`parse`/`fmt`/`eval`) are all implemented, verified against the
full vendored `scorium-spec` `0.2.1` conformance corpus (55/56 fixtures;
the remaining one requires a Lua VM and is capability-skipped, matching
`scorium-js`/`scorium-go`). `kotlin-ext` adds idiomatic Kotlin extension
functions and a schema-builder DSL. See
[`docs/ROADMAP.md`](./docs/ROADMAP.md) for what's next, and
[`scorium-spec`](https://github.com/Scorium-lang/scorium-spec) for the
normative language definition every implementation, including this one,
conforms to.

## Modules

- `core` -- lexer, parser, AST, evaluator, canonical formatter, the
  entry/value types, and the `Load`/`IncludeResolver` embedding facade.
  Pure Java 21, zero runtime dependencies beyond the JDK.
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

`scorium-jvm` implements Scorium language version `0.2.1`, verified
against `scorium-spec`'s vendored conformance corpus the same way every
other implementation is. No `script {}` (Lua) execution is planned yet --
see
[`scorium-spec`'s conformance-levels spec](https://github.com/Scorium-lang/scorium-spec/blob/main/spec/07-conformance-levels.md)
for why that split exists and remains an open, evidence-driven decision
across the whole family, not something this port decides unilaterally.

## Contributing

See [CONTRIBUTING.md](./CONTRIBUTING.md).

## Security

See [SECURITY.md](./SECURITY.md) and report vulnerabilities privately as
described there.

## Licensing

Logos and hero artwork by [Fi3w0](https://github.com/Fi3w0) are licensed
separately under [Creative Commons Attribution-NonCommercial-ShareAlike
4.0 International](./assets/brand/LICENSE) (CC BY-NC-SA 4.0). See the
[brand assets](./assets/brand/README.md) for variants and attribution.
This artwork license does not apply to implementation code or specification text.

Scorium is source-available, **not OSI-approved open source**. See
[LICENSE](./LICENSE), [COMMERCIAL.md](./COMMERCIAL.md),
[CONTRIBUTOR_TERMS.md](./CONTRIBUTOR_TERMS.md), and
[TRADEMARKS.md](./TRADEMARKS.md).
