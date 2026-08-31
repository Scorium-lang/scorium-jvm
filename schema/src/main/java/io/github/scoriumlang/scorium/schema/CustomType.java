package io.github.scoriumlang.scorium.schema;

import io.github.scoriumlang.scorium.Value;

/**
 * Runs host-defined logic on an already-parsed {@link Value}. A failing {@link Result} fails
 * validation; its message, if non-null, replaces the default "expected {@code name}, found {@code
 * kind}" failure text.
 *
 * <p>Scope note: a {@code CustomType} validates a value that already parsed as one of Scorium's
 * core literals -- it does not add new lexer syntax. Bespoke literal <em>syntax</em> (a token shape
 * the lexer parses directly for a host) is deferred; see {@code docs/ROADMAP.md}.
 */
public record CustomType(String name, Validator validate) implements ValueType {

  public static CustomType of(String name, Validator validate) {
    return new CustomType(name, validate);
  }

  @FunctionalInterface
  public interface Validator {
    Result check(Value value);
  }

  public record Result(boolean ok, String message) {
    public static final Result OK = new Result(true, null);

    public static Result reject(String message) {
      return new Result(false, message);
    }

    public static Result reject() {
      return new Result(false, null);
    }
  }
}
