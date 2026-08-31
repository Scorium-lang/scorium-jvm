package io.github.scoriumlang.scorium;

import java.util.List;

/** A parsed source file: its items, any trailing end-of-file comments, and the original source. */
public record Document(List<Item> items, List<Comment> trailing, SourceFile source) {}
