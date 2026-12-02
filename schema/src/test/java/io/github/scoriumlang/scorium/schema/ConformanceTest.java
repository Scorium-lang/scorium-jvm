package io.github.scoriumlang.scorium.schema;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import io.github.scoriumlang.scorium.Document;
import io.github.scoriumlang.scorium.DurationUnit;
import io.github.scoriumlang.scorium.Entry;
import io.github.scoriumlang.scorium.Eval;
import io.github.scoriumlang.scorium.EvalOptions;
import io.github.scoriumlang.scorium.Format;
import io.github.scoriumlang.scorium.FormatOptions;
import io.github.scoriumlang.scorium.IncludePolicy;
import io.github.scoriumlang.scorium.ParseOptions;
import io.github.scoriumlang.scorium.Parser;
import io.github.scoriumlang.scorium.SandboxOptions;
import io.github.scoriumlang.scorium.ScoriumException;
import io.github.scoriumlang.scorium.SourceSpan;
import io.github.scoriumlang.scorium.Value;
import io.github.scoriumlang.scorium.Values;
import io.github.scoriumlang.scorium.testfixtures.Json;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Runs scorium-jvm against scorium-spec's vendored {@code 0.2.1} conformance corpus (56 fixtures
 * under {@code src/test/resources/conformance/v0.2.1/}, byte-identical to the originals). This is
 * the real cross-implementation compatibility gate -- every other test in this repo checks this
 * implementation against itself; this checks it against the shared contract every Scorium port must
 * agree on.
 *
 * <p>scorium-jvm declares no capabilities (no Lua), matching scorium-js/scorium-go: a fixture
 * requiring {@code lua} is skipped (reported as an aborted/skipped dynamic test, not a pass or a
 * failure), and a fixture excluding {@code lua} is run normally.
 */
class ConformanceTest {

  private static final Set<String> CAPABILITIES = Set.of();
  private static final List<String> CATEGORIES =
      List.of("values", "evaluation", "diagnostics", "sandbox", "script");

  @TestFactory
  Stream<DynamicTest> conformanceFixtures() throws IOException, URISyntaxException {
    Path root = fixturesRoot();
    List<DynamicTest> tests = new ArrayList<>();
    for (String category : CATEGORIES) {
      Path dir = root.resolve(category);
      if (!Files.isDirectory(dir)) {
        continue;
      }
      try (Stream<Path> files = Files.list(dir)) {
        files
            .filter(f -> f.toString().endsWith(".json"))
            .sorted()
            .forEach(file -> tests.add(fixtureTest(category, file)));
      }
    }
    // Formatter fixtures use a completely different (source-to-source, no tagged values) shape.
    Path formatterDir = root.resolve("formatter");
    if (Files.isDirectory(formatterDir)) {
      try (Stream<Path> files = Files.list(formatterDir)) {
        files
            .filter(f -> f.toString().endsWith(".json"))
            .sorted()
            .forEach(file -> tests.add(formatterFixtureTest(file)));
      }
    }
    // Schema fixtures carry a `schema` description alongside `source`, and assert
    // expect_valid/expect_errors rather than expect/expect_error.
    Path schemaDir = root.resolve("schema");
    if (Files.isDirectory(schemaDir)) {
      try (Stream<Path> files = Files.list(schemaDir)) {
        files
            .filter(f -> f.toString().endsWith(".json"))
            .sorted()
            .forEach(file -> tests.add(schemaFixtureTest(file)));
      }
    }
    tests.sort(Comparator.comparing(DynamicTest::getDisplayName));
    return tests.stream();
  }

