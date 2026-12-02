package io.github.scoriumlang.scorium;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Lexer for scorium-spec §1. Two context-sensitive rules, both tracked as internal state derived
 * from the previously emitted token (no external parser feedback needed for this grammar):
 *
 * <ul>
 *   <li>{@code #} is a color-literal prefix only where a value is expected (right after {@code =},
 *       {@code [}, or {@code ,}); everywhere else it starts a line comment.
 *   <li>{@code +}/{@code -} are embeddable unspaced inside a bare word ({@code SUPER+Return},
 *       {@code node-1}) and never trigger a lex error; every other binary operator ({@code * / % ==
 *       ~= < > <= >=}) is a squeezed-operator lex error when it has no whitespace on either side
 *       ({@code base*2}).
 * </ul>
 *
 * <p>Indexed by Java {@code char} (UTF-16 code unit), unlike scorium-go's byte indexing -- {@link
 * String} is natively UTF-16, so substring/charAt already handle non-ASCII text correctly with no
 * special-casing needed anywhere below.
 */
public final class Lexer {

  private static final List<String> DURATION_UNITS = List.of("ms", "s", "m");

  private static final Set<TokenKind> VALUE_FOLLOWS =
      EnumSet.of(
          TokenKind.EQ,
          TokenKind.LBRACKET,
          TokenKind.COMMA,
          TokenKind.LPAREN,
          TokenKind.PLUS,
          TokenKind.MINUS,
          TokenKind.STAR,
          TokenKind.SLASH,
          TokenKind.PERCENT,
          TokenKind.EQEQ,
          TokenKind.NOTEQ,
          TokenKind.LT,
          TokenKind.GT,
          TokenKind.LTE,
          TokenKind.GTE,
          TokenKind.AND,
          TokenKind.OR,
          TokenKind.NOT,
          TokenKind.IF,
          TokenKind.ELSEIF,
          TokenKind.WHILE,
          TokenKind.RETURN,
          TokenKind.INCLUDE);

  private static final Set<TokenKind> VALUE_ENDS =
      EnumSet.of(
          TokenKind.IDENT,
          TokenKind.BARESTR,
          TokenKind.INT,
          TokenKind.FLOAT,
          TokenKind.BOOL,
          TokenKind.NIL,
          TokenKind.COLOR,
          TokenKind.DURATION,
          TokenKind.STRING,
          TokenKind.RBRACKET,
          TokenKind.RPAREN,
          TokenKind.NEWLINE,
          TokenKind.THEN,
          TokenKind.DO,
          TokenKind.END,
          TokenKind.ELSE,
          TokenKind.FOR,
          TokenKind.LOCAL,
          TokenKind.FN,
          TokenKind.DOT,
          TokenKind.RAWSCRIPT);

  private final String src;
  private final String sourceName;
  private int pos;
  private boolean expectValue;
  private int bracketDepth;
  // Set right after emitting a `script` token; the next next() call
  // raw-captures the `{ ... }` body instead of tokenizing normally.
  private boolean pendingScriptBody;

  public Lexer(String src, String sourceName) {
    this.src = src;
    this.sourceName = (sourceName == null || sourceName.isEmpty()) ? "<input>" : sourceName;
  }

  /** Runs the lexer to completion, returning every token including a final EOF token. */
  public List<Token> tokenize() {
    List<Token> tokens = new ArrayList<>(src.length() / 4 + 1);
    while (true) {
      Token tok = next();
      tokens.add(tok);
      if (tok.kind() == TokenKind.EOF) {
        break;
      }
    }
    return tokens;
  }

  private char at(int i) {
    return (i < 0 || i >= src.length()) ? '\0' : src.charAt(i);
  }

  /**
   * Builds a diagnostic for {@code code}, at the exception type its {@code scorium::<stage>::*}
   * prefix implies. Needed because {@link #lexScriptBody()} raises {@code scorium::parse::*} codes
   * (script brace matching is conceptually parsing, just detected opportunistically during this
   * class's raw-body capture) alongside this class's own {@code scorium::lex::*} codes -- unlike
   * scorium-go, which has one error type for every stage and no such mismatch to resolve.
   */
  private ScoriumException fail(String code, String message, int start, int end) {
    int clampedEnd = Math.max(end, start + 1);
    SourceFile source = new SourceFile(sourceName, src);
    SourceSpan span = new SourceSpan(start, clampedEnd);
    return code.startsWith("scorium::parse::")
        ? new ParseException(code, message, source, span)
        : new LexException(code, message, source, span);
  }

