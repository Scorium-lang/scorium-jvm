package io.github.scoriumlang.scorium;

/**
 * Mutable sandbox counters, shared by identity across every {@link EvalContext} copy -- the loop
 * budget is one counter across the <em>whole</em> evaluation (scorium-spec §3), not per-scope.
 */
final class EvalBudget {
  int loopIterationsUsed;
  long stepsUsed;
  int callDepth;
}