  /**
   * The vendored corpus, or the directory named by the {@code scorium.conformance.dir} system
   * property (set from the {@code conformanceDir} Gradle property) to run a newer, unvendored
   * corpus such as a spec branch's {@code conformance/next/} without copying it in.
   */
  private static Path fixturesRoot() throws URISyntaxException {
    String override = System.getProperty("scorium.conformance.dir");
    if (override != null && !override.isBlank()) {
      return Path.of(override);
    }
    URL url = ConformanceTest.class.getResource("/conformance/v0.2.1");
    if (url == null) {
      throw new IllegalStateException(
          "vendored conformance fixtures not found on the test classpath");
    }
    return Path.of(url.toURI());
  }

  // --- eval fixtures (values / evaluation / diagnostics / sandbox) -----------------------------

  private static DynamicTest fixtureTest(String category, Path file) {
    return DynamicTest.dynamicTest(category + "/" + file.getFileName(), () -> runEvalFixture(file));
  }

  private static void runEvalFixture(Path file) throws IOException {
    Json fixture = Json.parse(Files.readString(file));
    if (skipForCapabilities(fixture)) {
      Assumptions.abort("requires a capability scorium-jvm does not declare (no Lua)");
    }

    Path tempDir = null;
    try {
      String sourceText;
      String sourceName;
      String baseDir = null;
      if (fixture.has("files")) {
        tempDir = Files.createTempDirectory("scorium-jvm-conformance-");
        for (Map.Entry<String, Json> e : fixture.get("files").asObj().fields().entrySet()) {
          Path target = tempDir.resolve(e.getKey());
          Files.createDirectories(target.getParent());
          Files.writeString(target, e.getValue().asString());
        }
        sourceName = fixture.get("entry").asString();
        sourceText = Files.readString(tempDir.resolve(sourceName));
        baseDir = tempDir.toString();
      } else {
        sourceText = fixture.get("source").asString();
        sourceName = "<fixture>";
      }

      EvalOptions.Builder builder = EvalOptions.builder();
      if (baseDir != null) {
        builder.baseDir(baseDir);
      }
      applyOptions(builder, fixture);
      List<List<Value>> captured = registerHostOptions(builder, fixture);
      int maxNesting =
          optionInt(fixture, "max_nesting_depth", ParseOptions.DEFAULT_MAX_NESTING_DEPTH);

      List<Entry> actual;
      try {
        Document doc = Parser.parse(sourceText, new ParseOptions(sourceName, maxNesting));
        actual = Eval.evaluate(doc, builder.build());
      } catch (ScoriumException e) {
        if (fixture.has("expect_error")) {
          assertEquals(
              fixture.get("expect_error").get("code").asString(),
              e.code(),
              () -> "wrong diagnostic code (message was: " + e.getMessage() + ")");
          return;
        }
        throw new AssertionError("parse/evaluation failed unexpectedly: " + e.getMessage(), e);
      }

      if (fixture.has("expect_error")) {
        fail(
            "expected error "
                + fixture.get("expect_error").get("code").asString()
                + " but evaluation succeeded: "
                + actual);
      }

      Json expect = fixture.get("expect");
      assertEquals("entries", expect.get("type").asString(), "top-level expect must be `entries`");
      List<Entry> expected = decodeEntries(expect.get("value"));
      assertTrue(
          entriesEqual(expected, actual),
          () -> "entries mismatch:\nexpected " + expected + "\nactual   " + actual);
      if (fixture.has("expect_captured")) {
        List<List<Value>> expectedCalls = new ArrayList<>();
        for (Json call : fixture.get("expect_captured").asArr().items()) {
          expectedCalls.add(
              call.asArr().items().stream().map(ConformanceTest::decodeValue).toList());
        }
        assertEquals(expectedCalls.size(), captured.size(), "number of `capture` calls");
        for (int k = 0; k < captured.size(); k++) {
          List<Value> want = expectedCalls.get(k);
          List<Value> got = captured.get(k);
          assertTrue(
              fixtureValueEquals(new Value.ListValue(want), new Value.ListValue(got)),
              () -> "captured arguments mismatch: expected " + want + ", actual " + got);
        }
      }
    } finally {
      if (tempDir != null) {
        deleteRecursively(tempDir);
      }
    }
  }

