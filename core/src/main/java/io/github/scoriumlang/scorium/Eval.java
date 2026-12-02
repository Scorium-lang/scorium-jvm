package io.github.scoriumlang.scorium;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Evaluates the full language core (scorium-spec §1-3, §6) except {@code script {}} -- see
 * README.md "Current scope". Ported from scorium-go's {@code eval.go}; see {@link EvalContext} for
 * the mutable-state design this relies on.
 */
public final class Eval {

  private Eval() {}

  /** Stack reserved per allowed Scorium call level when evaluating on a dedicated thread. */
  private static final long STACK_BYTES_PER_CALL_LEVEL = 8 * 1024;

  private static final long MAX_EVAL_STACK_BYTES = 256L << 20;

  /**
   * Evaluates {@code doc}. With a {@link SandboxOptions#maxFunctionCallDepth()} above the default,
   * evaluation runs on a dedicated thread whose stack is sized for that depth (scorium-spec §3: a
   * configured depth must be reachable without exhausting the host stack), and this call blocks
   * until it finishes; host functions then run on that thread. If even that stack runs out, the
   * evaluation fails with {@code scorium::eval::call_depth_exceeded}, never a {@link
   * StackOverflowError}.
   */
  public static List<Entry> evaluate(Document doc, EvalOptions options) {
    EvalOptions opts = options == null ? EvalOptions.DEFAULT : options;
    int depth = opts.sandbox().maxFunctionCallDepth();
    if (depth <= SandboxOptions.DEFAULT.maxFunctionCallDepth()) {
      return evaluateHere(doc, opts);
    }
    long stackBytes =
        Math.min(MAX_EVAL_STACK_BYTES, (1L << 20) + depth * STACK_BYTES_PER_CALL_LEVEL);
    Object[] outcome = new Object[1];
    Thread worker =
        new Thread(
            null,
            () -> {
              try {
                outcome[0] = evaluateHere(doc, opts);
              } catch (RuntimeException | Error e) {
                outcome[0] = e;
              }
            },
            "scorium-eval",
            stackBytes);
    worker.start();
    boolean interrupted = false;
    while (true) {
      try {
        worker.join();
        break;
      } catch (InterruptedException e) {
        // Evaluation has no cancellation points; finish waiting and restore the flag.
        interrupted = true;
      }
    }
    if (interrupted) {
      Thread.currentThread().interrupt();
    }
    if (outcome[0] instanceof RuntimeException e) {
      throw e;
    }
    if (outcome[0] instanceof Error e) {
      throw e;
    }
    @SuppressWarnings("unchecked")
    List<Entry> entries = (List<Entry>) outcome[0];
    return entries;
  }

  private static List<Entry> evaluateHere(Document doc, EvalOptions opts) {
    SandboxOptions sandbox = opts.sandbox();
    String baseDir = opts.baseDir();
    if (baseDir == null) {
      baseDir = System.getProperty("user.dir");
    }
    SourceFile source = doc.source() != null ? doc.source() : new SourceFile("<input>", "");
    List<Map<String, Binding>> locals = new ArrayList<>();
    locals.add(new LinkedHashMap<>());
    List<Entry> sink = new ArrayList<>();
    EvalContext ctx =
        new EvalContext(
            source,
            new LinkedHashMap<>(),
            locals,
            new LinkedHashMap<>(),
            opts.hostFunctions(),
            opts.hostValues(),
            sink,
            baseDir,
            List.of(),
            opts.includePolicy(),
            opts.includeResolver(),
            sandbox.maxLoopIterations(),
            sandbox.maxFunctionCallDepth(),
            new EvalBudget());
    ctx.includeRoot = baseDir;
    ctx.sandbox = sandbox;
    Flow f;
    try {
      f = evalItems(doc.items(), ctx);
    } catch (StackOverflowError e) {
      // Only Scorium function recursion can nest evaluation without a parser-enforced bound, so a
      // host stack too small for the configured max_function_call_depth surfaces as that limit
      // rather than as a JVM error (scorium-spec §6). The whole evaluation is abandoned, so no
      // partially-unwound state escapes.
      throw new EvalException(
          "scorium::eval::call_depth_exceeded",
          "function calls nested deeper than the host stack allows, before reaching the configured"
              + " limit of "
              + ctx.maxFunctionCallDepth);
    }
    if (f instanceof Flow.Return ret) {
      SourceSpan span = ret.span() != null ? ret.span() : new SourceSpan(0, 1);
      throw new EvalException(
          "scorium::eval::return_outside_function",
          "`return` is only valid inside a Scorium function",
          ctx.source,
          span);
    }
    return sink;
  }

