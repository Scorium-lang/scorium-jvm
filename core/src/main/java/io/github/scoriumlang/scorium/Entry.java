package io.github.scoriumlang.scorium;

import java.util.List;

/**
 * The evaluated configuration tree: what a host application receives after {@link Eval#evaluate}
 * runs. Distinct from {@link Item} (syntax) the way {@link Value} is distinct from {@link Expr} --
 * entries hold resolved values, not expressions still waiting to be evaluated. Deliberately an
 * ordered list, never a map -- the same node name can repeat, and a node carries an optional
 * header, neither of which a plain map could represent.
 *
 * <p>Unlike {@link Item}, each variant carries its own span directly: an entry's extent is fully
 * known the instant it's emitted, so there's no two-phase-construction problem to work around here.
 */
public sealed interface Entry {

  record LeafEntry(String key, Value value, SourceSpan span) implements Entry {}

  /** {@code header} is {@code null} when the node has no header. */
  record NodeEntry(String name, String header, List<Entry> children, SourceSpan span)
      implements Entry {}

  record IncludeEntry(String path, SourceSpan span) implements Entry {}

  /**
   * A standalone call to a <em>host</em>-registered function used as a full statement (not part of
   * an assignment) -- matches scorium-rust's {@code Entry::HostCall}. A call to a Scorium {@code
   * fn} this way produces no such entry, only what the {@code fn} body itself emits.
   */
  record HostCallEntry(String name, List<Value> args, Value result, SourceSpan span)
      implements Entry {}
}
