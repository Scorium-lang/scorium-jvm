package io.github.scoriumlang.scorium;

import java.util.List;

/** A quoted string (never interpolated) or a bare string (interpolated via {@code $name} parts). */
public sealed interface StrLit {
  record Quoted(String text) implements StrLit {}

  record Bare(List<BarePart> parts) implements StrLit {}
}
