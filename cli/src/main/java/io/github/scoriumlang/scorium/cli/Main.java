package io.github.scoriumlang.scorium.cli;

import static java.nio.charset.StandardCharsets.UTF_8;

import io.github.scoriumlang.scorium.Document;
import io.github.scoriumlang.scorium.Entry;
import io.github.scoriumlang.scorium.Eval;
import io.github.scoriumlang.scorium.EvalOptions;
import io.github.scoriumlang.scorium.Format;
import io.github.scoriumlang.scorium.FormatOptions;
import io.github.scoriumlang.scorium.ParseOptions;
import io.github.scoriumlang.scorium.Parser;
import io.github.scoriumlang.scorium.Portable;
import io.github.scoriumlang.scorium.ScoriumException;
import io.github.scoriumlang.scorium.SourceSpan;
import io.github.scoriumlang.scorium.Value;
import io.github.scoriumlang.scorium.Values;
import io.github.scoriumlang.scorium.Version;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Command-line front end for the Scorium configuration language, JVM side. Mirrors
 * scorium-cli's/scorium-js's cli.ts's/scorium-go's subcommands, framing, and {@code --json}/diff
 * behavior exactly.
 *
 * <pre>
 *   scorium check &lt;file&gt;          parse + evaluate; report diagnostics
 *   scorium parse &lt;file&gt;          print the parsed syntax tree
 *   scorium fmt &lt;file&gt;            format a file in place
 *   scorium fmt --check &lt;file&gt;    exit non-zero if a file isn't formatted
 *   scorium eval &lt;file&gt;           print the evaluated configuration tree
 *   scorium eval &lt;file&gt; --json    print it as tagged-value JSON instead
 * </pre>
 *
 * <p>{@code check} and {@code eval} run against a <em>generic</em> runtime: no host functions or
 * schema are attached, because those are application-specific and a real embedding application
 * supplies its own.
 */
public final class Main {

  private Main() {}

