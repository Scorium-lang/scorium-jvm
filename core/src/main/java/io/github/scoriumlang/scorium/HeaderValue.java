package io.github.scoriumlang.scorium;

/**
 * A node's optional header ({@code server "primary" { ... }}), tracking whether it was written bare
 * or quoted.
 */
public record HeaderValue(boolean quoted, String text) {}
