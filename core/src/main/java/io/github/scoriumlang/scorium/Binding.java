package io.github.scoriumlang.scorium;

/**
 * A lexical binding. {@code reassignable} distinguishes a genuine {@code local} declaration
 * (updatable via a later {@code name = expr} leaf, scorium-spec §1 "Reassignment") from a function
 * parameter or {@code for}-loop variable, which is <strong>not</strong> reassignable this way --
 * confirmed by a real test: a leaf named the same as a {@code fn} parameter still emits a leaf, it
 * doesn't silently vanish into a no-op self-reassignment.
 */
final class Binding {
  Value value;
  final boolean reassignable;

  Binding(Value value, boolean reassignable) {
    this.value = value;
    this.reassignable = reassignable;
  }
}