  private static boolean skipForCapabilities(Json fixture) {
    if (fixture.has("requires")) {
      for (Json req : fixture.get("requires").asArr().items()) {
        if (!CAPABILITIES.contains(req.asString())) {
          return true;
        }
      }
    }
    if (fixture.has("excludes")) {
      for (Json exc : fixture.get("excludes").asArr().items()) {
        if (CAPABILITIES.contains(exc.asString())) {
          return true;
        }
      }
    }
    return false;
  }

  private static int optionInt(Json fixture, String key, int fallback) {
    if (!fixture.has("options") || !fixture.get("options").has(key)) {
      return fallback;
    }
    return Math.toIntExact(fixture.get("options").get(key).asLong());
  }

  /**
   * Registers {@code options.host_values} and the fixture-only {@code options.host_functions}
   * catalog (conformance/README.md); returns the argument lists {@code capture} receives.
   */
  private static List<List<Value>> registerHostOptions(EvalOptions.Builder builder, Json fixture) {
    List<List<Value>> captured = new ArrayList<>();
    if (!fixture.has("options")) {
      return captured;
    }
    Json options = fixture.get("options");
    if (options.has("host_values")) {
      for (Map.Entry<String, Json> e : options.get("host_values").asObj().fields().entrySet()) {
        builder.hostValue(e.getKey(), decodeValue(e.getValue()));
      }
    }
    if (options.has("host_functions")) {
      for (Json name : options.get("host_functions").asArr().items()) {
        switch (name.asString()) {
          case "capture" ->
              builder.hostFunction(
                  "capture",
                  args -> {
                    captured.add(List.copyOf(args));
                    return new Value.NilValue();
                  });
          case "returns_null" -> builder.hostFunction("returns_null", args -> null);
          default ->
              throw new IllegalArgumentException(
                  "unknown fixture host function `" + name.asString() + "`");
        }
      }
    }
    return captured;
  }

  private static void applyOptions(EvalOptions.Builder builder, Json fixture) {
    if (!fixture.has("options")) {
      return;
    }
    Json options = fixture.get("options");
    builder.sandbox(
        new SandboxOptions(
            optionInt(fixture, "max_loop_iterations", SandboxOptions.DEFAULT.maxLoopIterations()),
            optionInt(
                fixture, "max_function_call_depth", SandboxOptions.DEFAULT.maxFunctionCallDepth()),
            optionInt(fixture, "max_eval_steps", SandboxOptions.DEFAULT_MAX_EVAL_STEPS),
            optionInt(fixture, "max_string_bytes", SandboxOptions.DEFAULT_MAX_STRING_BYTES),
            optionInt(fixture, "max_list_items", SandboxOptions.DEFAULT_MAX_LIST_ITEMS)));

    boolean includesEnabled =
        !options.has("includes_enabled") || options.get("includes_enabled").asBoolean();
    boolean allowParentTraversal =
        options.has("allow_parent_traversal") && options.get("allow_parent_traversal").asBoolean();
    builder.includePolicy(new IncludePolicy(includesEnabled, allowParentTraversal));
  }

