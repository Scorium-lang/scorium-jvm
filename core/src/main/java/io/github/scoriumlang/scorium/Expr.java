package io.github.scoriumlang.scorium;

import java.util.List;

/**
 * One Scorium expression node. Unlike {@link Item}, an expression carries no span of its own --
 * matches scorium-go/scorium-js exactly.
 */
public sealed interface Expr {

  record IntLit(long value) implements Expr {}

  record FloatLit(double value) implements Expr {}

  record BoolLit(boolean value) implements Expr {}

  record NilLit() implements Expr {}

  /**
   * {@code hex} is an uppercase 6 or 8 hex-digit string (see the lexer), alpha not yet normalized.
   */
  record ColorLit(String hex) implements Expr {}

  /**
   * {@code unit} is the raw source unit text (e.g. {@code "ms"}); parsed into a strict unit at
   * evaluation.
   */
  record DurationLit(double amount, String unit) implements Expr {}

  record StrLitExpr(StrLit lit) implements Expr {}

  record ListLit(List<Expr> items) implements Expr {}

  /**
   * A bare identifier used where an expression is expected. Per §1's identifier resolution: (1)
   * local/param/loop-var, (2) @-variable, (3) sibling leaf, (4) host value, (5) fallback to a
   * literal string.
   */
  record Ident(String name) implements Expr {}

  record Unary(UnOp op, Expr operand) implements Expr {}

  record Binary(BinOp op, Expr left, Expr right) implements Expr {}

  /**
   * {@code base.field}, uncalled. Per §1: if {@code base} isn't a real binding this is just a
   * literal string ({@code cert.pem}); only a real value throws (no field access without a call --
   * only {@code .field(...)} is supported). This is a call's callee shape.
   */
  record Member(Expr base, String field) implements Expr {}

  /**
   * {@code callee(args)}. {@code callee} is an {@link Ident} (plain function call) or a {@link
   * Member} (method call, colors only); anything else is not callable.
   */
  record Call(Expr callee, List<Expr> args) implements Expr {}
}
