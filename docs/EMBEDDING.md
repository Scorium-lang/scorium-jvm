# Embedding Scorium

`scorium-jvm` is the native JVM implementation for parsing, evaluating,
and formatting `.scor` configuration -- a Java 21 core with a
Kotlin-friendly API. It implements the same versioned language contract
as every conforming Scorium implementation.

## The pipeline

```text
source text
  -> Parser.parse -> typed AST (Document)
  -> Eval.evaluate -> ordered entries (List<Entry>)
  -> validate / inspect / apply (host decides)
```

Parsing and formatting do not access the filesystem. Evaluation accesses
it only when the document contains `include`, under the configured
include policy. Scorium does not mutate application state; only host
functions can perform host-defined effects.

`Load.file`/`Load.source` (see step 8) combine parse + evaluate for the
common case; the two steps are also available separately, as shown below.

## Dependencies

Not yet published to Maven Central -- depend on a `core.jar`/`schema.jar`
built locally (`./gradlew :core:jar :schema:jar`) or a Git submodule/
`includeBuild` until publishing lands (see `docs/API_STABILITY.md`).

```java
import io.github.scoriumlang.scorium.*;
```

## 1. Parse

```java
String source = """
    server {
        port = 8080
        enabled = true
    }
    """;

Document doc = Parser.parse(source, new ParseOptions("config.scor"));
```

The returned `Document` is the exported AST -- `Item`/`Expr` are sealed
interfaces, one record per variant (`Item.LeafDecl`, `Item.NodeDecl`,
`Expr.IntLit`, `Expr.Binary`, ...); use a `switch` pattern match to
inspect one. Integer literals use `long`, Java's native signed 64-bit
range. Spans (`SourceSpan`) are **char-indexed** (UTF-16 code units,
since Java `String` is natively UTF-16) -- unlike `scorium-go`'s
byte-indexed spans, no conversion pass is needed to match the tooling
contract's UTF-16 LSP-style positions.

`Parser.parse` throws `ParseException`/`LexException` (both
`ScoriumException`) with a `code()` of `scorium::lex::*` or
`scorium::parse::*` on failure:

```java
try {
  Parser.parse("port = 8*2", ParseOptions.DEFAULT);
} catch (ScoriumException e) {
  System.out.println(e.code() + ": " + e.getMessage());
}
```

Diagnostic codes are stable API. Message text is intended for people and
may improve between releases.

## 2. Evaluate

```java
List<Entry> entries = Eval.evaluate(doc, EvalOptions.DEFAULT);
```

`Entry` is a sealed interface, one record per kind:

```java
sealed interface Entry {
  record LeafEntry(String key, Value value, SourceSpan span) implements Entry {}
  record NodeEntry(String name, String header, List<Entry> children, SourceSpan span) implements Entry {}
  record IncludeEntry(String path, SourceSpan span) implements Entry {}
  record HostCallEntry(String name, List<Value> args, Value result, SourceSpan span) implements Entry {}
}
```

`HostCallEntry` appears only for a standalone call to a *host*-registered
function used as a full statement (not part of an assignment) --
matching `scorium-rust`'s `Entry::HostCall`. A call to a Scorium `fn`
this way produces no such entry, only what the `fn` body itself emits.

Do not immediately convert entries to a map unless duplicate keys and
repeated nodes have a deliberate policy in your application.

### Values

```java
sealed interface Value {
  record IntValue(long value) implements Value {}
  record FloatValue(double value) implements Value {}
  record BoolValue(boolean value) implements Value {}
  record NilValue() implements Value {}
  record StringValue(String value) implements Value {}
  record ColorValue(int r, int g, int b, int a) implements Value {}
  record DurationValue(double amount, DurationUnit unit) implements Value {}
  record ListValue(List<Value> items) implements Value {}
}
```

