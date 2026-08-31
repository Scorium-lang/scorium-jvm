package io.github.scoriumlang.scorium;

/** A {@code scorium::eval::*} diagnostic. */
public class EvalException extends ScoriumException {

  public EvalException(String code, String message) {
    super(code, message);
  }

  public EvalException(String code, String message, SourceFile source, SourceSpan span) {
    super(code, message, source, span);
  }
}
