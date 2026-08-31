package io.github.scoriumlang.scorium;

/**
 * Required-but-defaults-open resource limits (scorium-spec §3/§6): existence, configurability, and
 * the error path are normative; these default values are scorium-rust's own, not independently
 * justified. Script instruction/memory limits aren't included -- no Lua VM is embedded, so they
 * don't apply yet.
 */
public record SandboxOptions(int maxLoopIterations, int maxFunctionCallDepth) {

  public static final SandboxOptions DEFAULT = new SandboxOptions(1_000_000, 256);
}