  /**
   * Applies the value-position/bracket-depth state effects a token kind has, then returns it
   * unchanged.
   */
  private Token emit(Token token) {
    TokenKind kind = token.kind();
    if (VALUE_FOLLOWS.contains(kind)) {
      expectValue = true;
    } else if (VALUE_ENDS.contains(kind)) {
      expectValue = false;
    }
    if (kind == TokenKind.LBRACKET) {
      bracketDepth++;
    } else if (kind == TokenKind.RBRACKET && bracketDepth > 0) {
      bracketDepth--;
    }
    return token;
  }

  /**
   * Emits a possibly-squeeze-checked operator token. {@code +}/{@code -} never pass {@code
   * checkSqueeze: true}.
   */
  private Token pushOperator(TokenKind kind, int length, int start, boolean checkSqueeze) {
    pos = start + length;
    if (checkSqueeze) {
      char before = at(start - 1);
      boolean beforeOk = start - 1 >= 0;
      char after = at(pos);
      boolean afterOk = pos < src.length();
      if (isSqueezeBoundary(before, beforeOk) && isSqueezeBoundary(after, afterOk)) {
        String suggestion = before + " " + src.substring(start, pos) + " " + after;
        throw fail(
            "scorium::lex::squeezed_operator",
            "operators in expressions require spaces around them; write \"" + suggestion + "\"",
            start,
            pos);
      }
    }
    return emit(Token.operator(kind, src.substring(start, pos), start, checkSqueeze));
  }

  private Token next() {
    if (pendingScriptBody) {
      pendingScriptBody = false;
      return lexScriptBody();
    }
    skipTrivia();
    // Newlines inside `[...]` are insignificant. Skipped in a loop, not by recursing into next(),
    // so a long run of them can't exhaust the stack.
    while (bracketDepth > 0 && pos < src.length() && src.charAt(pos) == '\n') {
      pos++;
      skipTrivia();
    }
    int start = pos;
    if (pos >= src.length()) {
      return emit(Token.simple(TokenKind.EOF, "", start));
    }

    char ch = src.charAt(start);

    if (ch == '\n') {
      pos++;
      return emit(Token.simple(TokenKind.NEWLINE, "\n", start));
    }
    // Comments must be checked before `#` (color) and `-` (minus) so a
    // real `--comment` or a `#`-as-comment isn't split into
    // operator/color tokens. Emitted as real tokens (not skipped) so the
    // parser can attach them as formatter trivia.
    if (ch == '#' && !expectValue) {
      return lexLineComment(start, 1);
    }
    if (ch == '-' && at(start + 1) == '-') {
      if (at(start + 2) == '[' && at(start + 3) == '[') {
        return lexBlockComment(start);
      }
      return lexLineComment(start, 2);
    }
    if (ch == '=' && at(start + 1) == '=') {
      return pushOperator(TokenKind.EQEQ, 2, start, true);
    }
    if (ch == '=') {
      pos++;
      return emit(Token.simple(TokenKind.EQ, "=", start));
    }
    if (ch == '~' && at(start + 1) == '=') {
      return pushOperator(TokenKind.NOTEQ, 2, start, true);
    }
    if (ch == '<' && at(start + 1) == '=') {
      return pushOperator(TokenKind.LTE, 2, start, true);
    }
    if (ch == '<') {
      return pushOperator(TokenKind.LT, 1, start, true);
    }
    if (ch == '>' && at(start + 1) == '=') {
      return pushOperator(TokenKind.GTE, 2, start, true);
    }
    if (ch == '>') {
      return pushOperator(TokenKind.GT, 1, start, true);
    }
    if (ch == '*') {
      return pushOperator(TokenKind.STAR, 1, start, true);
    }
    if (ch == '/') {
      return pushOperator(TokenKind.SLASH, 1, start, true);
    }
    if (ch == '%') {
      return pushOperator(TokenKind.PERCENT, 1, start, true);
    }
    if (ch == '+') {
      return pushOperator(TokenKind.PLUS, 1, start, false);
    }
    if (ch == '-') {
      return pushOperator(TokenKind.MINUS, 1, start, false);
    }
    if (ch == '{') {
      pos++;
      return emit(Token.simple(TokenKind.LBRACE, "{", start));
    }
    if (ch == '}') {
      pos++;
      return emit(Token.simple(TokenKind.RBRACE, "}", start));
    }
    if (ch == '[') {
      pos++;
      return emit(Token.simple(TokenKind.LBRACKET, "[", start));
    }
    if (ch == ']') {
      pos++;
      return emit(Token.simple(TokenKind.RBRACKET, "]", start));
    }
    if (ch == '(') {
      pos++;
      return emit(Token.simple(TokenKind.LPAREN, "(", start));
    }
    if (ch == ')') {
      pos++;
      return emit(Token.simple(TokenKind.RPAREN, ")", start));
    }
    if (ch == ',') {
      pos++;
      return emit(Token.simple(TokenKind.COMMA, ",", start));
    }
    if (ch == '.' && expectValue && isDigit(at(start + 1))) {
      return lexDigitWord(start); // `.5`, `.5s` (scorium-spec §1, Words)
    }
    if (ch == '.') {
      pos++;
      return emit(Token.simple(TokenKind.DOT, ".", start));
    }
    if (ch == '@') {
      pos++;
      return emit(Token.simple(TokenKind.AT, "@", start));
    }
    if (ch == '"') {
      return lexQuotedString(start);
    }
    if (ch == '#' && expectValue) {
      return lexColor(start);
    }
    if (isDigit(ch)) {
      return lexDigitWord(start);
    }
    if (expectValue && (isIdentStart(ch) || (ch == '$' && isIdentStart(at(start + 1))))) {
      return lexValueBareRun(start);
    }
    if (isIdentStart(ch)) {
      return lexPlainIdent(start);
    }

    throw fail(
        "scorium::lex::unexpected_char",
        "unexpected character " + quoteChar(src.codePointAt(start)) + " at offset " + start,
        start,
        start + Character.charCount(src.codePointAt(start)));
  }