  private static Flow evalItems(List<Item> items, EvalContext ctx) {
    for (Item item : items) {
      Flow f = evalItem(item, ctx);
      if (f instanceof Flow.Return) {
        return f;
      }
    }
    return Flow.NORMAL;
  }

  /**
   * Runs {@code body} with a fresh, popped-after block scope (node bodies, if/while bodies) -- so a
   * {@code local} declared inside doesn't leak to siblings evaluated afterward.
   */
  private static Flow evalBlockScoped(List<Item> body, EvalContext ctx) {
    ctx.locals.add(new LinkedHashMap<>());
    try {
      return evalItems(body, ctx);
    } finally {
      ctx.locals.remove(ctx.locals.size() - 1);
    }
  }

  private static Value resolveLocal(EvalContext ctx, String name) {
    for (int idx = ctx.locals.size() - 1; idx >= 0; idx--) {
      Binding b = ctx.locals.get(idx).get(name);
      if (b != null) {
        return b.value;
      }
    }
    return null;
  }

  /**
   * §1 resolution step 3: a leaf emitted earlier in the *same* body ({@code ctx.sink} is swapped
   * per node body, so this never reaches an ancestor body). Most recent match wins if a key
   * repeats.
   */
  private static Value resolveSiblingLeaf(EvalContext ctx, String name) {
    List<Entry> sink = ctx.sink;
    for (int idx = sink.size() - 1; idx >= 0; idx--) {
      if (sink.get(idx) instanceof Entry.LeafEntry(String key, Value value, SourceSpan ignored)
          && key.equals(name)) {
        return value;
      }
    }
    return null;
  }

  /**
   * Whether {@code name} resolves to anything bindable (steps 1-4 of §1). Used to decide the
   * uncalled-member fallback-to-string rule.
   */
  private static boolean isBound(EvalContext ctx, String name) {
    return resolveLocal(ctx, name) != null
        || ctx.atVars.containsKey(name)
        || resolveSiblingLeaf(ctx, name) != null
        || ctx.hostValues.containsKey(name);
  }

  /**
   * §1's leaf-reassignment rule, matching scorium-rs: {@code key = value} updates a {@code local}
   * in place only when that local was declared inside the innermost open node body (or anywhere
   * when no node is open). A local declared outside that body -- in an enclosing node, or in the
   * function whose body opened the node -- is out of reach, and the leaf emits. A function
   * parameter or {@code for}-loop variable is never reassigned this way either, so a leaf named
   * like one still emits. Stops at the first (innermost) match -- lexical shadowing.
   */
  private static boolean setLocalIfExists(EvalContext ctx, String name, Value value) {
    for (int idx = ctx.locals.size() - 1; idx >= ctx.nodeBoundary; idx--) {
      Binding b = ctx.locals.get(idx).get(name);
      if (b != null) {
        if (!b.reassignable) {
          return false;
        }
        b.value = value;
        return true;
      }
    }
    return false;
  }

  private static Flow evalItem(Item item, EvalContext ctx) {
    try {
      return evalItemInner(item, ctx);
    } catch (ScoriumException e) {
      e.attachContext(ctx.source, item.span());
      throw e;
    }
  }

