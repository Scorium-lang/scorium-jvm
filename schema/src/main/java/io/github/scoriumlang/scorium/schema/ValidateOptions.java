package io.github.scoriumlang.scorium.schema;

import io.github.scoriumlang.scorium.SourceFile;

/**
 * Carries the original source, so a {@link SchemaException} can render a source excerpt via {@code
 * format()}.
 */
public record ValidateOptions(SourceFile source) {

  public static final ValidateOptions NONE = new ValidateOptions(null);
}
