package io.github.scoriumlang.scorium;

import java.util.List;

/** One {@code if}/{@code elseif} condition-and-body pair. */
public record IfBranch(Expr cond, List<Item> body) {}
