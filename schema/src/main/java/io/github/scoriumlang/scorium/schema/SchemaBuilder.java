package io.github.scoriumlang.scorium.schema;

import java.util.LinkedHashMap;
import java.util.Map;

/** A fluent builder for {@link Schema}. */
public final class SchemaBuilder {

  private final Map<String, NodeSchema> nodes = new LinkedHashMap<>();
  private final Map<String, KeySchema> rootKeys = new LinkedHashMap<>();
  private boolean allowUnknownNodes;

  SchemaBuilder() {}

  public SchemaBuilder node(String name, NodeSchema child) {
    nodes.put(name, child);
    return this;
  }

  public SchemaBuilder key(String name, ValueType type) {
    rootKeys.put(name, new KeySchema(type, false));
    return this;
  }

  public SchemaBuilder requiredKey(String name, ValueType type) {
    rootKeys.put(name, new KeySchema(type, true));
    return this;
  }

  public SchemaBuilder allowUnknownNodes(boolean allow) {
    this.allowUnknownNodes = allow;
    return this;
  }

  public Schema build() {
    return new Schema(Map.copyOf(nodes), Map.copyOf(rootKeys), allowUnknownNodes);
  }
}
