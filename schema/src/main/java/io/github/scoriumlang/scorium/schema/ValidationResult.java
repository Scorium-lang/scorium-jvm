package io.github.scoriumlang.scorium.schema;

import java.util.List;

/** Every problem {@link Schema#validate} found -- not just the first. */
public record ValidationResult(List<SchemaException> errors) {

  public boolean isValid() {
    return errors.isEmpty();
  }
}
