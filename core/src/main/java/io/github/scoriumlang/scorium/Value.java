package io.github.scoriumlang.scorium;

import java.util.List;

/**
 * The result of evaluating a Scorium literal or expression. Distinct from {@link Expr}, which is
 * the syntax -- this is what you get after evaluation, and what the schema package validates and a
 * host application inspects.
 *
 * <p>Record-derived {@code equals()}/{@code hashCode()} on the {@code double}-carrying variants
 * must <strong>not</strong> be used for any of Scorium's three distinct equality needs (spec §2
 * runtime {@code ==}, ordering, or fixture-assertion equality) -- boxed {@code Double.equals} makes
 * {@code NaN.equals(NaN)} true and {@code 0.0.equals(-0.0)} false, both wrong for §2, and it can't
 * do the required Int/Float cross-type equality ({@code 2 == 2.0}) since they're different record
 * types. Use {@link Values#runtimeEquals} and {@link Values#compare} instead; this record's {@code
 * equals()} is structural/debug identity only.
 */
public sealed interface Value {

  record IntValue(long value) implements Value {}

  record FloatValue(double value) implements Value {}

  record BoolValue(boolean value) implements Value {}

  record NilValue() implements Value {}

  record StringValue(String value) implements Value {}

  /**
   * Color channels, each in {@code [0, 255]}. {@code int}, not {@code byte}, to avoid Java's
   * signed-byte sign extension.
   */
  record ColorValue(int r, int g, int b, int a) implements Value {}

  /**
   * {@code unit} is validated at construction time -- unlike {@link Expr.DurationLit}'s raw unit
   * text.
   */
  record DurationValue(double amount, DurationUnit unit) implements Value {}

  record ListValue(List<Value> items) implements Value {}
}