  public static void main(String[] args) {
    // Always UTF-8, whatever the platform locale: JSON output and diagnostics carry source text.
    System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, UTF_8));
    System.setErr(new PrintStream(new FileOutputStream(FileDescriptor.err), true, UTF_8));
    int exit = run(args);
    System.out.flush();
    System.err.flush();
    System.exit(exit);
  }

  static int run(String[] argv) {
    if (argv.length == 0) {
      System.out.print(usage() + "\n");
      return 2;
    }
    String command = argv[0];
    String[] rest = java.util.Arrays.copyOfRange(argv, 1, argv.length);

    if (command.equals("--help") || command.equals("-h")) {
      System.out.print(usage() + "\n");
      return 0;
    }
    if (command.equals("--version")) {
      System.out.print(Version.PACKAGE_VERSION + "\n");
      return 0;
    }

    boolean check = false;
    boolean jsonOut = false;
    List<String> positionals = new ArrayList<>();
    for (String arg : rest) {
      switch (arg) {
        case "--check" -> check = true;
        case "--json" -> jsonOut = true;
        default -> positionals.add(arg);
      }
    }
    boolean checkFlagValid = !check || command.equals("fmt");
    boolean jsonFlagValid =
        !jsonOut || command.equals("check") || command.equals("parse") || command.equals("eval");
    if (positionals.size() != 1 || !checkFlagValid || !jsonFlagValid) {
      System.err.printf(
          "error: invalid usage for %s; expected exactly one <file> and only supported options\n",
          command);
      return 2;
    }
    String path = positionals.get(0);

    return switch (command) {
      case "check" -> runCheck(path, jsonOut);
      case "parse" -> runParse(path, jsonOut);
      case "fmt" -> runFmt(path, check);
      case "eval" -> runEval(path, jsonOut);
      default -> {
        System.err.printf("error: unknown command `%s`\n\n", command);
        System.err.print(usage() + "\n");
        yield 2;
      }
    };
  }

  private static String usage() {
    return String.join(
        "\n",
        "scorium: check, format, parse, and evaluate .scor configuration files",
        "",
        "Usage:",
        "  scorium check <file>          parse + evaluate; report diagnostics",
        "  scorium check <file> --json   report a stable machine-readable result",
        "  scorium parse <file>          print the parsed syntax tree",
        "  scorium parse <file> --json   print the portable syntax tree contract",
        "  scorium fmt <file>            format a file in place",
        "  scorium fmt --check <file>    exit non-zero if a file isn't formatted",
        "  scorium eval <file>           print the evaluated configuration tree",
        "  scorium eval <file> --json    print it as tagged-value JSON instead");
  }

  private static void reportError(RuntimeException err, String path) {
    if (err instanceof ScoriumException se) {
      System.err.print(se.format() + "\n");
      return;
    }
    System.err.printf("error: %s: %s\n", path, err.getMessage());
  }

  // --- check ---------------------------------------------------------------------------------

  private static int runCheck(String path, boolean jsonOut) {
    String text;
    try {
      text = Files.readString(Path.of(path));
    } catch (IOException readErr) {
      if (jsonOut) {
        printCheckJson(path, false, null, List.of(ioDiagnostic(readErr, path)));
      } else {
        System.err.printf("error: cannot read %s: %s\n", path, readErr.getMessage());
      }
      return 1;
    }

    Document doc;
    try {
      doc = Parser.parse(text, new ParseOptions(path));
    } catch (ScoriumException e) {
      if (jsonOut) {
        printCheckJson(path, false, null, List.of(errorDiagnostic(e, text, path)));
      } else {
        reportError(e, path);
      }
      return 1;
    }

    List<Entry> entries;
    try {
      entries = Eval.evaluate(doc, EvalOptions.builder().baseDir(parentOr(path, ".")).build());
    } catch (ScoriumException e) {
      if (jsonOut) {
        printCheckJson(path, false, null, List.of(errorDiagnostic(e, text, path)));
      } else {
        reportError(e, path);
      }
      return 1;
    }

    if (jsonOut) {
      printCheckJson(path, true, entries.size(), List.of());
      return 0;
    }
    System.out.printf(
        "%s: ok (%d entries, generic runtime -- no schema or host functions attached)\n",
        path, entries.size());
    return 0;
  }

  private static void printCheckJson(
      String path, boolean ok, Integer entries, List<Object> diagnostics) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("ok", ok);
    result.put("language_version", Version.SCORIUM_LANGUAGE_VERSION);
    result.put("source", path);
    if (entries != null) {
      result.put("entries", entries);
    }
    result.put("diagnostics", diagnostics);
    System.out.print(JsonWriter.write(result) + "\n");
  }

  private static Map<String, Object> ioDiagnostic(IOException err, String path) {
    Map<String, Object> diagnostic = new LinkedHashMap<>();
    diagnostic.put("code", "scorium::cli::io");
    diagnostic.put("stage", "cli");
    diagnostic.put("severity", "error");
    diagnostic.put("message", "cannot read " + path + ": " + err.getMessage());
    diagnostic.put("source", path);
    diagnostic.put("range", zeroRange());
    diagnostic.put("related", List.of());
    return diagnostic;
  }

  /**
   * Reads {@code path} for {@code parse}/{@code eval}. On failure reports it -- as the JSON failure
   * envelope in JSON mode, so stdout still holds exactly one JSON value -- and returns {@code
   * null}.
   */
  private static String readSource(String path, boolean jsonOut) {
    try {
      return Files.readString(Path.of(path));
    } catch (IOException e) {
      if (jsonOut) {
        printCheckJson(path, false, null, List.of(ioDiagnostic(e, path)));
      } else {
        System.err.printf("error: cannot read %s: %s\n", path, e.getMessage());
      }
      return null;
    }
  }

  /**
   * Reports a lex/parse/eval failure of {@code parse --json}/{@code eval --json}: the same envelope
   * {@code check --json} prints, so JSON mode always writes exactly one JSON value to stdout.
   */
  private static void reportJsonFailure(ScoriumException e, String text, String path) {
    printCheckJson(path, false, null, List.of(errorDiagnostic(e, text, path)));
  }

  private static String diagnosticStage(String code) {
    String[] parts = code.split("::");
    return parts.length >= 3 ? parts[1] : "cli";
  }

  private static Map<String, Object> zeroRange() {
    Map<String, Object> zero = new LinkedHashMap<>();
    zero.put("line", 0);
    zero.put("character", 0);
    Map<String, Object> range = new LinkedHashMap<>();
    range.put("start", zero);
    Map<String, Object> zeroEnd = new LinkedHashMap<>();
    zeroEnd.put("line", 0);
    zeroEnd.put("character", 0);
    range.put("end", zeroEnd);
    return range;
  }

  /**
   * Zero-based, UTF-16-code-unit {@code {line, character}} position, per the tooling contract's
   * LSP-style ranges. No boundary-clamping or UTF-16-re-encoding pass is needed here the way
   * scorium-go's {@code utf16Position} needs one -- {@code SourceSpan} is already a Java {@code
   * char} (UTF-16 code unit) offset.
   */
  private static Map<String, Object> positionJson(String text, int offset) {
    int clamped = Math.max(0, Math.min(offset, text.length()));
    String prefix = text.substring(0, clamped).replace("\r\n", "\n");
    int line = 0;
    int lineStart = 0;
    for (int i = 0; i < prefix.length(); i++) {
      if (prefix.charAt(i) == '\n') {
        line++;
        lineStart = i + 1;
      }
    }
    Map<String, Object> position = new LinkedHashMap<>();
    position.put("line", line);
    position.put("character", prefix.length() - lineStart);
    return position;
  }

  private static Map<String, Object> errorDiagnostic(
      RuntimeException err, String text, String path) {
    Map<String, Object> diagnostic = new LinkedHashMap<>();
    if (err instanceof ScoriumException se) {
      String diagnosticText = se.sourceText() != null ? se.sourceText() : text;
      String diagnosticSource = se.sourceName() != null ? se.sourceName() : path;
      SourceSpan span = se.span();
      int start = span != null ? span.start() : 0;
      int end = span != null ? span.end() : 0;
      Map<String, Object> range = new LinkedHashMap<>();
      range.put("start", positionJson(diagnosticText, start));
      range.put("end", positionJson(diagnosticText, end));
      diagnostic.put("code", se.code());
      diagnostic.put("stage", diagnosticStage(se.code()));
      diagnostic.put("severity", "error");
      diagnostic.put("message", se.getMessage());
      diagnostic.put("source", diagnosticSource);
      diagnostic.put("range", range);
      diagnostic.put("related", List.of());
      return diagnostic;
    }
    diagnostic.put("code", "scorium::cli::runtime");
    diagnostic.put("stage", "cli");
    diagnostic.put("severity", "error");
    diagnostic.put("message", err.getMessage());
    diagnostic.put("source", path);
    diagnostic.put("range", zeroRange());
    diagnostic.put("related", List.of());
    return diagnostic;
  }

  private static String parentOr(String path, String fallback) {
    Path parent = Path.of(path).toAbsolutePath().getParent();
    return parent != null ? parent.toString() : fallback;
  }

  // --- parse -----------------------------------------------------------------------------

  private static int runParse(String path, boolean jsonOut) {
    String text = readSource(path, jsonOut);
    if (text == null) {
      return 1;
    }
    Document doc;
    try {
      doc = Parser.parse(text, new ParseOptions(path));
    } catch (ScoriumException e) {
      if (jsonOut) {
        reportJsonFailure(e, text, path);
      } else {
        reportError(e, path);
      }
      return 1;
    }
    if (jsonOut) {
      System.out.print(JsonWriter.write(Portable.toPortable(doc)) + "\n");
    } else {
      System.out.print(doc + "\n");
    }
    return 0;
  }

  // --- fmt -------------------------------------------------------------------------------

  private static int runFmt(String path, boolean check) {
    String text = readSource(path, false);
    if (text == null) {
      return 1;
    }
    Document doc;
    try {
      doc = Parser.parse(text, new ParseOptions(path));
    } catch (ScoriumException e) {
      reportError(e, path);
      return 1;
    }
    String formatted = Format.format(doc, new FormatOptions(4));
    if (check) {
      if (formatted.equals(text)) {
        return 0;
      }
      System.err.printf("%s: not formatted (run `scorium fmt %s` to fix)\n", path, path);
      FormatDiff.print(System.out, System.err, text, formatted);
      return 1;
    }
    try {
      Files.writeString(Path.of(path), formatted);
    } catch (IOException e) {
      System.err.printf("error: cannot write %s: %s\n", path, e.getMessage());
      return 1;
    }
    System.out.printf("%s: formatted\n", path);
    return 0;
  }

  // --- eval ------------------------------------------------------------------------------

  private static int runEval(String path, boolean jsonOut) {
    String text = readSource(path, jsonOut);
    if (text == null) {
      return 1;
    }
    List<Entry> entries;
    try {
      Document doc = Parser.parse(text, new ParseOptions(path));
      entries = Eval.evaluate(doc, EvalOptions.builder().baseDir(parentOr(path, ".")).build());
    } catch (ScoriumException e) {
      if (jsonOut) {
        reportJsonFailure(e, text, path);
      } else {
        reportError(e, path);
      }
      return 1;
    }
    if (jsonOut) {
      Map<String, Object> encoded = new LinkedHashMap<>();
      encoded.put("type", "entries");
      encoded.put("value", entriesToJson(entries));
      System.out.print(JsonWriter.write(encoded) + "\n");
      return 0;
    }
    printEntries(entries, 0);
    System.err.printf(
        "(evaluated against the generic runtime: %d entries; host functions and schema validation require an embedding application)\n",
        entries.size());
    return 0;
  }

  /** An indented, human-readable outline, not the raw AST/entry structure. */
  private static void printEntries(List<Entry> entries, int depth) {
    String indent = "  ".repeat(depth);
    for (Entry e : entries) {
      switch (e) {
        case Entry.LeafEntry(String key, Value value, var ignoredSpan) ->
            System.out.printf("%s%s = %s\n", indent, key, Values.toDisplayForm(value));
        case Entry.NodeEntry(String name, String header, List<Entry> children, var ignoredSpan) -> {
          if (header != null) {
            System.out.printf("%s%s %s {\n", indent, name, header);
          } else {
            System.out.printf("%s%s {\n", indent, name);
          }
          printEntries(children, depth + 1);
          System.out.printf("%s}\n", indent);
        }
        case Entry.HostCallEntry(
                String name,
                List<Value> args,
                var ignoredResult,
                var ignoredSpan) -> {
          String joined =
              args.stream().map(Values::toDisplayForm).reduce((a, b) -> a + ", " + b).orElse("");
          System.out.printf("%s%s(%s)\n", indent, name, joined);
        }
        case Entry.IncludeEntry(String path, var ignoredSpan) ->
            System.out.printf("%sinclude \"%s\"\n", indent, path);
      }
    }
  }

  /**
   * The same tagged-value JSON scheme scorium-spec's conformance fixtures use, matching every other
   * port's {@code eval --json} in shape.
   */
  private static List<Object> entriesToJson(List<Entry> entries) {
    return entries.stream().map(Main::entryToJson).map(Object.class::cast).toList();
  }

  private static Map<String, Object> entryToJson(Entry entry) {
    return switch (entry) {
      case Entry.LeafEntry(String key, Value value, var ignoredSpan) -> {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", "leaf");
        m.put("key", key);
        m.put("value", valueToJson(value));
        yield m;
      }
      case Entry.NodeEntry(String name, String header, List<Entry> children, var ignoredSpan) -> {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", "node");
        m.put("name", name);
        m.put("header", header);
        m.put("children", entriesToJson(children));
        yield m;
      }
      case Entry.IncludeEntry(String path, var ignoredSpan) -> {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", "include");
        m.put("path", path);
        yield m;
      }
      case Entry.HostCallEntry(String name, List<Value> args, Value result, var ignoredSpan) -> {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", "hostCall");
        m.put("name", name);
        m.put("args", args.stream().map(Main::valueToJson).map(Object.class::cast).toList());
        m.put("result", valueToJson(result));
        yield m;
      }
    };
  }

  private static Map<String, Object> valueToJson(Value value) {
    Object payload =
        switch (value) {
          case Value.IntValue(long n) -> Long.toString(n);
          case Value.FloatValue(double f) -> Values.formatFloatTagged(f);
          case Value.BoolValue(boolean b) -> b;
          case Value.NilValue ignored -> null;
          case Value.StringValue(String s) -> s;
          case Value.ColorValue color -> Values.colorToHex8(color);
          case Value.DurationValue duration -> Values.durationToString(duration);
          case Value.ListValue(List<Value> items) ->
              items.stream().map(Main::valueToJson).map(Object.class::cast).toList();
        };
    // Insertion-ordered so `type` always precedes `value`; Map.of iterates in an unspecified,
    // run-dependent order.
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("type", typeTag(value));
    if (!(value instanceof Value.NilValue)) {
      m.put("value", payload);
    }
    return m;
  }

  private static String typeTag(Value value) {
    return switch (value) {
      case Value.IntValue ignored -> "int";
      case Value.FloatValue ignored -> "float";
      case Value.BoolValue ignored -> "bool";
      case Value.NilValue ignored -> "nil";
      case Value.StringValue ignored -> "string";
      case Value.ColorValue ignored -> "color";
      case Value.DurationValue ignored -> "duration";
      case Value.ListValue ignored -> "list";
    };
  }
}
