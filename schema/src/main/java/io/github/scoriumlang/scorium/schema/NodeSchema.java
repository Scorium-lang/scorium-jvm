package io.github.scoriumlang.scorium.schema;

import java.util.Map;

/**
 * The schema for one node's body: its expected keys, child node schemas, and policies. {@code
 * headerValidator} is {@code null} when the node's header is unconstrained.
 */
public record NodeSchema(
    Map<String, KeySchema> keys,
    Map<String, NodeSchema> children,
    boolean allowUnknownKeys,
    DuplicateKeyPolicy duplicateKeyPolicy,
    HeaderValidator headerValidator) {

  public static NodeSchemaBuilder builder() {
    return new NodeSchemaBuilder();
  }
}
