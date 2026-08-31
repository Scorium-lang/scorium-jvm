package io.github.scoriumlang.scorium.schema;

/** One leaf key's expected type and whether it's required. */
public record KeySchema(ValueType valueType, boolean required) {}