  /**
   * Skips whitespace only (not newlines, not comments -- comments are real tokens, see {@link
   * #next()}).
   */
  private void skipTrivia() {
    while (pos < src.length()) {
      char b = src.charAt(pos);
      if (b != ' ' && b != '\t' && b != '\r') {
        break;
      }
      pos++;
    }
  }

  /**
   * Handles {@code #...} or {@code --...} to end of line. {@code prefixLen} is 1 for {@code #}, 2
   * for {@code --}. Canonical rendering always normalizes to {@code #} (scorium-spec §4) -- that's
   * the formatter's job, not the lexer's; this token just carries the raw text after the prefix.
   */
  private Token lexLineComment(int start, int prefixLen) {
    pos = start + prefixLen;
    while (pos < src.length() && src.charAt(pos) != '\n') {
      pos++;
    }
    String commentText = src.substring(start + prefixLen, pos);
    return emit(Token.comment(src.substring(start, pos), start, commentText, false));
  }

  /**
   * Captures {@code script { raw_lua_text }} verbatim from raw source (never tokenized as Scorium,
   * never reformatted; scorium-spec §1) up to its matching {@code }}. Ported from scorium-rs's
   * {@code scan_script_body}: Lua short strings ({@code "..."}, {@code '...'}), line comments and
   * long brackets ({@code [[...]]}, {@code [==[...]==]}, {@code --[[...]]}) are skipped while
   * balancing braces, so a brace inside one of them neither opens nor closes the body.
   */
  private Token lexScriptBody() {
    while (pos < src.length()) {
      char b = src.charAt(pos);
      if (b != ' ' && b != '\t' && b != '\r' && b != '\n') {
        break;
      }
      pos++;
    }
    int start = pos;
    if (at(pos) != '{') {
      String found = pos < src.length() ? quoteChar(src.codePointAt(pos)) : "eof";
      throw fail(
          "scorium::parse::unexpected_token",
          "expected '{' after 'script', found " + found + " at offset " + pos,
          pos,
          pos + 1);
    }
    pos++;
    int bodyStart = pos;
    int depth = 1;
    while (pos < src.length()) {
      char ch = src.charAt(pos);
      if (ch == '"' || ch == '\'') {
        skipLuaShortString(ch);
      } else if (ch == '-' && at(pos + 1) == '-') {
        int commentStart = pos;
        pos += 2;
        int opener = luaLongBracketAt(pos);
        if (opener >= 0) {
          skipLuaLongBracket(opener, commentStart);
        } else {
          while (pos < src.length() && src.charAt(pos) != '\n') {
            pos++;
          }
        }
      } else if (ch == '[' && luaLongBracketAt(pos) >= 0) {
        skipLuaLongBracket(luaLongBracketAt(pos), pos);
      } else if (ch == '{') {
        depth++;
        pos++;
      } else if (ch == '}') {
        depth--;
        if (depth == 0) {
          String raw = src.substring(bodyStart, pos);
          pos++; // consume the closing '}'
          return emit(Token.rawScript(src.substring(start, pos), start, raw));
        }
        pos++;
      } else {
        pos++;
      }
    }
    throw fail("scorium::parse::unexpected_eof", "unterminated script block", start, pos);
  }

