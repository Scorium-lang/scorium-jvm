package io.github.scoriumlang.scorium;

/** A {@code #}/{@code --} line comment or a {@code --[[ ]]} block comment (scorium-spec §4). */
public record Comment(String text, boolean block) {}
