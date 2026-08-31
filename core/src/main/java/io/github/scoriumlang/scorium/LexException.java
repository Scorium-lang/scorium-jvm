package io.github.scoriumlang.scorium;

/** A {@code scorium::lex::*} diagnostic. */
public class LexException extends ScoriumException {

  public LexException(String code, String message) {
    super(code, message);
  }

  public LexException(String code, String message, SourceFile source, SourceSpan span) {
    super(code, message, source, span);
  }
}