Pattern-match with `switch` to read one. **Do not use record-derived
`equals()`/`hashCode()`** for Scorium's `==` semantics, ordering, or
value comparison -- they get `NaN`/`-0.0` wrong and can't cross-compare
Int/Float. Use `Values.runtimeEquals(a, b)` and `Values.compare(op, a,
b)` (`<`/`>`/`<=`/`>=` per `BinOp`) instead; see `Value.java`'s doc
comment for why.

`kotlin-ext` adds `asIntOrNull()`/`asStringOrNull()`/etc. Kotlin
extension functions over `Value` as sugar for this same pattern match.

## 3. Register host capabilities

Values and functions are passed per evaluation, via `EvalOptions`'s
builder:

```java
EvalOptions options = EvalOptions.builder()
    .hostFunction("double", args -> {
      if (!args.isEmpty() && args.get(0) instanceof Value.IntValue(long n)) {
        return new Value.IntValue(n * 2);
      }
      throw new RuntimeException("double() expects an integer");
    })
    .hostValue("environment", new Value.StringValue("production"))
    .build();

List<Entry> entries = Eval.evaluate(doc, options);
```

Scorium `fn` definitions take priority over same-named host functions.
An exception thrown inside a host function is wrapped as
`scorium::eval::type_error`.

Every host function is a capability granted to the configuration. Prefer
pure functions, validate arguments, and do not expose process, network,
secret, or unrestricted filesystem access by accident.

`kotlin-ext` adds an `evalOptions { ... }` lambda-with-receiver DSL over
the same builder.

## 4. Validate against a schema

```java
import io.github.scoriumlang.scorium.schema.*;

Schema schema = Schema.builder()
    .node("server", NodeSchema.builder()
        .requiredKey("host", BuiltinType.STRING)
        .requiredKey("port", BuiltinType.INTEGER)
        .key("timeout", BuiltinType.DURATION)
        .key("enabled", BuiltinType.BOOLEAN)
        .build())
    .build();

ValidationResult result = schema.validate(entries);
if (result.isValid()) {
  System.out.println("configuration is valid");
} else {
  for (SchemaException e : result.errors()) {
    System.out.println(e.format());
  }
}
```

`validate` collects **every** problem, not just the first. Each
`SchemaException` extends `ScoriumException` (a `scorium::schema::*`
code matching `scorium-rs`'s `scorium-schema` crate exactly, a
structured span) and adds a Levenshtein-based typo `suggestion()` for
unknown nodes/keys.

### Built-in value types

