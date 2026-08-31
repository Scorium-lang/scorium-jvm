package io.github.scoriumlang.scorium.testfixtures;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A minimal hand-rolled JSON reader, scoped to test/conformance-harness code only -- {@code core}'s
 * main source set stays free of a JSON dependency, since an embedding host shouldn't need one on
 * the classpath just to call {@code parse}/{@code evaluate}. Not a general-purpose JSON library: no
 * writer, no streaming, no configuration -- exactly what reading a conformance fixture needs.
 */
public sealed interface Json {

  record Obj(Map<String, Json> fields) implements Json {}

  record Arr(List<Json> items) implements Json {}

  record Str(String value) implements Json {}

  /**
   * {@code raw} is the exact source digits, never parsed to a Java number here -- callers decide
   * int vs. double vs. exact-string.
   */
  record Num(String raw) implements Json {}

  record Bool(boolean value) implements Json {}

  record Null() implements Json {}

  static Json parse(String text) {
    Parser p = new Parser(text);
    Json value = p.parseValue();
    p.skipWhitespace();
    if (!p.atEnd()) {
      throw new IllegalArgumentException("trailing content after JSON value at offset " + p.pos);
    }
    return value;
  }

  // --- convenience accessors -------------------------------------------------

  default Obj asObj() {
    return (Obj) this;
  }

  default Arr asArr() {
    return (Arr) this;
  }

  default String asString() {
    return ((Str) this).value();
  }

  default boolean asBoolean() {
    return ((Bool) this).value();
  }

  default long asLong() {
    return Long.parseLong(((Num) this).raw());
  }

  default Json get(String key) {
    Json v = asObj().fields().get(key);
    return v == null ? new Null() : v;
  }

  default boolean has(String key) {
    return asObj().fields().containsKey(key);
  }

  default boolean isNull() {
    return this instanceof Null;
  }

  final class Parser {
    private final String text;
    int pos;

    Parser(String text) {
      this.text = text;
    }

    boolean atEnd() {
      return pos >= text.length();
    }

    void skipWhitespace() {
      while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
        pos++;
      }
    }

    private char peek() {
      if (pos >= text.length()) {
        throw new IllegalArgumentException("unexpected end of JSON input");
      }
      return text.charAt(pos);
    }

    private char advance() {
      char c = peek();
      pos++;
      return c;
    }

    private void expect(char c) {
      if (advance() != c) {
        throw new IllegalArgumentException("expected '" + c + "' at offset " + (pos - 1));
      }
    }

    Json parseValue() {
      skipWhitespace();
      char c = peek();
      return switch (c) {
        case '{' -> parseObject();
        case '[' -> parseArray();
        case '"' -> new Str(parseStringLiteral());
        case 't' -> {
          expectLiteral("true");
          yield new Bool(true);
        }
        case 'f' -> {
          expectLiteral("false");
          yield new Bool(false);
        }
        case 'n' -> {
          expectLiteral("null");
          yield new Null();
        }
        default -> parseNumber();
      };
    }

    private void expectLiteral(String literal) {
      if (pos + literal.length() > text.length() || !text.startsWith(literal, pos)) {
        throw new IllegalArgumentException("expected `" + literal + "` at offset " + pos);
      }
      pos += literal.length();
    }

    private Obj parseObject() {
      expect('{');
      Map<String, Json> fields = new LinkedHashMap<>();
      skipWhitespace();
      if (peek() == '}') {
        pos++;
        return new Obj(fields);
      }
      while (true) {
        skipWhitespace();
        String key = parseStringLiteral();
        skipWhitespace();
        expect(':');
        Json value = parseValue();
        fields.put(key, value);
        skipWhitespace();
        char next = advance();
        if (next == '}') {
          break;
        }
        if (next != ',') {
          throw new IllegalArgumentException("expected ',' or '}' at offset " + (pos - 1));
        }
      }
      return new Obj(fields);
    }

    private Arr parseArray() {
      expect('[');
      List<Json> items = new ArrayList<>();
      skipWhitespace();
      if (peek() == ']') {
        pos++;
        return new Arr(items);
      }
      while (true) {
        items.add(parseValue());
        skipWhitespace();
        char next = advance();
        if (next == ']') {
          break;
        }
        if (next != ',') {
          throw new IllegalArgumentException("expected ',' or ']' at offset " + (pos - 1));
        }
      }
      return new Arr(items);
    }

    private String parseStringLiteral() {
      expect('"');
      StringBuilder out = new StringBuilder();
      while (true) {
        char c = advance();
        if (c == '"') {
          break;
        }
        if (c == '\\') {
          char esc = advance();
          switch (esc) {
            case '"' -> out.append('"');
            case '\\' -> out.append('\\');
            case '/' -> out.append('/');
            case 'n' -> out.append('\n');
            case 't' -> out.append('\t');
            case 'r' -> out.append('\r');
            case 'b' -> out.append('\b');
            case 'f' -> out.append('\f');
            case 'u' -> {
              String hex = text.substring(pos, pos + 4);
              pos += 4;
              out.append((char) Integer.parseInt(hex, 16));
            }
            default ->
                throw new IllegalArgumentException(
                    "invalid escape \\" + esc + " at offset " + (pos - 1));
          }
          continue;
        }
        out.append(c);
      }
      return out.toString();
    }

    private Num parseNumber() {
      int start = pos;
      if (peek() == '-') {
        pos++;
      }
      while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
        pos++;
      }
      if (pos < text.length() && text.charAt(pos) == '.') {
        pos++;
        while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
          pos++;
        }
      }
      if (pos < text.length() && (text.charAt(pos) == 'e' || text.charAt(pos) == 'E')) {
        pos++;
        if (pos < text.length() && (text.charAt(pos) == '+' || text.charAt(pos) == '-')) {
          pos++;
        }
        while (pos < text.length() && Character.isDigit(text.charAt(pos))) {
          pos++;
        }
      }
      if (pos == start) {
        throw new IllegalArgumentException("invalid JSON value at offset " + start);
      }
      return new Num(text.substring(start, pos));
    }
  }
}
