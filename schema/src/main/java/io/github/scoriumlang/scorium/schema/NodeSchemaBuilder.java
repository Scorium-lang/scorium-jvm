package io.github.scoriumlang.scorium.schema;

import java.util.LinkedHashMap;
import java.util.Map;

/** A fluent builder for {@link NodeSchema}. */
public final class NodeSchemaBuilder {

  private final Map<String, KeySchema> keys = new LinkedHashMap<>();
  private final Map<String, NodeSchema> children = new LinkedHashMap<>();
  private boolean allowUnknownKeys;
  private DuplicateKeyPolicy duplicateKeyPolicy = DuplicateKeyPolicy.ERROR;
  private HeaderValidator headerValidator;

  NodeSchemaBuilder() {}

  public NodeSchemaBuilder key(String name, ValueType type) {
    keys.put(name, new KeySchema(type, false));
    return this;
  }

  public NodeSchemaBuilder requiredKey(String name, ValueType type) {
    keys.put(name, new KeySchema(type, true));
    return this;
  }

  public NodeSchemaBuilder node(String name, NodeSchema child) {
    children.put(name, child);
    return this;
  }

  public NodeSchemaBuilder allowUnknownKeys(boolean allow) {
    this.allowUnknownKeys = allow;
    return this;
  }

  public NodeSchemaBuilder duplicateKeyPolicy(DuplicateKeyPolicy policy) {
    this.duplicateKeyPolicy = policy;
    return this;
  }

  public NodeSchemaBuilder header(HeaderValidator validator) {
    this.headerValidator = validator;
    return this;
  }

  public NodeSchema build() {
    return new NodeSchema(
        Map.copyOf(keys),
        Map.copyOf(children),
        allowUnknownKeys,
        duplicateKeyPolicy,
        headerValidator);
  }
}
