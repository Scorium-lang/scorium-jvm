package io.github.scoriumlang.scorium;

/**
 * A half-open source range, indexed by Java {@code char} (= UTF-16 code unit) offset -- since Java
 * {@link String} is natively UTF-16, this is simultaneously the internal lexer/parser
 * representation and, with no conversion pass, the UTF-16 position the shared tooling contract
 * requires (scorium-spec's {@code tooling/README.md}). Unlike scorium-go, which is byte-indexed and
 * must convert.
 */
public record SourceSpan(int start, int end) {}
