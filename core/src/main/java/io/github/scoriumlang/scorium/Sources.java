package io.github.scoriumlang.scorium;

/** Helpers over {@link SourceFile} text, indexed by {@code char} (UTF-16 code unit) offset. */
public final class Sources {

  private Sources() {}

  /**
   * Computes the 1-based line/column at a 0-based char offset into {@code source}, clamped into
   * range. Ported from scorium-js's {@code locationAt} (not scorium-go's byte-walking version):
   * Java {@code String} is UTF-16 like JavaScript, so no UTF-16 conversion is needed anywhere
   * downstream of this.
   */
  public static SourceLocation locationAt(String source, int offset) {
    int bounded = Math.max(0, Math.min(offset, source.length()));
    int line = 1;
    int lineStart = 0;
    for (int index = 0; index < bounded; index++) {
      if (source.charAt(index) == '\n') {
        line++;
        lineStart = index + 1;
      }
    }
    return new SourceLocation(bounded, line, bounded - lineStart + 1);
  }
}
