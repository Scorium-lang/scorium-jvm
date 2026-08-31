package io.github.scoriumlang.scorium.schema;

/** Validates a node's header ({@code null} when the node has none). */
@FunctionalInterface
public interface HeaderValidator {

  Result validate(String header);

  /**
   * A failing result's {@code message}, if non-null, replaces the default "header was rejected"
   * text.
   */
  record Result(boolean ok, String message) {
    public static final Result OK = new Result(true, null);

    public static Result reject(String message) {
      return new Result(false, message);
    }

    public static Result reject() {
      return new Result(false, null);
    }
  }
}