  /** Skips a Lua {@code "..."}/{@code '...'} string, honoring backslash escapes. */
  private void skipLuaShortString(char quote) {
    pos++; // opening quote
    while (pos < src.length()) {
      char c = src.charAt(pos++);
      if (c == '\\') {
        pos++;
      } else if (c == quote) {
        return;
      }
    }
  }

  /**
   * Returns the number of {@code =} in a Lua long-bracket opener ({@code [[}, {@code [=[}, ...)
   * starting at {@code at}, or -1 if there is none.
   */
  private int luaLongBracketAt(int at) {
    if (at(at) != '[') {
      return -1;
    }
    int cursor = at + 1;
    while (at(cursor) == '=') {
      cursor++;
    }
    return at(cursor) == '[' ? cursor - at - 1 : -1;
  }

  /** Skips a long bracket opened at {@code pos} with {@code equals} {@code =} signs. */
  private void skipLuaLongBracket(int equals, int errorStart) {
    pos += equals + 2;
    String close = "]" + "=".repeat(equals) + "]";
    int end = src.indexOf(close, pos);
    if (end < 0) {
      pos = src.length();
      throw fail(
          "scorium::parse::unexpected_eof",
          "unterminated Lua long bracket in the script body",
          errorStart,
          pos);
    }
    pos = end + close.length();
  }

  private Token lexBlockComment(int start) {
    int closeAt = -1;
    for (int i = start + 4; i + 1 < src.length(); i++) {
      if (src.charAt(i) == ']' && src.charAt(i + 1) == ']') {
        closeAt = i;
        break;
      }
    }
    if (closeAt == -1) {
      throw fail(
          "scorium::lex::unterminated_comment", "unterminated block comment", start, src.length());
    }
    String text = src.substring(start + 4, closeAt);
    pos = closeAt + 2;
    return emit(Token.comment(src.substring(start, pos), start, text, true));
  }

  private Token lexQuotedString(int start) {
    pos++; // opening quote
    StringBuilder out = new StringBuilder();
    while (true) {
      if (pos >= src.length() || src.charAt(pos) == '\n') {
        throw fail("scorium::lex::unterminated_string", "unterminated string literal", start, pos);
      }
      char ch = src.charAt(pos);
      if (ch == '"') {
        pos++;
        break;
      }
      if (ch == '\\') {
        boolean escPresent = pos + 1 < src.length();
        char esc = at(pos + 1);
        char mapped = 0;
        boolean ok = escPresent;
        if (ok) {
          switch (esc) {
            case '"' -> mapped = '"';
            case '\\' -> mapped = '\\';
            case 'n' -> mapped = '\n';
            case 't' -> mapped = '\t';
            case 'r' -> mapped = '\r';
            default -> ok = false;
          }
        }
        if (!ok) {
          String escText = escPresent ? String.valueOf(esc) : "";
          throw fail("scorium::lex::unexpected_char", "invalid escape \\" + escText, pos, pos + 2);
        }
        out.append(mapped);
        pos += 2;
        continue;
      }
      out.append(ch);
      pos++;
    }
    return emit(Token.string(src.substring(start, pos), start, out.toString()));
  }

