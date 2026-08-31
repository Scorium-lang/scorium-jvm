package io.github.scoriumlang.scorium;

/** A 1-based line/column position at a 0-based char offset into some source text. */
public record SourceLocation(int offset, int line, int column) {}