`BuiltinType.STRING`, `INTEGER`, `FLOAT`, `BOOLEAN`, `COLOR`, `DURATION`,
`ANY`. `FLOAT` accepts an `int` value too (it's promoted, matching
`scorium-rust`'s numeric-widening rule). `ListType.of(valueType)` checks
each element. `ANY` accepts any typed value.

### Custom host-defined types

```java
ValueType percentage = CustomType.of("percentage", value -> {
  if (value instanceof Value.IntValue(long n) && n >= 0 && n <= 100) {
    return CustomType.Result.OK;
  }
  return CustomType.Result.reject(
      "expected a percentage 0..100, found " + Values.typeName(value));
});
Schema schema = Schema.builder().key("opacity", percentage).build();
```

> Scope note. A custom type validates a **value that already parsed** as
> one of Scorium's core literals -- it does not add new lexer syntax.

`kotlin-ext` adds a `schema { node("x") { requiredKey(...) } }` DSL and
a `custom(name) { value -> ... }` helper over this same API.

### Duplicate-key policy

```java
NodeSchema.builder()
    .key("port", BuiltinType.INTEGER)
    .duplicateKeyPolicy(DuplicateKeyPolicy.LAST_WINS) // default is ERROR; also FIRST_WINS
    .build();
```

## 5. Includes

Set `baseDir` to the directory containing the entry file:

```java
EvalOptions options = EvalOptions.builder()
    .baseDir("/srv/example/config")
    .includePolicy(new IncludePolicy(true, false))
    .build();
```

The default `IncludePolicy` (`IncludePolicy.DEFAULT`) enables includes
but denies absolute paths, textual `..` traversal, and symlink escapes
outside `baseDir`. Included files resolve their own includes relative to
their own directory. Include cycles are always detected.

`include` currently uses Java's synchronous `Files.readString`, so
evaluate off a latency-sensitive request path (a background thread, or
during configuration loading) if that matters for your host.

### Non-filesystem includes

A host whose content isn't (only) on local disk -- addressed by URL, held
in a database, or open as unsaved editor buffers -- can override
`include` resolution entirely by implementing `IncludeResolver` and
setting `EvalOptions.includeResolver(...)`, bypassing `IncludePolicy`'s
containment checks entirely (a resolver owns its own path-safety
policy):

```java
class MyResolver implements IncludeResolver {
  @Override
  public ResolvedInclude resolve(String base, String path) {
    // Combine base and path however your address space works. key
    // identifies the target for cycle detection; base is what nested
    // includes inside it will resolve against next. Throwing denies the
    // include (scorium::eval::include_path_denied).
    return new ResolvedInclude(path, path);
  }

  @Override
  public String load(String key) {
    return myDocumentStore.get(key); // scorium::eval::include_io on a thrown exception
  }
}

EvalOptions options = EvalOptions.builder().includeResolver(new MyResolver()).build();
```

`IncludePolicy.enabled()` still gates `include` on or off either way.

## 6. Resource limits

```java
EvalOptions options = EvalOptions.builder()
    .sandbox(new SandboxOptions(100_000, 64))
    .build();
```

`SandboxOptions.DEFAULT` is 1,000,000 total loop iterations and 256
nested Scorium function calls per evaluation. A limit applies to the
whole evaluation, including included files and nested blocks.

There are no script instruction or Lua-memory options because this
module does not execute `script { }`.

## 7. Format

```java
String canonical = Format.format(doc, new FormatOptions(4));
String compact = Format.format(doc, new FormatOptions(2));
```

Formatting is deterministic and idempotent, and declared byte-identical
across every conforming Scorium implementation for the same input and
options. Raw script bodies are preserved byte-for-byte.

## 8. The Load facade

`Load.file`/`Load.source` combine steps 1 and 2 for the common case:

```java
LoadedScorium loaded = Load.file("config.scor", EvalOptions.DEFAULT);
// loaded.document(), loaded.entries()
```

`Load.file` defaults `EvalOptions.baseDir` to the file's own directory
when the caller hasn't set one, so relative `include`s resolve as
expected without extra ceremony. `kotlin-ext` adds `Path.loadScorium()`
and `String.loadScoriumSource()` extension functions over the same two
methods.

## Safe configuration updates

A host can implement transactional reloads with the staged API:

1. parse and evaluate the new source;
2. validate every entry against application requirements (step 4 above);
3. keep the old configuration if any step fails;
4. compare the old and new entry trees;
5. apply changes only after successful validation.

## Public API at a glance

| Export | Purpose |
| --- | --- |
| `Parser.parse`, `ParseOptions` | Source to typed AST |
| `Eval.evaluate`, `EvalOptions` | AST to ordered entries |
| `Format.format`, `FormatOptions` | AST to canonical source |
| `Load.file`, `Load.source`, `LoadedScorium` | Parse + evaluate in one call |
| `Version.SCORIUM_LANGUAGE_VERSION` | Implemented language revision |
| `Document`, `Item`, `Expr` and related types | AST inspection |
| `Entry`, `Value` | Evaluation output |
| `IncludePolicy`, `IncludeResolver`, `ResolvedInclude`, `SandboxOptions` | Host policy |
| `HostFunction` | Host call contract |
| `ScoriumException`, `LexException`, `ParseException`, `EvalException` | Diagnostic error types |
| `schema.Schema`, `schema.NodeSchema`, `schema.SchemaException`, `schema.CustomType`, `schema.ListType` | Schema validation |
| `kt.evalOptions`, `kt.schema`, `kt.*OrNull` extensions | `kotlin-ext`'s Kotlin sugar |
