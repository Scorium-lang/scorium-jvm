package io.github.scoriumlang.scorium;

/**
 * One named, in-memory Scorium source: a name (a file path, or a synthetic name like {@code
 * <input>}) and its text.
 */
public record SourceFile(String name, String text) {}
