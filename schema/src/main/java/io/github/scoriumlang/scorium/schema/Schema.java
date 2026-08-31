package io.github.scoriumlang.scorium.schema;

import io.github.scoriumlang.scorium.Entry;
import java.util.List;
import java.util.Map;

/** The schema for a whole document: its expected top-level nodes and leaf keys. */
public record Schema(
    Map<String, NodeSchema> nodes, Map<String, KeySchema> rootKeys, boolean allowUnknownNodes) {

  public static SchemaBuilder builder() {
    return new SchemaBuilder();
  }

  public ValidationResult validate(List<Entry> entries) {
    return validate(entries, ValidateOptions.NONE);
  }

  public ValidationResult validate(List<Entry> entries, ValidateOptions options) {
    return Validator.validate(this, entries, options);
  }
}
