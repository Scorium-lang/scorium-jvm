package io.github.scoriumlang.scorium;

import java.util.List;

/**
 * One lexed token. Payload fields are only meaningful for the {@link #kind} they belong to -- Java
 * has no per-variant optional fields the way a sealed-record-per-kind design would give, but
 * modeling every token kind as a separate type would make the lexer/parser far more verbose for no
 * real benefit here (matches scorium-go's and scorium-js's own choice to use one flat token shape).
 *
 * @param pos the char (UTF-16 code unit) offset this token starts at
 * @param squeezed true if this operator token had no whitespace on either side -- a lex error for
 *     everything except +/-
 */
public record Token(
    TokenKind kind,
    String text,
    long intValue,
    double floatValue,
    boolean boolValue,
    String colorHex,
    double durationAmount,
    String durationUnit,
    String stringValue,
    List<BarePart> bareParts,
    String commentText,
    boolean commentBlock,
    String scriptRaw,
    int pos,
    boolean squeezed) {

  public static Token simple(TokenKind kind, String text, int pos) {
    return new Token(
        kind, text, 0, 0, false, null, 0, null, null, null, null, false, null, pos, false);
  }

  public static Token operator(TokenKind kind, String text, int pos, boolean squeezed) {
    return new Token(
        kind, text, 0, 0, false, null, 0, null, null, null, null, false, null, pos, squeezed);
  }

  public static Token intLit(String text, int pos, long value) {
    return new Token(
        TokenKind.INT,
        text,
        value,
        0,
        false,
        null,
        0,
        null,
        null,
        null,
        null,
        false,
        null,
        pos,
        false);
  }

  public static Token floatLit(String text, int pos, double value) {
    return new Token(
        TokenKind.FLOAT,
        text,
        0,
        value,
        false,
        null,
        0,
        null,
        null,
        null,
        null,
        false,
        null,
        pos,
        false);
  }

  public static Token boolLit(String text, int pos, boolean value) {
    return new Token(
        TokenKind.BOOL,
        text,
        0,
        0,
        value,
        null,
        0,
        null,
        null,
        null,
        null,
        false,
        null,
        pos,
        false);
  }

  public static Token color(String text, int pos, String hex) {
    return new Token(
        TokenKind.COLOR,
        text,
        0,
        0,
        false,
        hex,
        0,
        null,
        null,
        null,
        null,
        false,
        null,
        pos,
        false);
  }

  public static Token duration(String text, int pos, double amount, String unit) {
    return new Token(
        TokenKind.DURATION,
        text,
        0,
        0,
        false,
        null,
        amount,
        unit,
        null,
        null,
        null,
        false,
        null,
        pos,
        false);
  }

  public static Token string(String text, int pos, String value) {
    return new Token(
        TokenKind.STRING,
        text,
        0,
        0,
        false,
        null,
        0,
        null,
        value,
        null,
        null,
        false,
        null,
        pos,
        false);
  }

  public static Token bareStr(String text, int pos, List<BarePart> parts) {
    return new Token(
        TokenKind.BARESTR,
        text,
        0,
        0,
        false,
        null,
        0,
        null,
        null,
        parts,
        null,
        false,
        null,
        pos,
        false);
  }

  public static Token comment(String text, int pos, String commentText, boolean block) {
    return new Token(
        TokenKind.COMMENT,
        text,
        0,
        0,
        false,
        null,
        0,
        null,
        null,
        null,
        commentText,
        block,
        null,
        pos,
        false);
  }

  public static Token rawScript(String text, int pos, String raw) {
    return new Token(
        TokenKind.RAWSCRIPT,
        text,
        0,
        0,
        false,
        null,
        0,
        null,
        null,
        null,
        null,
        false,
        raw,
        pos,
        false);
  }
}
