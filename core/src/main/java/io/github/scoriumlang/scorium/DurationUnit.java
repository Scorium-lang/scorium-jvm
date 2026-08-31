package io.github.scoriumlang.scorium;

/**
 * A validated duration unit (scorium-spec §2) -- unlike {@link Expr.DurationLit}'s raw source text,
 * this is checked.
 */
public enum DurationUnit {
  MS("ms"),
  S("s"),
  M("m");

  private final String text;

  DurationUnit(String text) {
    this.text = text;
  }

  public String text() {
    return text;
  }

  /**
   * Returns the matching unit for {@code text}, or {@code null} if it isn't one of {@code
   * ms}/{@code s}/{@code m}.
   */
  public static DurationUnit fromText(String text) {
    return switch (text) {
      case "ms" -> MS;
      case "s" -> S;
      case "m" -> M;
      default -> null;
    };
  }
}
