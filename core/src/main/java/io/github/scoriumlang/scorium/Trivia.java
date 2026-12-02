package io.github.scoriumlang.scorium;

import java.util.List;

/**
 * Comment/blank-line info attached to an item, for the formatter only -- evaluation never reads it.
 * Preservation is item-granularity: a comment leading an item (its own line above), trailing one
 * (same line, after it), or closing one of its bodies (own line, right before that body's {@code
 * }}, {@code elseif}, {@code else} or {@code end}). A comment inside an expression, list or call
 * isn't tracked and is dropped on format (scorium-spec §4).
 *
 * @param trailing {@code null} when the item has no same-line trailing comment
 * @param closing the comments closing each of this item's bodies, in source order (one list for a
 *     node, function, {@code for} or {@code while}; for an {@code if}: the then-body, each {@code
 *     elseif} body, then the else-body when present). Empty for items without bodies.
 */
public record Trivia(
    List<Comment> leading, Comment trailing, boolean blankLineBefore, List<List<Comment>> closing) {

  /** Trivia for an item with no body-closing comments. */
  public Trivia(List<Comment> leading, Comment trailing, boolean blankLineBefore) {
    this(leading, trailing, blankLineBefore, List.of());
  }

  /** The comments closing body {@code index}, or an empty list when there are none. */
  public List<Comment> closing(int index) {
    return index < closing.size() ? closing.get(index) : List.of();
  }
}
