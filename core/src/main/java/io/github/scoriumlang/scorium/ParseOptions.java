package io.github.scoriumlang.scorium;

/**
 * Configures {@link Parser#parse}. {@code sourceName} defaults to {@code <input>} when null/blank.
 *
 * @param maxNestingDepth how deeply parentheses, lists, call arguments, node/function/control-flow
 *     bodies, and unary operator chains may nest, combined, before parsing fails with {@code
 *     scorium::parse::nesting_too_deep} instead of exhausting the host stack (scorium-spec §6).
 *     Must be positive.
 */
public record ParseOptions(String sourceName, int maxNestingDepth) {

  /** The default {@link #maxNestingDepth}. */
  public static final int DEFAULT_MAX_NESTING_DEPTH = 256;

  public static final ParseOptions DEFAULT = new ParseOptions(null);

  public ParseOptions {
    if (maxNestingDepth <= 0) {
      throw new IllegalArgumentException(
          "maxNestingDepth must be positive, got " + maxNestingDepth);
    }
  }

  /** Options with the given source name and the default nesting limit. */
  public ParseOptions(String sourceName) {
    this(sourceName, DEFAULT_MAX_NESTING_DEPTH);
  }
}
