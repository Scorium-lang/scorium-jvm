package io.github.scoriumlang.scorium.cli;

import java.util.List;
import java.util.Map;

/**
 * A minimal hand-rolled, 2-space-indented JSON writer -- {@code core} stays free of a JSON
 * dependency (see {@link io.github.scoriumlang.scorium.Portable}), so this is the CLI's own, scoped
 * to exactly what {@code --json} output needs: {@code null}, {@link Boolean}, {@link String}, any
 * {@link Number}, {@link Map} (rendered as a JSON object, insertion order preserved), and {@link
 * List} (rendered as a JSON array).
 */
final class JsonWriter {

  private JsonWriter() {}

  static String write(Object value) {
    StringBuilder out = new StringBuilder();
    writeValue(out, value, 0);
    return out.toString();
  }

  private static void writeValue(StringBuilder out, Object value, int depth) {
    switch (value) {
      case null -> out.append("null");
      case Boolean b -> out.append(b.toString());
      case Number n -> out.append(n.toString());
      case String s -> writeString(out, s);
      case Map<?, ?> map -> writeObject(out, map, depth);
      case List<?> list -> writeArray(out, list, depth);
      default ->
          throw new IllegalArgumentException("cannot encode " + value.getClass() + " as JSON");
    }
  }

  private static void writeObject(StringBuilder out, Map<?, ?> map, int depth) {
    if (map.isEmpty()) {
      out.append("{}");
      return;
    }
    out.append("{\n");
    int i = 0;
    for (Map.Entry<?, ?> entry : map.entrySet()) {
      indent(out, depth + 1);
      writeString(out, String.valueOf(entry.getKey()));
      out.append(": ");
      writeValue(out, entry.getValue(), depth + 1);
      if (++i < map.size()) {
        out.append(',');
      }
      out.append('\n');
    }
    indent(out, depth);
    out.append('}');
  }

  private static void writeArray(StringBuilder out, List<?> list, int depth) {
    if (list.isEmpty()) {
      out.append("[]");
      return;
    }
    out.append("[\n");
    for (int i = 0; i < list.size(); i++) {
      indent(out, depth + 1);
      writeValue(out, list.get(i), depth + 1);
      if (i + 1 < list.size()) {
        out.append(',');
      }
      out.append('\n');
    }
    indent(out, depth);
    out.append(']');
  }

  private static void writeString(StringBuilder out, String s) {
    out.append('"');
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '"' -> out.append("\\\"");
        case '\\' -> out.append("\\\\");
        case '\n' -> out.append("\\n");
        case '\t' -> out.append("\\t");
        case '\r' -> out.append("\\r");
        default -> {
          if (c < 0x20) {
            out.append("\\u%04x".formatted((int) c));
          } else {
            out.append(c);
          }
        }
      }
    }
    out.append('"');
  }

  private static void indent(StringBuilder out, int depth) {
    out.append("  ".repeat(depth));
  }
}
