package io.github.scoriumlang.scorium.schema;

/** One of: {@link BuiltinType}, {@link ListType}, {@link CustomType}. */
public sealed interface ValueType permits BuiltinType, ListType, CustomType {

  /** The human-readable name used in diagnostic messages ("expected list of color, found list"). */
  static String typeName(ValueType vt) {
    return switch (vt) {
      case BuiltinType t -> t.text();
      case ListType(ValueType items) -> "list of " + typeName(items);
      case CustomType(String name, var ignored) -> name;
    };
  }
}