  private Token lexColor(int start) {
    pos++; // '#'
    int hexStart = pos;
    while (pos < src.length() && isHex(src.charAt(pos))) {
      pos++;
    }
    String hex = src.substring(hexStart, pos);
    if (hex.length() != 6 && hex.length() != 8) {
      throw fail(
          "scorium::lex::unexpected_char",
          "color literal must have 6 or 8 hex digits, got " + hex.length(),
          start,
          pos);
    }
    return emit(
        Token.color(src.substring(start, pos), start, hex.toUpperCase(java.util.Locale.ROOT)));
  }

  /**
   * Lexes a word that starts with a digit (or with {@code .} then a digit, in value position) and
   * classifies it per scorium-spec §1 "Words": exactly an int, a float, or a number directly
   * followed by a duration unit; anything else ({@code 1920x1080}, {@code 10.0.0.1}, {@code
   * 2024-01-15}, {@code 1.5e3}, {@code 1+2}) is a bare word, lexed as an identifier-like token that
   * evaluates to its own text. An unspaced {@code +}/{@code -} followed by another word character
   * stays inside the word, as in letter-led bare runs; any other operator ends the word, and {@link
   * #pushOperator} then rejects it if it is squeezed ({@code 1*2}).
   */
  private Token lexDigitWord(int start) {
    pos = start;
    while (pos < src.length()) {
      char c = src.charAt(pos);
      if (isDigitWordChar(c)) {
        pos++;
        continue;
      }
      if ((c == '+' || c == '-') && isDigitWordChar(at(pos + 1)) && pos + 1 < src.length()) {
        pos++;
        continue;
      }
      break;
    }
    String text = src.substring(start, pos);

    if (isAllDigits(text)) {
      try {
        return emit(Token.intLit(text, start, Long.parseLong(text)));
      } catch (NumberFormatException e) {
        throw fail(
            "scorium::lex::integer_out_of_range",
            "integer literal "
                + text
                + " is outside the 64-bit signed range (largest is 9223372036854775807)",
            start,
            pos);
      }
    }
    if (isPlainFloat(text)) {
      return emit(Token.floatLit(text, start, Double.parseDouble(text)));
    }
    for (String unit : DURATION_UNITS) {
      if (text.endsWith(unit)) {
        String num = text.substring(0, text.length() - unit.length());
        if (isAllDigits(num) || isPlainFloat(num)) {
          return emit(Token.duration(text, start, Double.parseDouble(num), unit));
        }
      }
    }
    return emit(Token.simple(TokenKind.IDENT, text, start));
  }

  private static boolean isDigitWordChar(char c) {
    return isIdentStart(c) || isDigit(c) || c == '.';
  }

  private static boolean isAllDigits(String s) {
    if (s.isEmpty()) {
      return false;
    }
    for (int k = 0; k < s.length(); k++) {
      if (!isDigit(s.charAt(k))) {
        return false;
      }
    }
    return true;
  }

  /** {@code digit* '.' digit+}: {@code 1.5} and {@code .5}, but not {@code 5.} or {@code 1.2.3}. */
  private static boolean isPlainFloat(String s) {
    int dot = s.indexOf('.');
    if (dot < 0 || dot == s.length() - 1) {
      return false;
    }
    return (dot == 0 || isAllDigits(s.substring(0, dot))) && isAllDigits(s.substring(dot + 1));
  }

  /**
   * Lexes a strict key/node-name identifier: letters, digits, {@code _}, {@code -} only -- no
   * {@code +} embedding, no {@code $} interpolation (those are value-position bare-string
   * extensions, §1).
   */
  private Token lexPlainIdent(int start) {
    while (pos < src.length() && isIdentContinue(src.charAt(pos))) {
      pos++;
    }
    return finishIdentLike(start, src.substring(start, pos));
  }