  private static Flow evalItemInner(Item item, EvalContext ctx) {
    SourceSpan span = item.span();
    return switch (item.kind()) {
      case ItemKind.VarDef(String name, Expr value) -> {
        ctx.atVars.put(name, evalExpr(value, ctx));
        yield Flow.NORMAL;
      }
      case ItemKind.LocalStmt(String name, Expr value) -> {
        ctx.currentFrame().put(name, new Binding(evalExpr(value, ctx), true));
        yield Flow.NORMAL;
      }
      case ItemKind.LeafDecl(String key, Expr value) -> {
        Value v = evalExpr(value, ctx);
        if (!setLocalIfExists(ctx, key, v)) {
          ctx.sink.add(new Entry.LeafEntry(key, v, span));
        }
        yield Flow.NORMAL;
      }
      case ItemKind.NodeDecl(String name, HeaderValue header, List<Item> body) -> {
        String headerText = header != null ? header.text() : null;
        List<Entry> children = new ArrayList<>();
        EvalContext childCtx = new EvalContext(ctx);
        childCtx.sink = children;
        childCtx.nodeBoundary = ctx.locals.size();
        Flow f = evalBlockScoped(body, childCtx);
        if (f instanceof Flow.Return) {
          yield f;
        }
        ctx.sink.add(new Entry.NodeEntry(name, headerText, children, span));
        yield Flow.NORMAL;
      }
      case ItemKind.FnDef fn -> {
        ctx.functions.put(fn.name(), fn);
        yield Flow.NORMAL;
      }
      case ItemKind.ScriptBlock ignored ->
          // Explicit-error requirement (scorium-spec §1/§5): a build that
          // doesn't embed Lua must raise a clear diagnostic on script{},
          // never silently skip it or treat the body as a no-op.
          throw new EvalException(
              "scorium::eval::script_error",
              "script {} execution is not implemented in scorium-jvm (no Lua VM embedded; see scorium-spec §7, still unapproved)");
      case ItemKind.IncludeStmt(Expr path) -> {
        Value pathVal = evalExpr(path, ctx);
        if (!(pathVal instanceof Value.StringValue(String pathStr))) {
          throw new EvalException(
              "scorium::eval::type_error",
              "an include path must be a string, found " + Values.typeName(pathVal));
        }
        yield execInclude(pathStr, ctx, span);
      }
      case ItemKind.ExprStmt(Expr expr) -> {
        execCallStmt(expr, span, ctx);
        yield Flow.NORMAL;
      }
      case ItemKind.IfStmt(
              Expr cond,
              List<Item> thenBody,
              List<IfBranch> elifs,
              List<Item> elseBody,
              boolean hasElse) -> {
        if (evalTruthy(cond, ctx)) {
          yield evalBlockScoped(thenBody, ctx);
        }
        for (IfBranch branch : elifs) {
          if (evalTruthy(branch.cond(), ctx)) {
            yield evalBlockScoped(branch.body(), ctx);
          }
        }
        yield hasElse ? evalBlockScoped(elseBody, ctx) : Flow.NORMAL;
      }
      case ItemKind.ForStmt forStmt -> evalFor(forStmt, ctx);
      case ItemKind.WhileStmt(Expr cond, List<Item> body) -> {
        while (evalTruthy(cond, ctx)) {
          checkLoopBudget(ctx);
          Flow f = evalBlockScoped(body, ctx);
          if (f instanceof Flow.Return) {
            yield f;
          }
        }
        yield Flow.NORMAL;
      }
      case ItemKind.ReturnStmt(Expr value) -> {
        Value v = value == null ? new Value.NilValue() : evalExpr(value, ctx);
        yield new Flow.Return(v, span);
      }
    };
  }

  private static boolean evalTruthy(Expr expr, EvalContext ctx) {
    return Values.isTruthy(evalExpr(expr, ctx));
  }

  /**
   * A numeric {@code for} loop (scorium-spec §3). When start, stop and step are all {@code Int} the
   * loop counts in exact 64-bit integers, so values above 2^53 neither round nor stall, and a step
   * that would overflow ends the loop. Otherwise it counts in {@code double}, binding the loop
   * variable as an {@code Int} whenever the current value is whole and in range.
   */
  private static Flow evalFor(ItemKind.ForStmt it, EvalContext ctx) {
    Value start = evalExpr(it.start(), ctx);
    Value stop = evalExpr(it.stop(), ctx);
    Value step = it.step() != null ? evalExpr(it.step(), ctx) : new Value.IntValue(1);
    if (start instanceof Value.IntValue(long first)
        && stop instanceof Value.IntValue(long last)
        && step instanceof Value.IntValue(long inc)) {
      if (inc == 0) {
        throw new EvalException("scorium::eval::type_error", "a `for` step of 0 is invalid");
      }
      long i = first;
      while (inc > 0 ? i <= last : i >= last) {
        Flow f = runForBody(it, new Value.IntValue(i), ctx);
        if (f instanceof Flow.Return) {
          return f;
        }
        try {
          i = Math.addExact(i, inc);
        } catch (ArithmeticException overflow) {
          break;
        }
      }
      return Flow.NORMAL;
    }
    double startN = Values.requireNumber(start);
    double stopN = Values.requireNumber(stop);
    double stepN = Values.requireNumber(step);
    if (stepN == 0) {
      throw new EvalException("scorium::eval::type_error", "a `for` step of 0 is invalid");
    }
    for (double i = startN; (stepN > 0 && i <= stopN) || (stepN < 0 && i >= stopN); i += stepN) {
      boolean wholeInRange = i == Math.floor(i) && i >= -0x1p63 && i < 0x1p63;
      Value loopVal = wholeInRange ? new Value.IntValue((long) i) : new Value.FloatValue(i);
      Flow f = runForBody(it, loopVal, ctx);
      if (f instanceof Flow.Return) {
        return f;
      }
    }
    return Flow.NORMAL;
  }

