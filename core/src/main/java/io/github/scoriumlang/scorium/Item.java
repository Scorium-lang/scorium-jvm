package io.github.scoriumlang.scorium;

/**
 * One parsed statement/declaration: its source span, formatter-only trivia, and kind-specific data.
 * See {@link ItemKind} for why span and trivia live here rather than on each variant.
 *
 * @param trivia never {@code null}; use {@link Trivia#leading()}/{@link Trivia#trailing()} being
 *     empty/{@code null} to mean "none"
 */
public record Item(SourceSpan span, Trivia trivia, ItemKind kind) {}
