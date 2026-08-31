package io.github.scoriumlang.scorium.schema;

/**
 * One of the built-in schema value types. {@link #FLOAT} accepts an Int value too (implicit
 * widening, matching scorium-rust's own numeric-widening rule); {@link #ANY} accepts any typed
 * value.
 */
public enum BuiltinType implements ValueType {
  STRING("string"),
  INTEGER("integer"),
  FLOAT("float"),
  BOOLEAN("boolean"),
  COLOR("color"),
  DURATION("duration"),
  ANY("any");

  private final String text;

  BuiltinType(String text) {
    this.text = text;
  }

  public String text() {
    return text;
  }

  /**
   * The {@link io.github.scoriumlang.scorium.Value} type name this corresponds to ({@code integer
   * -> int}, {@code boolean -> bool}).
   */
  String valueKindName() {
    return switch (this) {
      case INTEGER -> "int";
      case BOOLEAN -> "bool";
      default -> text;
    };
  }
}
