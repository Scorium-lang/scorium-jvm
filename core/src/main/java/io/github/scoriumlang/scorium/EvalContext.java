package io.github.scoriumlang.scorium;

import java.util.List;
import java.util.Map;

/**
 * Mutable evaluation state, threaded through the whole evaluator. Most fields are shared by
 * identity across every copy ({@link #atVars}, {@link #locals}, {@link #functions}, {@link
 * #hostFunctions}, {@link #hostValues}, {@link #budget} -- global mutable state, mutated in place
 * from any copy) -- only {@link #sink} (swapped entering a node body) and {@link #source}/{@link
 * #baseDir}/{@link #includeStack} (swapped entering an include) are ever actually replaced, via the
 * copy constructor followed by a targeted field overwrite. Getting this identity-vs-copy split
 * wrong is the single easiest way to silently break evaluation semantics during a change here.
 */
final class EvalContext {

  SourceFile source;

  /** {@code @}-variables: one flat scope, global to the whole evaluation, never reassignable. */
  final Map<String, Value> atVars;

  /**
   * Locals/params/loop-vars: a stack of block scopes, innermost last. One shared instance for the
   * whole evaluation.
   */
  final List<Map<String, Binding>> locals;

  /**
   * {@code fn} definitions: one flat scope (matches every other port -- functions see the caller's
   * locals too, not lexically scoped).
   */
  final Map<String, ItemKind.FnDef> functions;

  final Map<String, HostFunction> hostFunctions;
  final Map<String, Value> hostValues;

  /**
   * Where node/leaf/include/hostCall entries produced right now are appended. Swapped on entering a
   * node body.
   */
  List<Entry> sink;

  /** Where relative {@code include} paths resolve from. Swapped on entering an include. */
  String baseDir;

  /**
   * Canonical paths of includes currently in progress, for cycle detection (scorium-spec §3).
   * Swapped on entering an include.
   */
  List<String> includeStack;

  final IncludePolicy includePolicy;

  /**
   * Overrides filesystem-backed include resolution when set. Never swapped by the copy constructor
   * -- shared like the other final fields.
   */
  final IncludeResolver includeResolver;

  /**
   * Index into {@link #locals} of the innermost open node body's own frame (0 outside any node).
   * {@code key = value} only reassigns a {@code local} found at or above it (scorium-spec §1
   * "Reassignment"). Set on the copy made for a node body; inherited by include copies.
   */
  int nodeBoundary;

  /**
   * The include containment root (scorium-spec §6): the base directory the evaluation started from.
   * Unlike {@link #baseDir}, never swapped entering an include.
   */
  String includeRoot;

  /** Every sandbox limit (step, string and list sizes included). Shared, never swapped. */
  SandboxOptions sandbox;

  final int maxLoopIterations;
  final int maxFunctionCallDepth;
  final EvalBudget budget;

  EvalContext(
      SourceFile source,
      Map<String, Value> atVars,
      List<Map<String, Binding>> locals,
      Map<String, ItemKind.FnDef> functions,
      Map<String, HostFunction> hostFunctions,
      Map<String, Value> hostValues,
      List<Entry> sink,
      String baseDir,
      List<String> includeStack,
      IncludePolicy includePolicy,
      IncludeResolver includeResolver,
      int maxLoopIterations,
      int maxFunctionCallDepth,
      EvalBudget budget) {
    this.source = source;
    this.atVars = atVars;
    this.locals = locals;
    this.functions = functions;
    this.hostFunctions = hostFunctions;
    this.hostValues = hostValues;
    this.sink = sink;
    this.baseDir = baseDir;
    this.includeStack = includeStack;
    this.includePolicy = includePolicy;
    this.includeResolver = includeResolver;
    this.maxLoopIterations = maxLoopIterations;
    this.maxFunctionCallDepth = maxFunctionCallDepth;
    this.budget = budget;
  }

  /**
   * A shallow field copy -- see the class doc for which fields end up shared vs. later overwritten
   * by the caller.
   */
  EvalContext(EvalContext other) {
    this(
        other.source,
        other.atVars,
        other.locals,
        other.functions,
        other.hostFunctions,
        other.hostValues,
        other.sink,
        other.baseDir,
        other.includeStack,
        other.includePolicy,
        other.includeResolver,
        other.maxLoopIterations,
        other.maxFunctionCallDepth,
        other.budget);
    this.nodeBoundary = other.nodeBoundary;
    this.includeRoot = other.includeRoot;
    this.sandbox = other.sandbox;
  }

  Map<String, Binding> currentFrame() {
    return locals.get(locals.size() - 1);
  }
}
