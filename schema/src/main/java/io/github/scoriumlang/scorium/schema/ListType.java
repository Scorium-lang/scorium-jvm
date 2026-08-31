package io.github.scoriumlang.scorium.schema;

/** Checks every element of a list value against {@code items}. */
public record ListType(ValueType items) implements ValueType {

  public static ListType of(ValueType items) {
    return new ListType(items);
  }
}
