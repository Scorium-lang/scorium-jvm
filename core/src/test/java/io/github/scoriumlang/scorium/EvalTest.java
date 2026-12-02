package io.github.scoriumlang.scorium;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EvalTest {

  private static List<Entry> eval(String src) {
    return Eval.evaluate(Parser.parse(src, ParseOptions.DEFAULT), EvalOptions.DEFAULT);
  }

  private static List<Entry> eval(String src, EvalOptions options) {
    return Eval.evaluate(Parser.parse(src, ParseOptions.DEFAULT), options);
  }

  private static Value leaf(List<Entry> entries, String key) {
    for (Entry e : entries) {
      if (e instanceof Entry.LeafEntry(String k, Value v, SourceSpan ignored) && k.equals(key)) {
        return v;
      }
    }
    throw new AssertionError("no leaf named `" + key + "`");
  }

  private static Entry.NodeEntry node(List<Entry> entries, String name) {
    for (Entry e : entries) {
      if (e instanceof Entry.NodeEntry n && n.name().equals(name)) {
        return n;
      }
    }
    throw new AssertionError("no node named `" + name + "`");
  }

  @Test
  void basicNodeAndLeaves() {
    List<Entry> entries = eval("server {\n    port = 8080\n    enabled = true\n}");
    Entry.NodeEntry server = node(entries, "server");
    assertEquals(new Value.IntValue(8080), leaf(server.children(), "port"));
    assertEquals(new Value.BoolValue(true), leaf(server.children(), "enabled"));
  }

  @Test
  void variableAndInterpolation() {
    List<Entry> entries = eval("@mod = SUPER\nbinding = $mod+Return");
    assertEquals(new Value.StringValue("SUPER+Return"), leaf(entries, "binding"));
  }

  @Test
  void interpolatingANonFiniteFloatDoesNotCrash() {
    EvalOptions options =
        EvalOptions.builder()
            .hostValue("big", new Value.FloatValue(Double.POSITIVE_INFINITY))
            .build();
    List<Entry> entries = eval("@inf = big * big\ns = v$inf\n", options);
    assertEquals(new Value.StringValue("vinf"), leaf(entries, "s"));
  }

  @Test
  void undefinedInterpolationIsAnError() {
    EvalException e = assertThrows(EvalException.class, () -> eval("binding = $nope+Return"));
    assertEquals("scorium::eval::undefined_interpolation", e.code());
  }

  @Test
  void arithmeticExpression() {
    List<Entry> entries = eval("@base_port = 8000\nport = base_port + 1");
    assertEquals(new Value.IntValue(8001), leaf(entries, "port"));
  }

  @Test
  void integerOverflowIsADiagnosticNotAPanic() {
    EvalException e =
        assertThrows(EvalException.class, () -> eval("value = 9223372036854775807 + 1"));
    assertEquals("scorium::eval::arithmetic_overflow", e.code());
  }

  @Test
  void conditionTrueAndFalseBranches() {
    EvalOptions prod =
        EvalOptions.builder().hostValue("environment", new Value.StringValue("production")).build();
    List<Entry> trueEntries =
        eval(
            "if environment == production then\n    workers = 8\nelse\n    workers = 2\nend", prod);
    assertEquals(new Value.IntValue(8), leaf(trueEntries, "workers"));

    EvalOptions staging =
        EvalOptions.builder().hostValue("environment", new Value.StringValue("staging")).build();
    List<Entry> falseEntries =
        eval(
            "if environment == production then\n    workers = 8\nelse\n    workers = 2\nend",
            staging);
    assertEquals(new Value.IntValue(2), leaf(falseEntries, "workers"));
  }

  @Test
  void forLoopGeneratesSiblings() {
    List<Entry> entries =
        eval(
            "for i = 1, 3 do\n    server {\n        name = node-$i\n        index = i\n    }\nend");
    List<Entry.NodeEntry> servers =
        entries.stream()
            .filter(e -> e instanceof Entry.NodeEntry n && n.name().equals("server"))
            .map(e -> (Entry.NodeEntry) e)
            .toList();
    assertEquals(3, servers.size());
    assertEquals(new Value.StringValue("node-1"), leaf(servers.get(0).children(), "name"));
    assertEquals(new Value.IntValue(1), leaf(servers.get(0).children(), "index"));
    assertEquals(new Value.IntValue(3), leaf(servers.get(2).children(), "index"));
  }

  @Test
  void whileLoopTerminates() {
    List<Entry> entries =
        eval(
            "local n = 0\nwhile n < 3 do\n    item {\n        value = n\n    }\n    n = n + 1\nend");
    long count =
        entries.stream()
            .filter(e -> e instanceof Entry.NodeEntry n && n.name().equals("item"))
            .count();
    assertEquals(3, count);
  }

  @Test
  void functionDefinitionAndCall() {
    List<Entry> entries =
        eval(
            """
        fn service(name, port) {
            service {
                id = $name
                port = port
            }
        }
        service(web, 8080)
        """);
    Entry.NodeEntry svc = node(entries, "service");
    assertEquals(new Value.StringValue("web"), leaf(svc.children(), "id"));
    assertEquals(new Value.IntValue(8080), leaf(svc.children(), "port"));
  }

  @Test
  void returnOutsideAFunctionIsAnError() {
    EvalException e = assertThrows(EvalException.class, () -> eval("return 1"));
    assertEquals("scorium::eval::return_outside_function", e.code());
  }

  @Test
  void returnInsideNestedNodeExitsTheFunctionWithoutEmittingTheNode() {
    List<Entry> entries =
        eval(
            """
        fn answer() {
            discarded {
                return 7
                unreachable = true
            }
            unreachable = true
        }
        result = answer()
        """);
    assertEquals(new Value.IntValue(7), leaf(entries, "result"));
    assertFalse(
        entries.stream()
            .anyMatch(e -> e instanceof Entry.NodeEntry n && n.name().equals("discarded")));
    assertFalse(
        entries.stream()
            .anyMatch(e -> e instanceof Entry.LeafEntry l && l.key().equals("unreachable")));
  }

  @Test
  void leafKeyMatchingAFnParameterStillEmitsALeaf() {
    // `port` is both the fn's parameter name and a leaf key -- the leaf
    // must win here, not a silent no-op self-reassignment.
    List<Entry> entries =
        eval(
            """
        fn service(port) {
            service {
                port = port
            }
        }
        service(8080)
        """);
    Entry.NodeEntry svc = node(entries, "service");
    assertEquals(new Value.IntValue(8080), leaf(svc.children(), "port"));
  }

  @Test
  void colorDarkenMethod() {
    List<Entry> entries = eval("c = #ff0000ff.darken(0.5)");
    assertEquals(new Value.ColorValue(128, 0, 0, 255), leaf(entries, "c"));
  }

  @Test
  void colorMethodsRejectWrongArgCount() {
    EvalException e = assertThrows(EvalException.class, () -> eval("c = #ff0000.darken(0.1, 0.2)"));
    assertEquals("scorium::eval::type_error", e.code());
  }

  @Test
  void hostFunctionCallViaRegistry() {
    EvalOptions options =
        EvalOptions.builder()
            .hostFunction("log", args -> new Value.StringValue("logged " + args.size()))
            .build();
    List<Entry> entries = eval("log(\"hi\", 1)", options);
    Entry.HostCallEntry call = assertInstanceOf(Entry.HostCallEntry.class, entries.get(0));
    assertEquals("log", call.name());
    assertEquals(new Value.StringValue("logged 2"), call.result());
  }

  @Test
  void unknownFunctionIsAnError() {
    EvalException e = assertThrows(EvalException.class, () -> eval("value = nope()"));
    assertEquals("scorium::eval::unknown_function", e.code());
  }

  @Test
  void scriptBlockRaisesScriptErrorNotSilentSkip() {
    EvalException e = assertThrows(EvalException.class, () -> eval("script {\nx = 1\n}"));
    assertEquals("scorium::eval::script_error", e.code());
  }

  @Test
  void divisionByZeroIsExplicit() {
    EvalException e = assertThrows(EvalException.class, () -> eval("result = 1 / 0"));
    assertEquals("scorium::eval::division_by_zero", e.code());
  }

  @Test
  void loopBudgetExceeded() {
    EvalOptions options = EvalOptions.builder().sandbox(new SandboxOptions(100, 256)).build();
    EvalException e = assertThrows(EvalException.class, () -> eval("while true do\nend", options));
    assertEquals("scorium::eval::loop_budget_exceeded", e.code());
  }

  @Test
  void callDepthExceeded() {
    EvalOptions options = EvalOptions.builder().sandbox(new SandboxOptions(1_000_000, 16)).build();
    EvalException e =
        assertThrows(
            EvalException.class,
            () -> eval("fn recurse() {\n    recurse()\n}\nrecurse()", options));
    assertEquals("scorium::eval::call_depth_exceeded", e.code());
  }

  @Test
  void includeMergesTheIncludedFilesDefinitionsIntoTheIncluder(@TempDir Path dir)
      throws IOException {
    Files.writeString(dir.resolve("theme.scor"), "@accent = teal\n");
    EvalOptions options = EvalOptions.builder().baseDir(dir.toString()).build();
    List<Entry> entries = eval("include \"theme.scor\"\ncolor_name = $accent", options);
    Entry.IncludeEntry include = assertInstanceOf(Entry.IncludeEntry.class, entries.get(0));
    assertEquals("theme.scor", include.path());
    assertEquals(new Value.StringValue("teal"), leaf(entries, "color_name"));
  }

  @Test
  void includeCycleIsDetected(@TempDir Path dir) throws IOException {
    Files.writeString(dir.resolve("a.scor"), "include \"b.scor\"");
    Files.writeString(dir.resolve("b.scor"), "include \"a.scor\"");
    EvalOptions options = EvalOptions.builder().baseDir(dir.toString()).build();
    EvalException e = assertThrows(EvalException.class, () -> eval("include \"b.scor\"", options));
    assertEquals("scorium::eval::include_cycle", e.code());
  }

  @Test
  void defaultIncludePolicyRejectsParentTraversal() {
    EvalException e = assertThrows(EvalException.class, () -> eval("include \"../secret.scor\""));
    assertEquals("scorium::eval::include_path_denied", e.code());
  }

  @Test
  void includesCanBeDisabledByTheHost() {
    EvalOptions options =
        EvalOptions.builder().includePolicy(new IncludePolicy(false, false)).build();
    EvalException e =
        assertThrows(EvalException.class, () -> eval("include \"anything.scor\"", options));
    assertEquals("scorium::eval::includes_disabled", e.code());
  }

  @Test
  void identifierResolutionStep3SiblingLeafBeatsStep4HostValue() {
    EvalOptions options =
        EvalOptions.builder().hostValue("name", new Value.StringValue("host")).build();
    List<Entry> entries = eval("name = actual\nresult = name", options);
    assertEquals(new Value.StringValue("actual"), leaf(entries, "name"));
    // `result = name` resolves the sibling leaf emitted just above (step 3), not the host value
    // (step 4).
    assertEquals(new Value.StringValue("actual"), leaf(entries, "result"));
  }

  @Test
  void identifierResolutionStep4HostValueBeatsStep5LiteralFallback() {
    EvalOptions options =
        EvalOptions.builder().hostValue("environment", new Value.StringValue("production")).build();
    List<Entry> entries = eval("known = environment\nunknown = totally_unbound_name", options);
    assertEquals(new Value.StringValue("production"), leaf(entries, "known"));
    assertEquals(new Value.StringValue("totally_unbound_name"), leaf(entries, "unknown"));
  }

  @Test
  void trueDivisionOfIntegersAlwaysProducesAFloat() {
    List<Entry> entries = eval("result = 4 / 2");
    assertEquals(new Value.FloatValue(2.0), leaf(entries, "result"));
  }

  /**
   * A minimal in-memory {@link IncludeResolver}: keys are plain names (no directories), and {@link
   * #resolve} just looks the target up directly -- demonstrating that a resolver owns its own
   * addressing scheme entirely, unrelated to filesystem paths.
   */
  private record MapResolver(Map<String, String> documents) implements IncludeResolver {
    @Override
    public ResolvedInclude resolve(String base, String path) {
      if (!documents.containsKey(path)) {
        throw new RuntimeException("no such virtual document `" + path + "`");
      }
      return new ResolvedInclude(path, path);
    }

    @Override
    public String load(String key) {
      String text = documents.get(key);
      if (text == null) {
        throw new RuntimeException("no such virtual document `" + key + "`");
      }
      return text;
    }
  }

  @Test
  void includeResolverReadsFromANonFilesystemSource() {
    EvalOptions options =
        EvalOptions.builder()
            .includeResolver(new MapResolver(Map.of("child", "value = 1\n")))
            .build();
    List<Entry> entries = eval("include \"child\"", options);
    assertEquals(2, entries.size());
    assertInstanceOf(Entry.IncludeEntry.class, entries.get(0));
    assertEquals(new Value.IntValue(1), leaf(entries, "value"));
  }

  @Test
  void includeResolverDenialIsIncludePathDenied() {
    EvalOptions options = EvalOptions.builder().includeResolver(new MapResolver(Map.of())).build();
    EvalException e = assertThrows(EvalException.class, () -> eval("include \"missing\"", options));
    assertEquals("scorium::eval::include_path_denied", e.code());
  }

  @Test
  void includeResolverCycleIsDetected() {
    EvalOptions options =
        EvalOptions.builder()
            .includeResolver(new MapResolver(Map.of("a", "include \"a\"")))
            .build();
    EvalException e = assertThrows(EvalException.class, () -> eval("include \"a\"", options));
    assertEquals("scorium::eval::include_cycle", e.code());
  }

  @Test
  void recursionWithinALargeConfiguredDepthDoesNotOverflow() {
    EvalOptions options =
        EvalOptions.builder().sandbox(new SandboxOptions(1_000_000, 10_000)).build();
    List<Entry> entries =
        eval(
            "fn f(n) {\n    if n == 0 then\n        return 0\n    end\n"
                + "    return f(n - 1) + 1\n}\nx = f(5000)\n",
            options);
    assertEquals(new Value.IntValue(5000), leaf(entries, "x"));
  }

  @Test
  void exhaustedHostStackIsCallDepthExceededNotAStackOverflow() throws InterruptedException {
    // Each call level nests 200 parentheses, so a 256 KiB thread stack runs out well before the
    // default depth of 256: the evaluator must turn that into the call-depth diagnostic.
    String src =
        "fn f(n) {\n    return "
            + "(".repeat(200)
            + "f(n + 1)"
            + ")".repeat(200)
            + "\n}\nx = f(0)\n";
    Document doc = Parser.parse(src, null);
    Object[] outcome = new Object[1];
    Thread small =
        new Thread(
            null,
            () -> {
              try {
                outcome[0] = Eval.evaluate(doc, null);
              } catch (Throwable t) {
                outcome[0] = t;
              }
            },
            "small-stack",
            256 * 1024);
    small.start();
    small.join();
    EvalException e = assertInstanceOf(EvalException.class, outcome[0]);
    assertEquals("scorium::eval::call_depth_exceeded", e.code());
  }

  @Test
  void hostFunctionReturningNullIsATypeErrorNotALeakedNull() {
    EvalOptions options = EvalOptions.builder().hostFunction("f", args -> null).build();
    for (String src : List.of("x = f()\n", "x = f() + 1\n", "f()\n", "@v = f()\ns = a$v\n")) {
      EvalException e = assertThrows(EvalException.class, () -> eval(src, options), src);
      assertEquals("scorium::eval::type_error", e.code(), src);
    }
    EvalOptions nested =
        EvalOptions.builder()
            .hostFunction(
                "g",
                args -> new Value.ListValue(java.util.Arrays.asList(new Value.IntValue(1), null)))
            .build();
    assertEquals(
        "scorium::eval::type_error",
        assertThrows(EvalException.class, () -> eval("x = g()\n", nested)).code());
  }

  @Test
  void hostExceptionWithoutAMessageStillGetsAUsefulOne() {
    EvalOptions options =
        EvalOptions.builder()
            .hostFunction(
                "g",
                args -> {
                  throw new IllegalStateException();
                })
            .build();
    EvalException e = assertThrows(EvalException.class, () -> eval("x = g()\n", options));
    assertEquals("scorium::eval::type_error", e.code());
    assertEquals("host function `g` failed: IllegalStateException", e.getMessage());
  }

  @Test
  void nullBuilderArgumentsFailFastOrMeanTheDefault() {
    List<Entry> entries =
        eval("x = 1\n", EvalOptions.builder().sandbox(null).includePolicy(null).build());
    assertEquals(new Value.IntValue(1), leaf(entries, "x"));
    NullPointerException fn =
        assertThrows(
            NullPointerException.class, () -> EvalOptions.builder().hostFunction("f", null));
    assertEquals("host function `f` must not be null", fn.getMessage());
    NullPointerException value =
        assertThrows(NullPointerException.class, () -> EvalOptions.builder().hostValue("v", null));
    assertTrue(value.getMessage().contains("host value `v`"));
    assertThrows(
        NullPointerException.class,
        () -> EvalOptions.builder().hostValue("s", new Value.StringValue(null)));
    NullPointerException src =
        assertThrows(NullPointerException.class, () -> Parser.parse(null, ParseOptions.DEFAULT));
    assertTrue(src.getMessage().contains("must not be null"));
  }

  @Test
  void digitLedBareWordsEvaluateToTheirText() {
    List<Entry> entries =
        eval("res = 1920x1080\nip = 10.0.0.1\nday = 2024-01-15\nd = 1-2\nsum = 1 - 2\n");
    assertEquals(new Value.StringValue("1920x1080"), leaf(entries, "res"));
    assertEquals(new Value.StringValue("10.0.0.1"), leaf(entries, "ip"));
    assertEquals(new Value.StringValue("2024-01-15"), leaf(entries, "day"));
    assertEquals(new Value.StringValue("1-2"), leaf(entries, "d"));
    assertEquals(new Value.IntValue(-1), leaf(entries, "sum"));
  }

  @Test
  void smallestIntIsWrittenAsAnExpression() {
    assertEquals(
        new Value.IntValue(Long.MIN_VALUE), leaf(eval("x = -9223372036854775807 - 1\n"), "x"));
  }

  @Test
  void reassignmentStopsAtNodeBoundaries() {
    List<Entry> entries =
        eval(
            """
        local x = 1
        n {
            x = 2
        }
        y = x
        """);
    assertEquals(new Value.IntValue(2), leaf(node(entries, "n").children(), "x"));
    assertEquals(new Value.IntValue(1), leaf(entries, "y"));
  }

  @Test
  void localsDeclaredInTheSameNodeBodyAreStillReassignable() {
    List<Entry> entries =
        eval(
            """
        n {
            local x = 1
            x = 2
            if true then
                x = x + 1
            end
            y = x
        }
        local i = 0
        while i < 3 do
            i = i + 1
        end
        r = i
        """);
    List<Entry> children = node(entries, "n").children();
    assertEquals(1, children.size());
    assertEquals(new Value.IntValue(3), leaf(children, "y"));
    assertEquals(new Value.IntValue(3), leaf(entries, "r"));
  }

  @Test
  void parametersAndLoopVariablesAreNeverReassigned() {
    List<Entry> entries =
        eval(
            """
        fn f(a) {
            a = a + 1
            return a
        }
        x = f(1)
        for i = 1, 2 do
            i = 5
        end
        """);
    assertEquals(new Value.IntValue(1), leaf(entries, "x"));
    assertEquals(new Value.IntValue(2), leaf(entries, "a"));
    assertEquals(
        2,
        entries.stream()
            .filter(e -> e instanceof Entry.LeafEntry l && l.key().equals("i"))
            .count());
  }

  @Test
  void integerForLoopsCountInExactIntegers() {
    List<Entry> once = eval("for i = 9007199254740993, 9007199254740993 do\n    x = i\nend\n");
    assertEquals(1, once.size());
    assertEquals(new Value.IntValue(9007199254740993L), leaf(once, "x"));

    List<Entry> top = eval("for i = 9223372036854775806, 9223372036854775807 do\n    x = i\nend\n");
    assertEquals(2, top.size());
    assertEquals(new Value.IntValue(Long.MAX_VALUE), ((Entry.LeafEntry) top.get(1)).value());

    List<Entry> down =
        eval("for i = -9223372036854775807, -9223372036854775807 - 1, -1 do\n    x = i\nend\n");
    assertEquals(2, down.size());
    assertEquals(new Value.IntValue(Long.MIN_VALUE), ((Entry.LeafEntry) down.get(1)).value());
  }

  @Test
  void floatForLoopsStillWork() {
    List<Entry> entries = eval("for i = 0, 1, 0.5 do\n    x = i\nend\n");
    assertEquals(3, entries.size());
    assertEquals(new Value.IntValue(0), ((Entry.LeafEntry) entries.get(0)).value());
    assertEquals(new Value.FloatValue(0.5), ((Entry.LeafEntry) entries.get(1)).value());
    assertEquals(new Value.IntValue(1), ((Entry.LeafEntry) entries.get(2)).value());
  }

  private static EvalOptions includeOptions(Path base, boolean allowParentTraversal) {
    return EvalOptions.builder()
        .baseDir(base.toString())
        .includePolicy(new IncludePolicy(true, allowParentTraversal))
        .build();
  }

  private static String includeError(String src, EvalOptions options) {
    return assertThrows(EvalException.class, () -> eval(src, options)).code();
  }

  @Test
  void absolutePathsStayDeniedEvenWithParentTraversalAllowed(@TempDir Path dir) throws IOException {
    Path secret = dir.resolve("secret.scor");
    Files.writeString(secret, "s = 1\n");
    Path root = Files.createDirectory(dir.resolve("root"));
    String src = "include \"" + secret.toString().replace("\\", "\\\\") + "\"\n";
    assertEquals(
        "scorium::eval::include_path_denied", includeError(src, includeOptions(root, true)));
    assertEquals(
        "scorium::eval::include_path_denied", includeError(src, includeOptions(root, false)));
  }

  @Test
  void parentTraversalMovesInsideTheRootButNeverOutOfIt(@TempDir Path dir) throws IOException {
    Files.writeString(dir.resolve("outside.scor"), "o = 1\n");
    Path root = Files.createDirectory(dir.resolve("root"));
    Files.writeString(root.resolve("theme.scor"), "t = 1\n");
    Path sub = Files.createDirectory(root.resolve("sub"));
    Files.writeString(sub.resolve("a.scor"), "include \"../theme.scor\"\n");
    Files.writeString(sub.resolve("b.scor"), "include \"../../outside.scor\"\n");

    List<Entry> entries = eval("include \"sub/a.scor\"\n", includeOptions(root, true));
    assertEquals(new Value.IntValue(1), leaf(entries, "t"));
    assertEquals(
        "scorium::eval::include_path_denied",
        includeError("include \"sub/a.scor\"\n", includeOptions(root, false)));
    // The root stays the entry's directory for nested includes, and `..` never leaves it.
    assertEquals(
        "scorium::eval::include_path_denied",
        includeError("include \"sub/b.scor\"\n", includeOptions(root, true)));
    assertEquals(
        "scorium::eval::include_path_denied",
        includeError("include \"../outside.scor\"\n", includeOptions(root, true)));
    // A missing target outside the root is denied too, not reported as an I/O error.
    assertEquals(
        "scorium::eval::include_path_denied",
        includeError("include \"../missing.scor\"\n", includeOptions(root, true)));
  }

  @Test
  void symlinkEscapesStayDeniedEvenWithParentTraversalAllowed(@TempDir Path dir)
      throws IOException {
    Path outside = Files.createDirectory(dir.resolve("outside"));
    Files.writeString(outside.resolve("secret.scor"), "s = 1\n");
    Path root = Files.createDirectory(dir.resolve("root"));
    Path inner = Files.createDirectory(root.resolve("x"));
    Files.createDirectory(inner.resolve("y"));
    Files.writeString(root.resolve("secret.scor"), "inside = 1\n");
    try {
      Files.createSymbolicLink(root.resolve("link.scor"), outside.resolve("secret.scor"));
      Files.createSymbolicLink(root.resolve("dangling.scor"), dir.resolve("missing.scor"));
      Files.createSymbolicLink(root.resolve("a"), inner.resolve("y"));
    } catch (UnsupportedOperationException | IOException e) {
      org.junit.jupiter.api.Assumptions.abort("symlinks unavailable: " + e);
    }
    for (boolean allow : new boolean[] {false, true}) {
      assertEquals(
          "scorium::eval::include_path_denied",
          includeError("include \"link.scor\"\n", includeOptions(root, allow)));
      // A dangling link has no target; its nearest existing ancestor is the root, so it is the
      // ordinary I/O error of a missing file.
      assertEquals(
          "scorium::eval::include_io",
          includeError("include \"dangling.scor\"\n", includeOptions(root, allow)));
    }
    // `a/../../secret.scor` is root/secret.scor through the symlink (root/x/y/../..), but
    // root/../secret.scor lexically: the physical file is what is checked and read. Windows
    // resolves `..` lexically before following links, so this part only holds on POSIX systems.
    if (!System.getProperty("os.name", "")
        .toLowerCase(java.util.Locale.ROOT)
        .startsWith("windows")) {
      List<Entry> entries = eval("include \"a/../../secret.scor\"\n", includeOptions(root, true));
      assertEquals(new Value.IntValue(1), leaf(entries, "inside"));
    }
  }

  @Test
  void missingIncludeIsStillAnIoError(@TempDir Path dir) {
    assertEquals(
        "scorium::eval::include_io",
        includeError("include \"missing.scor\"\n", includeOptions(dir, false)));
  }

  @Test
  void relativeAndEmptyBaseDirsAreMadeAbsoluteFirst(@TempDir Path dir) throws IOException {
    // A relative base needs a directory reachable from the working directory; on Windows the
    // temp dir can sit on another drive, so the directory is created under build/ instead.
    Path relativeDir =
        Files.createTempDirectory(Files.createDirectories(Path.of("build")), "relbase");
    try {
      Files.writeString(relativeDir.resolve("a.scor"), "s = 1\n");
      EvalOptions relative = EvalOptions.builder().baseDir(relativeDir.toString()).build();
      assertEquals(new Value.IntValue(1), leaf(eval("include \"a.scor\"\n", relative), "s"));
    } finally {
      Files.deleteIfExists(relativeDir.resolve("a.scor"));
      Files.deleteIfExists(relativeDir);
    }
    // An empty base means the working directory; a missing file there is an I/O error, not a
    // blanket denial.
    EvalOptions empty = EvalOptions.builder().baseDir("").build();
    assertEquals(
        "scorium::eval::include_io",
        includeError("include \"scorium-no-such-include.scor\"\n", empty));
  }

  @Test
  void filesystemRootWorksAsTheIncludeRoot(@TempDir Path dir) throws IOException {
    Path real = dir.toRealPath();
    Files.writeString(real.resolve("a.scor"), "s = 1\n");
    Path root = real.getRoot();
    String relative = root.relativize(real.resolve("a.scor")).toString().replace('\\', '/');
    EvalOptions options = includeOptions(root, false);
    assertEquals(new Value.IntValue(1), leaf(eval("include \"" + relative + "\"\n", options), "s"));
  }

  @Test
  void scriptWithBracesInLuaStringsStillRaisesScriptError() {
    EvalException e =
        assertThrows(EvalException.class, () -> eval("script {\n  local s = \"}\"\n}\n"));
    assertEquals("scorium::eval::script_error", e.code());
  }

  private static EvalOptions limits(int steps, int stringBytes, int listItems) {
    return EvalOptions.builder()
        .sandbox(new SandboxOptions(1_000_000, 256, steps, stringBytes, listItems))
        .build();
  }

  private static String evalError(String src, EvalOptions options) {
    return assertThrows(EvalException.class, () -> eval(src, options)).code();
  }

  @Test
  void stepBudgetCountsLoopIterationsAndCallsAndAllowsExactlyTheLimit() {
    String src = "fn f() {\n}\nfor i = 1, 2 do\n    f()\nend\n";
    assertEquals(List.of(), eval(src, limits(4, 1 << 20, 1000)));
    assertEquals("scorium::eval::step_budget_exceeded", evalError(src, limits(3, 1 << 20, 1000)));
    String fib =
        "fn fib(n) {\n    if n < 2 then\n        return n\n    end\n"
            + "    return fib(n - 1) + fib(n - 2)\n}\nx = fib(30)\n";
    assertEquals(
        "scorium::eval::step_budget_exceeded", evalError(fib, limits(1000, 1 << 20, 1000)));
  }

  @Test
  void hostCallsCountAsSteps() {
    EvalOptions options =
        EvalOptions.builder()
            .sandbox(new SandboxOptions(1_000_000, 256, 2, 1 << 20, 1000))
            .hostFunction("h", args -> new Value.NilValue())
            .build();
    assertEquals(2, eval("a = h()\nb = h()\n", options).size());
    assertEquals(
        "scorium::eval::step_budget_exceeded",
        assertThrows(EvalException.class, () -> eval("a = h()\nb = h()\nc = h()\n", options))
            .code());
  }

  @Test
  void stringSizeLimitCountsUtf8BytesOnEveryProducedString() {
    assertEquals(new Value.StringValue("éé"), leaf(eval("x = \"éé\"\n", limits(100, 4, 10)), "x"));
    assertEquals(
        "scorium::eval::string_size_exceeded", evalError("x = \"éé\"\n", limits(100, 3, 10)));
    String interp = "@a = abcdefghij\n@b = $a$a\nx = $b\n";
    assertEquals(
        new Value.StringValue("abcdefghijabcdefghij"),
        leaf(eval(interp, limits(100, 20, 10)), "x"));
    assertEquals("scorium::eval::string_size_exceeded", evalError(interp, limits(100, 19, 10)));
    assertEquals(
        "scorium::eval::string_size_exceeded", evalError("x = abcd\n", limits(100, 3, 10)));
    EvalOptions host =
        EvalOptions.builder()
            .sandbox(new SandboxOptions(1_000_000, 256, 100, 3, 10))
            .hostFunction("h", args -> new Value.ListValue(List.of(new Value.StringValue("abcd"))))
            .build();
    assertEquals(
        "scorium::eval::string_size_exceeded",
        assertThrows(EvalException.class, () -> eval("x = h()\n", host)).code());
  }

  @Test
  void listSizeLimitAppliesPerListToLiteralsAndHostResults() {
    assertEquals(1, eval("x = [[1, 2, 3], [4, 5, 6]]\n", limits(100, 100, 3)).size());
    assertEquals(
        "scorium::eval::list_size_exceeded", evalError("x = [1, 2, 3, 4]\n", limits(100, 100, 3)));
    EvalOptions host =
        EvalOptions.builder()
            .sandbox(new SandboxOptions(1_000_000, 256, 100, 100, 1))
            .hostFunction(
                "h",
                args ->
                    new Value.ListValue(
                        List.of(
                            new Value.ListValue(
                                List.of(new Value.IntValue(1), new Value.IntValue(2))))))
            .build();
    assertEquals(
        "scorium::eval::list_size_exceeded",
        assertThrows(EvalException.class, () -> eval("x = h()\n", host)).code());
  }

  @Test
  void bareReturnGivesNilAndNeverReadsTheNextLine() {
    List<Entry> entries =
        eval("fn f() {\n    return\n    z = 5\n}\nfn g() {\n    return }\nx = f()\ny = g()\n");
    assertEquals(new Value.NilValue(), leaf(entries, "x"));
    assertEquals(new Value.NilValue(), leaf(entries, "y"));
  }

  @Test
  void interpolationNameIsTheLongestIdentRunIncludingDashes() {
    List<Entry> entries = eval("local a-b = 2\nlocal mod = m\nx = $a-b\nk = $mod+Return\n");
    assertEquals(new Value.StringValue("2"), leaf(entries, "x"));
    assertEquals(new Value.StringValue("m+Return"), leaf(entries, "k"));
  }
}