  private static Flow runForBody(ItemKind.ForStmt it, Value loopVal, EvalContext ctx) {
    checkLoopBudget(ctx);
    ctx.locals.add(new LinkedHashMap<>(Map.of(it.varName(), new Binding(loopVal, false))));
    try {
      return evalItems(it.body(), ctx);
    } finally {
      ctx.locals.remove(ctx.locals.size() - 1);
    }
  }

  /**
   * Handles a standalone call statement (always a {@link Expr.Call} -- the parser doesn't accept
   * any other shape at statement position). A call to a <em>host</em> function (not a Scorium
   * {@code fn}) emits a hostCall entry recording its name, arguments, and result; anything else (a
   * Scorium {@code fn} call, whose body already emits its own entries) is just evaluated for its
   * side effect.
   */
  private static void execCallStmt(Expr expr, SourceSpan span, EvalContext ctx) {
    if (expr instanceof Expr.Call(Expr callee, List<Expr> argExprs)
        && callee instanceof Expr.Ident(String name)
        && !ctx.functions.containsKey(name)
        && ctx.hostFunctions.get(name) instanceof HostFunction hostFn) {
      List<Value> args = evalExprs(argExprs, ctx);
      Value result = callHost(name, hostFn, args, ctx);
      ctx.sink.add(new Entry.HostCallEntry(name, args, result, span));
      return;
    }
    evalExpr(
        expr, ctx); // side effect only: any entries the callee's body produces land in ctx.sink
  }

  /** Where an include is displayed and resolved from, and the file actually read. */
  private record IncludeTarget(Path display, Path read) {}

  /**
   * Enforces path containment (scorium-spec §6).
   *
   * <ol>
   *   <li>An absolute path is always denied; a textual {@code ..} component is denied unless the
   *       host opted into {@link IncludePolicy#allowParentTraversal}.
   *   <li>Whatever the traversal setting, because a {@code ..}-free path can still escape through a
   *       symlink, the canonical target must lie inside the canonical include root. The root is the
   *       evaluation's starting base directory (made absolute first, so an empty or relative base
   *       works) and stays fixed for nested includes, so {@code ..} can move between directories
   *       inside it but never out of it.
   *   <li>A target that does not exist is checked through its nearest existing ancestor: inside the
   *       root the include goes on to fail with {@code include_io}, outside it is denied. Any other
   *       canonicalization failure denies (fail closed).
   * </ol>
   *
   * <p>The file read is the canonical path that was checked, never a lexically normalized one that
   * a symlink followed by {@code ..} could point elsewhere.
   */
  private static IncludeTarget checkIncludePath(String pathStr, EvalContext ctx) {
    if (!ctx.includePolicy.enabled()) {
      throw new EvalException(
          "scorium::eval::includes_disabled", "`include` is disabled by the host application");
    }
    Path relative;
    try {
      relative = Path.of(pathStr);
    } catch (InvalidPathException e) {
      throw includeDenied(pathStr, "is not a valid path");
    }
    if (relative.isAbsolute()
        || relative.getRoot() != null
        || pathStr.startsWith("/")
        || pathStr.startsWith("\\")) {
      throw includeDenied(pathStr, "is absolute; include paths must be relative");
    }
    if (!ctx.includePolicy.allowParentTraversal() && hasParentComponent(pathStr)) {
      throw includeDenied(pathStr, "uses `..`, which the host's include policy denies");
    }
    Path root;
    try {
      root = absolute(ctx.includeRoot).toRealPath();
    } catch (IOException e) {
      throw includeDenied(pathStr, "cannot be checked: the include root does not resolve");
    }
    Path target = absolute(ctx.baseDir).resolve(relative);
    Path display = target.normalize();
    try {
      Path real = target.toRealPath();
      if (!real.startsWith(root)) {
        throw includeDenied(pathStr, "escapes the include root");
      }
      return new IncludeTarget(display, real);
    } catch (NoSuchFileException missing) {
      for (Path ancestor = target.getParent(); ancestor != null; ancestor = ancestor.getParent()) {
        Path realAncestor;
        try {
          realAncestor = ancestor.toRealPath();
        } catch (NoSuchFileException e) {
          continue;
        } catch (IOException e) {
          throw includeDenied(pathStr, "cannot be resolved");
        }
        if (!realAncestor.startsWith(root)) {
          throw includeDenied(pathStr, "escapes the include root");
        }
        return new IncludeTarget(display, target); // missing inside the root: include_io
      }
      throw includeDenied(pathStr, "cannot be resolved");
    } catch (IOException e) {
      throw includeDenied(pathStr, "cannot be resolved");
    }
  }

  private static Path absolute(String dir) {
    return Path.of(dir == null ? "" : dir).toAbsolutePath();
  }

