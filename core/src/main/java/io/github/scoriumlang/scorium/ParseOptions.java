package io.github.scoriumlang.scorium;

/**
 * Configures {@link Parser#parse}. {@code sourceName} defaults to {@code <input>} when null/blank.
 */
public record ParseOptions(String sourceName) {

  public static final ParseOptions DEFAULT = new ParseOptions(null);
}
