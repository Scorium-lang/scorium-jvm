package io.github.scoriumlang.scorium.examples.embedding;

import io.github.scoriumlang.scorium.Document;
import io.github.scoriumlang.scorium.Entry;
import io.github.scoriumlang.scorium.Eval;
import io.github.scoriumlang.scorium.EvalOptions;
import io.github.scoriumlang.scorium.Format;
import io.github.scoriumlang.scorium.FormatOptions;
import io.github.scoriumlang.scorium.ParseOptions;
import io.github.scoriumlang.scorium.Parser;
import io.github.scoriumlang.scorium.ScoriumException;
import io.github.scoriumlang.scorium.SourceSpan;
import io.github.scoriumlang.scorium.Value;
import io.github.scoriumlang.scorium.Values;
import io.github.scoriumlang.scorium.schema.BuiltinType;
import io.github.scoriumlang.scorium.schema.NodeSchema;
import io.github.scoriumlang.scorium.schema.Schema;
import io.github.scoriumlang.scorium.schema.SchemaException;
import io.github.scoriumlang.scorium.schema.ValidationResult;
import java.util.List;

/**
 * A complete embedding of Scorium: parse a source string, evaluate it against a host runtime that
 * registers a value and a function, validate the result against a schema, and inspect the evaluated
 * tree.
 *
 * <p>Run it with: {@code ./gradlew :examples:embedding:run}
 *
 * <p>This mirrors what a real embedding application does -- only the host function and schema are
 * toy ones. See {@code docs/EMBEDDING.md} for the full API surface. Mirrors scorium-rs's {@code
 * examples/embedding/src/main.rs}, scorium-js's {@code examples/embedding/main.ts}, and
 * scorium-go's {@code examples/embedding/main.go}.
 */
public final class EmbeddingExample {

  private EmbeddingExample() {}

  // `environment` is a host-registered value and `double` is a host-registered function (see
  // main) -- both reach expressions through the same registry.
  private static final String CONFIG =
      """
      @base_port = 8000

      server {
          host = localhost
          port = double(base_port)
          timeout = 5s
          enabled = environment == production
      }
      """;

  public static void main(String[] args) {
    // 1. Parse: source text -> AST.
    Document doc;
    try {
      doc = Parser.parse(CONFIG, new ParseOptions("<embedding-example>"));
    } catch (ScoriumException e) {
      System.err.println(e.format());
      System.exit(1);
      return;
    }

    // 2. Evaluate: AST -> typed entry tree, with host capabilities registered. double mirrors the
    // other implementations' examples exactly (int or float, doubled).
    List<Entry> entries;
    try {
      EvalOptions options =
          EvalOptions.builder()
              .hostValue("environment", new Value.StringValue("production"))
              .hostFunction("double", EmbeddingExample::doubleValue)
              .build();
      entries = Eval.evaluate(doc, options);
    } catch (ScoriumException e) {
      System.err.println(e.format());
      System.exit(1);
      return;
    }

    // 3. Validate against a schema the host application defines.
    Schema schema =
        Schema.builder()
            .node(
                "server",
                NodeSchema.builder()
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
        System.err.println(e.format());
      }
    }

    // 4. Inspect the evaluated tree. This is where a host would apply the configuration; here we
    // just print it.
    System.out.println("evaluated entries:");
    printEntries(entries, 1);

    // 5. The canonical formatter is available too, byte-identical across every conforming Scorium
    // implementation for the same input.
    System.out.println("canonical formatting:");
    System.out.println(Format.format(doc, FormatOptions.DEFAULT));
  }

  private static Value doubleValue(List<Value> args) {
    if (args.isEmpty()) {
      throw new RuntimeException("double() expects one number");
    }
    return switch (args.get(0)) {
      case Value.IntValue(long n) -> new Value.IntValue(n * 2);
      case Value.FloatValue(double f) -> new Value.FloatValue(f * 2);
      default -> throw new RuntimeException("double() expects one number");
    };
  }

  private static void printEntries(List<Entry> entries, int depth) {
    String indent = "  ".repeat(depth);
    for (Entry e : entries) {
      switch (e) {
        case Entry.LeafEntry(String key, Value value, SourceSpan ignored) ->
            System.out.println(indent + key + " = " + Values.toDisplayForm(value));
        case Entry.NodeEntry(
                String name,
                String header,
                List<Entry> children,
                SourceSpan ignored) -> {
          System.out.println(indent + name + " {");
          printEntries(children, depth + 1);
          System.out.println(indent + "}");
        }
        case Entry.HostCallEntry(
                String name,
                List<Value> callArgs,
                Value callResult,
                SourceSpan ignored) ->
            System.out.println(indent + name + "(...) -> " + Values.toDisplayForm(callResult));
        case Entry.IncludeEntry(String path, SourceSpan ignored) ->
            System.out.println(indent + "include \"" + path + "\"");
      }
    }
  }
}
