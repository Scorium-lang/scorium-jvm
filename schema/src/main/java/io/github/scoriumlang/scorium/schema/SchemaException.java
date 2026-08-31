package io.github.scoriumlang.scorium.schema;

import io.github.scoriumlang.scorium.ScoriumException;
import io.github.scoriumlang.scorium.SourceFile;
import io.github.scoriumlang.scorium.SourceSpan;

/**
 * One schema-validation failure: a {@code scorium::schema::*} code, a span, and a {@code format()}
 * renderer -- the same diagnostic contract every other Scorium exception follows -- plus {@link
 * #suggestion()}, {@link #node()}, and {@link #key()} for the extra context schema diagnostics
 * carry. {@link Schema#validate} collects every one of these it finds rather than throwing on the
 * first (see {@link ValidationResult}); constructing one is not itself an error-signaling act the
 * way it is for {@code Eval}'s exceptions.
 */
public final class SchemaException extends ScoriumException {

  private final String suggestion;
  private final String node;
  private final String key;

  public SchemaException(
      String code,
      String message,
      SourceFile source,
      SourceSpan span,
      String node,
      String key,
      String suggestion) {
    super(code, message, source, span);
    this.node = node;
    this.key = key;
    this.suggestion = suggestion;
  }

  /**
   * The nearby valid name suggested for an unknown key/node, or {@code null} if none was close
   * enough.
   */
  public String suggestion() {
    return suggestion;
  }

  /**
   * The node this error concerns ({@code <document>} for the root), or {@code null} when not
   * applicable.
   */
  public String node() {
    return node;
  }

  /** The key this error concerns, or {@code null} when not applicable. */
  public String key() {
    return key;
  }
}