  private static EvalException includeDenied(String pathStr, String why) {
    return new EvalException(
        "scorium::eval::include_path_denied", "include path `" + pathStr + "` " + why);
  }

  private static boolean hasParentComponent(String p) {
    for (String part : p.split("[/\\\\]+")) {
      if (part.equals("..")) {
        return true;
      }
    }
    return false;
  }

  /**
   * Host-resolver path for {@code include} -- skips filesystem containment checks entirely (a
   * custom resolver owns its own path-safety policy) and drives resolution/loading through {@link
   * IncludeResolver} instead of {@link Files}/{@link Path}.
   */
  private static Flow execIncludeViaResolver(
      IncludeResolver resolver, String pathStr, EvalContext ctx, SourceSpan span) {
    if (!ctx.includePolicy.enabled()) {
      throw new EvalException(
          "scorium::eval::includes_disabled", "`include` is disabled by the host application");
    }
    ResolvedInclude resolved;
    try {
      resolved = resolver.resolve(ctx.baseDir, pathStr);
    } catch (RuntimeException e) {
      throw new EvalException(
          "scorium::eval::include_path_denied",
          "include path `" + pathStr + "` was denied by the host resolver");
    }
    if (ctx.includeStack.contains(resolved.key())) {
      List<String> chain = new ArrayList<>(ctx.includeStack);
      chain.add(resolved.key());
      throw new EvalException(
          "scorium::eval::include_cycle", "include cycle detected: " + String.join(" -> ", chain));
    }
    String content;
    try {
      content = resolver.load(resolved.key());
    } catch (RuntimeException e) {
      throw new EvalException(
          "scorium::eval::include_io",
          "failed to read include `" + pathStr + "`: " + e.getMessage());
    }
    Document includedDoc;
    try {
      includedDoc = Parser.parse(content, new ParseOptions(resolved.key()));
    } catch (ScoriumException e) {
      throw new EvalException(
          "scorium::eval::include_parse",
          "include `" + pathStr + "` failed to parse: " + e.getMessage());
    }
    ctx.sink.add(new Entry.IncludeEntry(pathStr, span));
    SourceFile includedSource =
        includedDoc.source() != null
            ? includedDoc.source()
            : new SourceFile(resolved.key(), content);

    EvalContext childCtx = new EvalContext(ctx);
    childCtx.source = includedSource;
    childCtx.baseDir = resolved.base();
    List<String> newStack = new ArrayList<>(ctx.includeStack);
    newStack.add(resolved.key());
    childCtx.includeStack = newStack;
    return evalItems(includedDoc.items(), childCtx);
  }

  private static Flow execInclude(String pathStr, EvalContext ctx, SourceSpan span) {
    if (ctx.includeResolver != null) {
      return execIncludeViaResolver(ctx.includeResolver, pathStr, ctx, span);
    }
    IncludeTarget target = checkIncludePath(pathStr, ctx);
    String resolved = target.display().toString();
    String canonical = target.read().toString();
    if (ctx.includeStack.contains(canonical)) {
      List<String> chain = new ArrayList<>(ctx.includeStack);
      chain.add(canonical);
      throw new EvalException(
          "scorium::eval::include_cycle", "include cycle detected: " + String.join(" -> ", chain));
    }
    String content;
    try {
      content = Files.readString(target.read());
    } catch (IOException e) {
      throw new EvalException(
          "scorium::eval::include_io",
          "failed to read include `" + pathStr + "`: " + e.getMessage());
    }
    Document includedDoc;
    try {
      includedDoc = Parser.parse(content, new ParseOptions(resolved));
    } catch (ScoriumException e) {
      throw new EvalException(
          "scorium::eval::include_parse",
          "include `" + pathStr + "` failed to parse: " + e.getMessage());
    }
    ctx.sink.add(new Entry.IncludeEntry(pathStr, span));
    SourceFile includedSource =
        includedDoc.source() != null ? includedDoc.source() : new SourceFile(resolved, content);

    EvalContext childCtx = new EvalContext(ctx);
    childCtx.source = includedSource;
    Path parent = Path.of(resolved).getParent();
    childCtx.baseDir = parent != null ? parent.toString() : ctx.baseDir;
    List<String> newStack = new ArrayList<>(ctx.includeStack);
    newStack.add(canonical);
    childCtx.includeStack = newStack;
    // Shares sink/variables/functions by reference and propagates
    // `return` through an include reached from a Scorium function.
    return evalItems(includedDoc.items(), childCtx);
  }

