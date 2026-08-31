package io.github.scoriumlang.scorium;

/**
 * One piece of a bare string: literal text interleaved with {@code $name} interpolation
 * (scorium-spec §1).
 */
public sealed interface BarePart {
  record Literal(String text) implements BarePart {}

  record Interp(String name) implements BarePart {}
}
