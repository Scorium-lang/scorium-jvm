package io.github.scoriumlang.scorium;

import java.util.List;

/**
 * The kind-specific data of one {@link Item}. Deliberately does not carry span or trivia itself --
 * both live on the enclosing {@link Item} record instead, computed once the item's extent is fully
 * known. Go patches an item's span onto the node after construction ({@code SetItemSpan}), which
 * Java records cannot support; splitting {@code Item} into an (span, trivia, kind) wrapper around
 * this span-free kind sidesteps the problem entirely rather than fighting it.
 */
public sealed interface ItemKind {

  record LeafDecl(String key, Expr value) implements ItemKind {}

  record NodeDecl(String name, HeaderValue header, List<Item> body) implements ItemKind {}

  /** {@code @name = value}. */
  record VarDef(String name, Expr value) implements ItemKind {}

  record IfStmt(
      Expr cond, List<Item> thenBody, List<IfBranch> elifs, List<Item> elseBody, boolean hasElse)
      implements ItemKind {}

  /**
   * A numeric {@code for varName = start, stop[, step] do ... end}. {@code step} is {@code null}
   * when omitted.
   */
  record ForStmt(String varName, Expr start, Expr stop, Expr step, List<Item> body)
      implements ItemKind {}

  record WhileStmt(Expr cond, List<Item> body) implements ItemKind {}

  /**
   * {@code local name = expr}. Unlike {@code @name = expr}, this binding is reassignable via a
   * later {@code name = expr} leaf (scorium-spec §1 "Reassignment").
   */
  record LocalStmt(String name, Expr value) implements ItemKind {}

  /** {@code value} is {@code null} for a bare {@code return} with no value. */
  record ReturnStmt(Expr value) implements ItemKind {}

  record FnDef(String name, List<String> params, List<Item> body) implements ItemKind {}

  /**
   * A call expression used as a full statement (matches scorium-rust's {@code ItemKind::Call}). The
   * parser only ever produces this for a bare {@code ident(args)} shape.
   */
  record ExprStmt(Expr expr) implements ItemKind {}

  record IncludeStmt(Expr path) implements ItemKind {}

  /**
   * {@code script { ... }}: raw Lua text, captured verbatim and never parsed as Scorium or
   * reformatted (scorium-spec §1). This build can parse and format a document containing one, but
   * not execute it.
   */
  record ScriptBlock(String raw) implements ItemKind {}
}