  /**
   * Enforces the total for/while iterations allowed across one whole evaluation (scorium-spec §3),
   * not per-loop.
   */
  private static void checkLoopBudget(EvalContext ctx) {
    ctx.budget.loopIterationsUsed++;
    if (ctx.budget.loopIterationsUsed > ctx.maxLoopIterations) {
      throw new EvalException(
          "scorium::eval::loop_budget_exceeded",
          "loop budget exceeded ("
              + ctx.maxLoopIterations
              + " iterations); this program may not terminate");
    }
    countStep(ctx);
  }

  /**
   * Counts one evaluation step (scorium-spec §3): a loop iteration about to run, or a Scorium or
   * host function call starting. A limit of N allows exactly N steps.
   */
  private static void countStep(EvalContext ctx) {
    ctx.budget.stepsUsed++;
    if (ctx.budget.stepsUsed > ctx.sandbox.maxEvalSteps()) {
      throw new EvalException(
          "scorium::eval::step_budget_exceeded",
          "evaluation step budget exceeded ("
              + ctx.sandbox.maxEvalSteps()
              + " loop iterations and function calls)");
    }
  }

  /** Enforces the string size limit (UTF-8 bytes) on a string value about to be produced. */
  private static Value.StringValue checkedString(String s, EvalContext ctx) {
    int limit = ctx.sandbox.maxStringBytes();
    if ((long) s.length() * 3 > limit && utf8Length(s) > limit) {
      throw stringTooLarge(ctx);
    }
    return new Value.StringValue(s);
  }

  private static EvalException stringTooLarge(EvalContext ctx) {
    return new EvalException(
        "scorium::eval::string_size_exceeded",
        "a string is longer than the limit of " + ctx.sandbox.maxStringBytes() + " UTF-8 bytes");
  }

  private static long utf8Length(String s) {
    long bytes = 0;
    for (int k = 0; k < s.length(); k++) {
      char c = s.charAt(k);
      if (c < 0x80) {
        bytes += 1;
      } else if (c < 0x800) {
        bytes += 2;
      } else if (Character.isHighSurrogate(c)
          && k + 1 < s.length()
          && Character.isLowSurrogate(s.charAt(k + 1))) {
        bytes += 4;
        k++;
      } else {
        bytes += 3;
      }
    }
    return bytes;
  }

  private static Value.ListValue checkedList(List<Value> items, EvalContext ctx) {
    if (items.size() > ctx.sandbox.maxListItems()) {
      throw listTooLarge(ctx);
    }
    return new Value.ListValue(items);
  }

  private static EvalException listTooLarge(EvalContext ctx) {
    return new EvalException(
        "scorium::eval::list_size_exceeded",
        "a list has more than the limit of " + ctx.sandbox.maxListItems() + " items");
  }

  /** Applies the string and list size limits throughout a host-supplied value. */
  private static void checkHostValueSize(Value v, EvalContext ctx) {
    switch (v) {
      case Value.StringValue(String s) -> checkedString(s, ctx);
      case Value.ListValue(List<Value> items) -> {
        checkedList(items, ctx);
        for (Value item : items) {
          checkHostValueSize(item, ctx);
        }
      }
      default -> {}
    }
  }

  private static Value evalExpr(Expr expr, EvalContext ctx) {
    return switch (expr) {
      case Expr.IntLit(long v) -> new Value.IntValue(v);
      case Expr.FloatLit(double v) -> new Value.FloatValue(v);
      case Expr.BoolLit(boolean v) -> new Value.BoolValue(v);
      case Expr.NilLit ignored -> new Value.NilValue();
      case Expr.StrLitExpr(StrLit lit) ->
          switch (lit) {
            case StrLit.Quoted(String text) -> checkedString(text, ctx);
            case StrLit.Bare(List<BarePart> parts) -> checkedString(evalBareParts(parts, ctx), ctx);
          };
      case Expr.ColorLit(String hex) -> Values.parseColor(hex);
      case Expr.DurationLit(double amount, String unitText) -> {
        DurationUnit unit = DurationUnit.fromText(unitText);
        if (unit == null) {
          throw new EvalException("scorium::eval::type_error", "unknown duration unit " + unitText);
        }
        yield new Value.DurationValue(amount, unit);
      }
      case Expr.ListLit(List<Expr> items) -> {
        if (items.size() > ctx.sandbox.maxListItems()) {
          throw listTooLarge(ctx);
        }
        yield checkedList(evalExprs(items, ctx), ctx);
      }
      case Expr.Ident(String name) -> {
        // §1 resolution, all five steps: local/param/loop-var,
        // @-variable, sibling leaf, host value, fallback to a literal
        // string.
        Value v = resolveLocal(ctx, name);
        if (v != null) {
          yield v;
        }
        v = ctx.atVars.get(name);
        if (v != null) {
          yield v;
        }
        v = resolveSiblingLeaf(ctx, name);
        if (v != null) {
          yield v;
        }
        v = ctx.hostValues.get(name);
        yield v != null ? v : checkedString(name, ctx);
      }
      case Expr.Unary(UnOp op, Expr operand) -> evalUnary(op, evalExpr(operand, ctx));
      case Expr.Binary(BinOp op, Expr left, Expr right) -> evalBinary(op, left, right, ctx);
      case Expr.Member(Expr base, String field) -> evalMember(base, field, ctx);
      case Expr.Call(Expr callee, List<Expr> args) -> evalCall(callee, args, ctx);
    };
  }

