package io.github.scoriumlang.scorium;

import java.util.List;

/**
 * Comment/blank-line info attached to an item, for the formatter only -- evaluation never reads it.
 * Preservation is item-granularity only: a comment leading an item (its own line above) or trailing
 * one (same line, after it). A comment between {@code =} and its value, or inside a list/call's
 * parens, isn't tracked and is dropped on format -- matches scorium-rust's own documented
 * limitation.
 *
 * @param trailing {@code null} when the item has no same-line trailing comment
 */
public record Trivia(List<Comment> leading, Comment trailing, boolean blankLineBefore) {}
