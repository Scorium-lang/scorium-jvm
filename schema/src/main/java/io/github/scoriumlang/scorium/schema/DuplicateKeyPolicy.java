package io.github.scoriumlang.scorium.schema;

/** Controls what happens when a leaf key repeats within one node body. */
public enum DuplicateKeyPolicy {
  ERROR,
  LAST_WINS,
  FIRST_WINS
}