  /**
   * Handles {@code base.field}, uncalled. §1: if {@code base} isn't a real binding, the whole
   * {@code base.field} was always just a literal string (this is how dotted bare strings like
   * {@code cert.pem} work). If {@code base} *is* a real binding, bare field access still isn't
   * supported -- only a call ({@code .field(...)}) is; see {@link #evalCall}'s member-callee
   * branch.
   */
  private static Value evalMember(Expr base, String field, EvalContext ctx) {
    if (base instanceof Expr.Ident(String name) && !isBound(ctx, name)) {
      return checkedString(name + "." + field, ctx);
    }
    Value baseVal = evalExpr(base, ctx);
    throw new EvalException(
        "scorium::eval::type_error",
        Values.typeName(baseVal)
            + " has no field `"
            + field
            + "` (only method calls like `."
            + field
            + "(...)` are supported)");
  }

  private static Value evalCall(Expr callee, List<Expr> argExprs, EvalContext ctx) {
    if (callee instanceof Expr.Member(Expr base, String field)) {
      Value baseVal = evalExpr(base, ctx);
      List<Value> argValues = evalExprs(argExprs, ctx);
      return callMethod(baseVal, field, argValues);
    }
    if (!(callee instanceof Expr.Ident(String name))) {
      throw new EvalException("scorium::eval::type_error", "this expression is not callable");
    }
    ItemKind.FnDef fn = ctx.functions.get(name);
    if (fn == null) {
      // A Scorium fn of the same name takes priority over a host
      // function -- matches every other port checking its own functions
      // map first, falling back to the host registry.
      HostFunction hostFn = ctx.hostFunctions.get(name);
      if (hostFn != null) {
        return callHost(name, hostFn, evalExprs(argExprs, ctx), ctx);
      }
      throw new EvalException("scorium::eval::unknown_function", "unknown function `" + name + "`");
    }
    List<Value> argValues = evalExprs(argExprs, ctx);
    countStep(ctx);
    Map<String, Binding> newFrame = new LinkedHashMap<>();
    List<String> params = fn.params();
    for (int i = 0; i < params.size(); i++) {
      Value v = i < argValues.size() ? argValues.get(i) : new Value.NilValue();
      newFrame.put(params.get(i), new Binding(v, false));
    }

    ctx.budget.callDepth++;
    if (ctx.budget.callDepth > ctx.maxFunctionCallDepth) {
      ctx.budget.callDepth--;
      throw new EvalException(
          "scorium::eval::call_depth_exceeded",
          "function call depth exceeded ("
              + ctx.maxFunctionCallDepth
              + "); this function may recurse forever");
    }
    ctx.locals.add(newFrame);
    Flow f;
    try {
      // entries the body produces land in the caller's current ctx.sink, same as a for/while body
      // would
      f = evalItems(fn.body(), ctx);
    } finally {
      ctx.locals.remove(ctx.locals.size() - 1);
      ctx.budget.callDepth--;
    }
    return f instanceof Flow.Return(Value value, SourceSpan ignored) ? value : new Value.NilValue();
  }

  /**
   * Calls a host function, turning both of its failure modes into {@code scorium::eval::type_error}
   * (scorium-spec §6): a thrown exception, and a {@code null} result (or one containing {@code
   * null}), which would otherwise leak into the entry tree and crash a later consumer.
   */
  private static Value callHost(String name, HostFunction fn, List<Value> args, EvalContext ctx) {
    countStep(ctx);
    Value result;
    try {
      result = fn.call(args);
    } catch (RuntimeException e) {
      String detail = e.getMessage();
      if (detail == null || detail.isBlank()) {
        detail = e.getClass().getSimpleName();
      }
      throw new EvalException(
          "scorium::eval::type_error", "host function `" + name + "` failed: " + detail);
    }
    String problem = Values.findNull(result);
    if (problem != null) {
      throw new EvalException(
          "scorium::eval::type_error",
          "host function `" + name + "` returned " + problem + "; return Value.NilValue for nil");
    }
    checkHostValueSize(result, ctx);
    return result;
  }

