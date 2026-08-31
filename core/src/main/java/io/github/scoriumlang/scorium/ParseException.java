package io.github.scoriumlang.scorium;

/** A {@code scorium::parse::*} diagnostic. */
public class ParseException extends ScoriumException {

  public ParseException(String code, String message) {
    super(code, message);
  }

  public ParseException(String code, String message, SourceFile source, SourceSpan span) {
    super(code, message, source, span);
  }
}