  /**
   * Lexes a value-position bare run: a mixed sequence of ident-continue characters, {@code $name}
   * interpolations, and unspaced {@code +}/ {@code -} chained onto a continuing run. Produces a
   * plain ident token if there was no {@code $} anywhere (matching {@link Expr.Ident}, including
   * any embedded {@code +}/{@code -}), otherwise a barestr token carrying literal/interpolation
   * parts (matching {@link StrLit.Bare}).
   */
  private Token lexValueBareRun(int start) {
    List<BarePart> parts = new ArrayList<>();
    StringBuilder lit = new StringBuilder();
    boolean hasDollar = false;

    while (true) {
      boolean present = pos < src.length();
      char ch = at(pos);
      if (present && isIdentContinue(ch)) {
        lit.append(ch);
        pos++;
        continue;
      }
      if (present && ch == '$' && isIdentStart(at(pos + 1))) {
        hasDollar = true;
        if (lit.length() > 0) {
          parts.add(new BarePart.Literal(lit.toString()));
          lit.setLength(0);
        }
        pos++; // '$'
        int nameStart = pos;
        while (pos < src.length() && isIdentContinue(src.charAt(pos))) {
          pos++;
        }
        parts.add(new BarePart.Interp(src.substring(nameStart, pos)));
        continue;
      }
      if (present && (ch == '+' || ch == '-')) {
        boolean nextPresent = pos + 1 < src.length();
        char next = at(pos + 1);
        if (nextPresent && (isIdentContinue(next) || next == '$')) {
          lit.append(ch);
          pos++;
          continue;
        }
      }
      break;
    }
    if (lit.length() > 0) {
      parts.add(new BarePart.Literal(lit.toString()));
    }

    if (!hasDollar && parts.size() == 1 && parts.get(0) instanceof BarePart.Literal literal) {
      return finishIdentLike(start, literal.text());
    }
    return emit(Token.bareStr(src.substring(start, pos), start, parts));
  }

  private Token finishIdentLike(int start, String text) {
    return switch (text) {
      case "true" -> emit(Token.boolLit(text, start, true));
      case "false" -> emit(Token.boolLit(text, start, false));
      case "nil" -> emit(Token.simple(TokenKind.NIL, text, start));
      case "and" -> emit(Token.simple(TokenKind.AND, text, start));
      case "or" -> emit(Token.simple(TokenKind.OR, text, start));
      case "not" -> emit(Token.simple(TokenKind.NOT, text, start));
      case "if" -> emit(Token.simple(TokenKind.IF, text, start));
      case "then" -> emit(Token.simple(TokenKind.THEN, text, start));
      case "elseif" -> emit(Token.simple(TokenKind.ELSEIF, text, start));
      case "else" -> emit(Token.simple(TokenKind.ELSE, text, start));
      case "end" -> emit(Token.simple(TokenKind.END, text, start));
      case "for" -> emit(Token.simple(TokenKind.FOR, text, start));
      case "do" -> emit(Token.simple(TokenKind.DO, text, start));
      case "while" -> emit(Token.simple(TokenKind.WHILE, text, start));
      case "local" -> emit(Token.simple(TokenKind.LOCAL, text, start));
      case "return" -> emit(Token.simple(TokenKind.RETURN, text, start));
      case "fn" -> emit(Token.simple(TokenKind.FN, text, start));
      case "include" -> emit(Token.simple(TokenKind.INCLUDE, text, start));
      case "script" -> {
        pendingScriptBody = true;
        yield emit(Token.simple(TokenKind.SCRIPT, text, start));
      }
      default -> emit(Token.simple(TokenKind.IDENT, text, start));
    };
  }

  private static boolean isIdentStart(char b) {
    return (b >= 'A' && b <= 'Z') || (b >= 'a' && b <= 'z') || b == '_';
  }

  private static boolean isIdentContinue(char b) {
    return isIdentStart(b) || isDigit(b) || b == '-';
  }

  private static boolean isDigit(char b) {
    return b >= '0' && b <= '9';
  }

  private static boolean isHex(char b) {
    return isDigit(b) || (b >= 'a' && b <= 'f') || (b >= 'A' && b <= 'F');
  }

  private static boolean isSqueezeBoundary(char b, boolean present) {
    if (!present) {
      return false;
    }
    if (b == ' ' || b == '\t' || b == '\r' || b == '\n') {
      return false;
    }
    return switch (b) {
      case ',', '{', '}', '[', ']' -> false;
      default -> true;
    };
  }

  private static String quoteChar(int codePoint) {
    return "'" + Character.toString(codePoint) + "'";
  }
}