  private static List<Value> evalExprs(List<Expr> exprs, EvalContext ctx) {
    List<Value> values = new ArrayList<>(exprs.size());
    for (Expr e : exprs) {
      values.add(evalExpr(e, ctx));
    }
    return values;
  }

  /** Implements color's three methods (scorium-spec §2) -- the only value type with methods. */
  private static Value callMethod(Value base, String field, List<Value> args) {
    if (!(base instanceof Value.ColorValue(int r, int g, int b, int a))) {
      throw new EvalException(
          "scorium::eval::type_error", Values.typeName(base) + " has no method `" + field + "`");
    }
    if (!(field.equals("darken") || field.equals("lighten") || field.equals("alpha"))) {
      throw new EvalException("scorium::eval::type_error", "color has no method `" + field + "`");
    }
    if (args.size() != 1) {
      throw new EvalException(
          "scorium::eval::type_error",
          "color." + field + "() expects exactly one numeric argument");
    }
    Double amount = Values.numberOf(args.get(0));
    if (amount == null) {
      throw new EvalException(
          "scorium::eval::type_error",
          "color." + field + "() expects a number, found " + Values.typeName(args.get(0)));
    }
    double clamped = Math.min(1, Math.max(0, amount));
    return switch (field) {
      case "darken" -> {
        double scale = 1 - clamped;
        yield new Value.ColorValue(round(r * scale), round(g * scale), round(b * scale), a);
      }
      case "lighten" -> new Value.ColorValue(mix(r, clamped), mix(g, clamped), mix(b, clamped), a);
      default -> new Value.ColorValue(r, g, b, round(clamped * 255)); // alpha
    };
  }

  private static int round(double n) {
    return (int) Math.round(n);
  }

  private static int mix(int channel, double clamped) {
    return round(channel + (255 - (double) channel) * clamped);
  }

  private static String evalBareParts(List<BarePart> parts, EvalContext ctx) {
    StringBuilder out = new StringBuilder();
    for (BarePart part : parts) {
      if (part instanceof BarePart.Literal(String text)) {
        out.append(text);
        continue;
      }
      String name = ((BarePart.Interp) part).name();
      Value bound = resolveLocal(ctx, name);
      if (bound == null) {
        bound = ctx.atVars.get(name);
      }
      if (bound == null) {
        throw new EvalException(
            "scorium::eval::undefined_interpolation",
            "`$" + name + "` is not defined; define it first with `@" + name + " = value`");
      }
      out.append(Values.displayValue(bound));
      if (out.length() > ctx.sandbox.maxStringBytes()) {
        // Every char is at least one UTF-8 byte: fail before a doubling loop exhausts memory.
        throw stringTooLarge(ctx);
      }
    }
    return out.toString();
  }

  private static Value evalUnary(UnOp op, Value v) {
    if (op == UnOp.NOT) {
      return new Value.BoolValue(!Values.isTruthy(v));
    }
    if (v instanceof Value.IntValue(long n)) {
      try {
        return new Value.IntValue(Math.negateExact(n));
      } catch (ArithmeticException e) {
        throw new EvalException(
            "scorium::eval::arithmetic_overflow",
            "integer arithmetic overflowed the 64-bit signed range");
      }
    }
    if (v instanceof Value.FloatValue(double f)) {
      return new Value.FloatValue(-f);
    }
    throw new EvalException("scorium::eval::type_error", "cannot negate a " + Values.typeName(v));
  }

  private static Value evalBinary(BinOp op, Expr leftExpr, Expr rightExpr, EvalContext ctx) {
    if (op == BinOp.AND) {
      Value l = evalExpr(leftExpr, ctx);
      return Values.isTruthy(l) ? evalExpr(rightExpr, ctx) : l;
    }
    if (op == BinOp.OR) {
      Value l = evalExpr(leftExpr, ctx);
      return Values.isTruthy(l) ? l : evalExpr(rightExpr, ctx);
    }
    Value l = evalExpr(leftExpr, ctx);
    Value r = evalExpr(rightExpr, ctx);
    if (op == BinOp.EQ || op == BinOp.NOT_EQ) {
      boolean eq = Values.runtimeEquals(l, r);
      return new Value.BoolValue(op == BinOp.NOT_EQ ? !eq : eq);
    }
    if (op == BinOp.LT || op == BinOp.GT || op == BinOp.LTE || op == BinOp.GTE) {
      return new Value.BoolValue(Values.compare(op, l, r));
    }
    return Values.arith(op, l, r);
  }
}
