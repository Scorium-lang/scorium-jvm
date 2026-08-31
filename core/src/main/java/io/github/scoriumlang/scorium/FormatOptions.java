package io.github.scoriumlang.scorium;

/** Configures {@link Format#format}. */
public record FormatOptions(int indentWidth) {

  public static final FormatOptions DEFAULT = new FormatOptions(4);
}