  private static void deleteRecursively(Path dir) {
    try (Stream<Path> walk = Files.walk(dir)) {
      walk.sorted(Comparator.reverseOrder())
          .forEach(
              p -> {
                try {
                  Files.delete(p);
                } catch (IOException e) {
                  throw new UncheckedIOException(e);
                }
              });
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  // --- tagged-value / entries decoding -----------------------------------------------------

  private static Value decodeValue(Json json) {
    String type = json.get("type").asString();
    return switch (type) {
      case "int" -> new Value.IntValue(Long.parseLong(json.get("value").asString()));
      case "float" -> new Value.FloatValue(decodeTaggedFloat(json.get("value").asString()));
      case "bool" -> new Value.BoolValue(json.get("value").asBoolean());
      case "nil" -> new Value.NilValue();
      case "string" -> new Value.StringValue(json.get("value").asString());
      case "color" -> decodeColor(json.get("value").asString());
      case "duration" -> decodeDuration(json.get("value").asString());
      case "list" ->
          new Value.ListValue(
              json.get("value").asArr().items().stream()
                  .map(ConformanceTest::decodeValue)
                  .toList());
      default -> throw new IllegalArgumentException("unknown tagged value type `" + type + "`");
    };
  }

  private static double decodeTaggedFloat(String raw) {
    return switch (raw) {
      case "nan" -> Double.NaN;
      case "inf" -> Double.POSITIVE_INFINITY;
      case "-inf" -> Double.NEGATIVE_INFINITY;
      default -> Double.parseDouble(raw);
    };
  }

  private static Value decodeColor(String hex) {
    String digits = hex.startsWith("#") ? hex.substring(1) : hex;
    int r = Integer.parseInt(digits.substring(0, 2), 16);
    int g = Integer.parseInt(digits.substring(2, 4), 16);
    int b = Integer.parseInt(digits.substring(4, 6), 16);
    int a = Integer.parseInt(digits.substring(6, 8), 16);
    return new Value.ColorValue(r, g, b, a);
  }

  private static Value decodeDuration(String text) {
    if (text.endsWith("ms")) {
      return new Value.DurationValue(
          Double.parseDouble(text.substring(0, text.length() - 2)), DurationUnit.MS);
    }
    if (text.endsWith("s")) {
      return new Value.DurationValue(
          Double.parseDouble(text.substring(0, text.length() - 1)), DurationUnit.S);
    }
    if (text.endsWith("m")) {
      return new Value.DurationValue(
          Double.parseDouble(text.substring(0, text.length() - 1)), DurationUnit.M);
    }
    throw new IllegalArgumentException("unrecognized duration unit in `" + text + "`");
  }

  private static List<Entry> decodeEntries(Json arr) {
    List<Entry> result = new ArrayList<>();
    for (Json item : arr.asArr().items()) {
      result.add(decodeEntry(item));
    }
    return result;
  }

  private static final SourceSpan NO_SPAN = new SourceSpan(0, 0);

  private static Entry decodeEntry(Json json) {
    String kind = json.get("kind").asString();
    return switch (kind) {
      case "leaf" ->
          new Entry.LeafEntry(json.get("key").asString(), decodeValue(json.get("value")), NO_SPAN);
      case "node" ->
          new Entry.NodeEntry(
              json.get("name").asString(),
              json.get("header").isNull() ? null : json.get("header").asString(),
              decodeEntries(json.get("children")),
              NO_SPAN);
      case "include" -> new Entry.IncludeEntry(json.get("path").asString(), NO_SPAN);
      default -> throw new IllegalArgumentException("unknown entry kind `" + kind + "`");
    };
  }

  /**
   * Fixture-assertion equality (conformance/README.md): ordinary values compare equal exactly when
   * spec §2's {@code ==} says so, except {@code NaN} matches {@code NaN} here (the one deliberate
   * exception -- a fixture asserting "this produced NaN" needs "did I get the value I expected",
   * not runtime {@code ==}'s "NaN is unordered with everything"). Deliberately lives only here,
   * never in {@code core} or {@code Values} -- see {@link Value}'s own doc comment.
   */
  private static boolean fixtureValueEquals(Value expected, Value actual) {
    if (expected instanceof Value.FloatValue(double ef)
        && actual instanceof Value.FloatValue(double af)) {
      if (Double.isNaN(ef) && Double.isNaN(af)) {
        return true;
      }
      return ef == af;
    }
    if (expected instanceof Value.ListValue(List<Value> el)
        && actual instanceof Value.ListValue(List<Value> al)) {
      if (el.size() != al.size()) {
        return false;
      }
      for (int i = 0; i < el.size(); i++) {
        if (!fixtureValueEquals(el.get(i), al.get(i))) {
          return false;
        }
      }
      return true;
    }
    return Values.runtimeEquals(expected, actual);
  }

  private static boolean entriesEqual(List<Entry> expected, List<Entry> actual) {
    if (expected.size() != actual.size()) {
      return false;
    }
    for (int i = 0; i < expected.size(); i++) {
      if (!entryEqual(expected.get(i), actual.get(i))) {
        return false;
      }
    }
    return true;
  }

  private static boolean entryEqual(Entry expected, Entry actual) {
    return switch (expected) {
      case Entry.LeafEntry(String ek, Value ev, var ignoredSpan) ->
          actual instanceof Entry.LeafEntry(String ak, Value av, var ignoredSpan2)
              && ek.equals(ak)
              && fixtureValueEquals(ev, av);
      case Entry.NodeEntry(String en, String eh, List<Entry> ec, var ignoredSpan) ->
          actual instanceof Entry.NodeEntry(String an, String ah, List<Entry> ac, var ignoredSpan2)
              && en.equals(an)
              && java.util.Objects.equals(eh, ah)
              && entriesEqual(ec, ac);
      case Entry.IncludeEntry(String ep, var ignoredSpan) ->
          actual instanceof Entry.IncludeEntry(String ap, var ignoredSpan2) && ep.equals(ap);
      case Entry.HostCallEntry ignored -> false; // never appears in this corpus
    };
  }

  // --- formatter fixtures -----------------------------------------------------------------

  private static DynamicTest formatterFixtureTest(Path file) {
    return DynamicTest.dynamicTest(
        "formatter/" + file.getFileName(), () -> runFormatterFixture(file));
  }

  private static void runFormatterFixture(Path file) throws IOException {
    Json fixture = Json.parse(Files.readString(file));
    String input = fixture.get("input").asString();
    String expectedOutput = fixture.get("output").asString();
    Document doc = Parser.parse(input, ParseOptions.DEFAULT);
    String actual = Format.format(doc, FormatOptions.DEFAULT);
    assertEquals(expectedOutput, actual);

    // §4 idempotency: re-formatting already-formatted output must reproduce it exactly.
    Document reparsed = Parser.parse(actual, ParseOptions.DEFAULT);
    assertEquals(
        actual, Format.format(reparsed, FormatOptions.DEFAULT), "formatter is not idempotent");
  }

  // --- schema fixtures ---------------------------------------------------------------------

  private static DynamicTest schemaFixtureTest(Path file) {
    return DynamicTest.dynamicTest("schema/" + file.getFileName(), () -> runSchemaFixture(file));
  }

  private static void runSchemaFixture(Path file) throws IOException {
    Json fixture = Json.parse(Files.readString(file));
    Document doc = Parser.parse(fixture.get("source").asString(), ParseOptions.DEFAULT);
    List<Entry> entries = Eval.evaluate(doc, EvalOptions.DEFAULT);
    Schema schema = buildSchema(fixture.get("schema"));
    ValidationResult result = schema.validate(entries);

    if (fixture.has("expect_valid") && fixture.get("expect_valid").asBoolean()) {
      assertTrue(
          result.isValid(), () -> "expected a valid document, got: " + errorSummaries(result));
      return;
    }

    List<Json> expected = fixture.get("expect_errors").asArr().items();
    assertEquals(
        expected.size(),
        result.errors().size(),
        () -> "error count mismatch: " + errorSummaries(result));
    for (int i = 0; i < expected.size(); i++) {
      Json want = expected.get(i);
      SchemaException got = result.errors().get(i);
      String at = " (at index " + i + ")";
      assertEquals(want.get("code").asString(), got.code(), "code mismatch" + at);
      if (want.has("node")) {
        assertEquals(want.get("node").asString(), got.node(), "node mismatch" + at);
      }
      if (want.has("key")) {
        assertEquals(want.get("key").asString(), got.key(), "key mismatch" + at);
      }
      if (want.has("suggestion")) {
        assertEquals(
            want.get("suggestion").asString(), got.suggestion(), "suggestion mismatch" + at);
      }
    }
  }

  private static String errorSummaries(ValidationResult result) {
    return result.errors().stream()
        .map(
            e ->
                e.code()
                    + "(node="
                    + e.node()
                    + ", key="
                    + e.key()
                    + ", suggestion="
                    + e.suggestion()
                    + ")")
        .toList()
        .toString();
  }

  private static Schema buildSchema(Json description) {
    SchemaBuilder builder = Schema.builder();
    if (description.has("allow_unknown_nodes")
        && description.get("allow_unknown_nodes").asBoolean()) {
      builder.allowUnknownNodes(true);
    }
    if (description.has("root_keys")) {
      for (String name : sortedKeys(description.get("root_keys"))) {
        addKey(builder::key, builder::requiredKey, name, description.get("root_keys").get(name));
      }
    }
    if (description.has("nodes")) {
      for (String name : sortedKeys(description.get("nodes"))) {
        builder.node(name, buildNodeSchema(description.get("nodes").get(name)));
      }
    }
    return builder.build();
  }

  private static NodeSchema buildNodeSchema(Json description) {
    NodeSchemaBuilder builder = NodeSchema.builder();
    if (description.has("allow_unknown_keys")
        && description.get("allow_unknown_keys").asBoolean()) {
      builder.allowUnknownKeys(true);
    }
    if (description.has("duplicate_key_policy")) {
      builder.duplicateKeyPolicy(
          switch (description.get("duplicate_key_policy").asString()) {
            case "error" -> DuplicateKeyPolicy.ERROR;
            case "first-wins" -> DuplicateKeyPolicy.FIRST_WINS;
            case "last-wins" -> DuplicateKeyPolicy.LAST_WINS;
            default -> throw new IllegalArgumentException("unknown duplicate policy in fixture");
          });
    }
    if (description.has("allowed_headers")) {
      List<String> allowed = new ArrayList<>();
      for (Json h : description.get("allowed_headers").asArr().items()) {
        allowed.add(h.isNull() ? null : h.asString());
      }
      builder.header(
          header ->
              allowed.contains(header)
                  ? HeaderValidator.Result.OK
                  : HeaderValidator.Result.reject("header is not allowed by the fixture"));
    }
    if (description.has("keys")) {
      for (String name : sortedKeys(description.get("keys"))) {
        addKey(builder::key, builder::requiredKey, name, description.get("keys").get(name));
      }
    }
    if (description.has("nodes")) {
      for (String name : sortedKeys(description.get("nodes"))) {
        builder.node(name, buildNodeSchema(description.get("nodes").get(name)));
      }
    }
    return builder.build();
  }

  private static void addKey(
      java.util.function.BiConsumer<String, ValueType> key,
      java.util.function.BiConsumer<String, ValueType> requiredKey,
      String name,
      Json keyDescription) {
    ValueType type = decodeValueType(keyDescription.get("type"));
    if (keyDescription.get("required").asBoolean()) {
      requiredKey.accept(name, type);
    } else {
      key.accept(name, type);
    }
  }

  private static ValueType decodeValueType(Json type) {
    if (type instanceof Json.Str(String name)) {
      return switch (name) {
        case "any" -> BuiltinType.ANY;
        case "boolean" -> BuiltinType.BOOLEAN;
        case "color" -> BuiltinType.COLOR;
        case "duration" -> BuiltinType.DURATION;
        case "float" -> BuiltinType.FLOAT;
        case "integer" -> BuiltinType.INTEGER;
        case "string" -> BuiltinType.STRING;
        default -> throw new IllegalArgumentException("unknown schema value type `" + name + "`");
      };
    }
    return ListType.of(decodeValueType(type.get("list")));
  }

  private static List<String> sortedKeys(Json obj) {
    return obj.asObj().fields().keySet().stream().sorted().toList();
  }
}
