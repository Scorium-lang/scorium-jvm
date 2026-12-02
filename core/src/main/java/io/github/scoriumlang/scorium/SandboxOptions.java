package io.github.scoriumlang.scorium;

/**
 * Required-but-defaults-open resource limits (scorium-spec §3/§6): existence, configurability, and
 * the error path are normative; the default values are the spec's recommended ones. Script
 * instruction/memory limits aren't included -- no Lua VM is embedded, so they don't apply yet.
 *
 * @param maxLoopIterations total {@code for}/{@code while} iterations per evaluation ({@code
 *     scorium::eval::loop_budget_exceeded})
 * @param maxFunctionCallDepth deepest {@code fn} call nesting ({@code
 *     scorium::eval::call_depth_exceeded})
 * @param maxEvalSteps loop iterations plus function calls (Scorium and host) per evaluation,
 *     includes counted ({@code scorium::eval::step_budget_exceeded})
 * @param maxStringBytes largest string value, in UTF-8 bytes ({@code
 *     scorium::eval::string_size_exceeded})
 * @param maxListItems most items in one list value; nested lists count separately ({@code
 *     scorium::eval::list_size_exceeded})
 */
public record SandboxOptions(
    int maxLoopIterations,
    int maxFunctionCallDepth,
    int maxEvalSteps,
    int maxStringBytes,
    int maxListItems) {

  public static final int DEFAULT_MAX_EVAL_STEPS = 10_000_000;
  public static final int DEFAULT_MAX_STRING_BYTES = 16 * 1024 * 1024;
  public static final int DEFAULT_MAX_LIST_ITEMS = 1_000_000;

  public static final SandboxOptions DEFAULT = new SandboxOptions(1_000_000, 256);

  /** Loop and call-depth limits as given; the step, string and list limits at their defaults. */
  public SandboxOptions(int maxLoopIterations, int maxFunctionCallDepth) {
    this(
        maxLoopIterations,
        maxFunctionCallDepth,
        DEFAULT_MAX_EVAL_STEPS,
        DEFAULT_MAX_STRING_BYTES,
        DEFAULT_MAX_LIST_ITEMS);
  }
}
