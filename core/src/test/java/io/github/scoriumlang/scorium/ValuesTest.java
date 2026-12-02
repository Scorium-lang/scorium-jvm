package io.github.scoriumlang.scorium;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ValuesTest {

  @Test
  void integerOverflowThrowsInsteadOfWrapping() {
    EvalException e =
        assertThrows(
            EvalException.class,
            () ->
                Values.arith(BinOp.ADD, new Value.IntValue(Long.MAX_VALUE), new Value.IntValue(1)));
    assertEquals("scorium::eval::arithmetic_overflow", e.code());
  }

  @Test
  void minimumIntegerModuloNegativeOneIsZeroNotOverflow() {
    Value result =
        Values.arith(BinOp.MOD, new Value.IntValue(Long.MIN_VALUE), new Value.IntValue(-1));
    assertEquals(new Value.IntValue(0), result);
  }

  @Test
  void integerDivisionAlwaysProducesAFloat() {
    Value result = Values.arith(BinOp.DIV, new Value.IntValue(4), new Value.IntValue(2));
    assertEquals(new Value.FloatValue(2.0), result);
  }

  @Test
  void divisionByZeroIsExplicit() {
    EvalException e =
        assertThrows(
            EvalException.class,
            () -> Values.arith(BinOp.DIV, new Value.IntValue(1), new Value.IntValue(0)));
    assertEquals("scorium::eval::division_by_zero", e.code());
  }

  @Test
  void euclideanModuloIsAlwaysNonNegative() {
    assertEquals(
        new Value.IntValue(2),
        Values.arith(BinOp.MOD, new Value.IntValue(-1), new Value.IntValue(3)));
  }

  @Test
  void mixedIntFloatComparisonDoesNotRoundLargeIntegers() {
    // 2^53 + 1 is not exactly representable as a double -- comparing the
    // exact Int against the nearest Float must not silently round the
    // integer down to match.
    boolean equal =
        Values.runtimeEquals(
            new Value.IntValue(9007199254740993L), new Value.FloatValue(9007199254740992.0));
    assertFalse(equal);
    boolean greater =
        Values.compare(
            BinOp.GT,
            new Value.IntValue(9007199254740993L),
            new Value.FloatValue(9007199254740992.0));
    assertTrue(greater);
  }

  @Test
  void nanIsUnequalToItselfForRuntimeEquals() {
    assertFalse(
        Values.runtimeEquals(new Value.FloatValue(Double.NaN), new Value.FloatValue(Double.NaN)));
  }

  @Test
  void nanComparisonsAreAlwaysFalse() {
    assertFalse(
        Values.compare(BinOp.LT, new Value.FloatValue(Double.NaN), new Value.FloatValue(1.0)));
    assertFalse(
        Values.compare(BinOp.GT, new Value.FloatValue(Double.NaN), new Value.FloatValue(1.0)));
  }

  @Test
  void intAndFloatCrossTypeEqualityIsExact() {
    assertTrue(Values.runtimeEquals(new Value.IntValue(2), new Value.FloatValue(2.0)));
    assertFalse(Values.runtimeEquals(new Value.IntValue(2), new Value.FloatValue(2.5)));
  }

  @Test
  void colorRendersAsUppercaseEightDigitHex() {
    assertEquals("#FF00AAFF", Values.colorToHex8(new Value.ColorValue(255, 0, 170, 255)));
  }

  @Test
  void durationRendersInSourceStyle() {
    assertEquals("600ms", Values.durationToString(new Value.DurationValue(600, DurationUnit.MS)));
    assertEquals("1.5s", Values.durationToString(new Value.DurationValue(1.5, DurationUnit.S)));
  }

  @Test
  void formatFloatPlainNeverUsesScientificNotationRegardlessOfMagnitude() {
    // Go's strconv.FormatFloat(f, 'f', -1, 64) never switches to scientific
    // notation; Java's Double.toString does outside [1e-3, 1e7), so this
    // is the one property most likely to silently regress.
    assertEquals("600", Values.formatFloatPlain(600.0));
    assertEquals("1.5", Values.formatFloatPlain(1.5));
    assertEquals("0.1", Values.formatFloatPlain(0.1));
    assertEquals("100000000000000000000", Values.formatFloatPlain(1e20));
    assertEquals("0.0000000001", Values.formatFloatPlain(1e-10));
    assertEquals("0", Values.formatFloatPlain(0.0));
    assertEquals("-0", Values.formatFloatPlain(-0.0));
    assertEquals("-1.5", Values.formatFloatPlain(-1.5));
  }

  @Test
  void nonFiniteFloatsFormatWithoutCrashing() {
    assertEquals("inf", Values.formatFloatPlain(Double.POSITIVE_INFINITY));
    assertEquals("-inf", Values.formatFloatPlain(Double.NEGATIVE_INFINITY));
    assertEquals("NaN", Values.formatFloatPlain(Double.NaN));
    assertEquals("inf", Values.displayValue(new Value.FloatValue(Double.POSITIVE_INFINITY)));
    assertEquals("NaN", Values.toDisplayForm(new Value.FloatValue(Double.NaN)));
    assertEquals(
        "infms",
        Values.durationToString(
            new Value.DurationValue(Double.POSITIVE_INFINITY, DurationUnit.MS)));
  }

  @Test
  void nilIsFalsyEverythingElseIsTruthy() {
    assertFalse(Values.isTruthy(new Value.NilValue()));
    assertFalse(Values.isTruthy(new Value.BoolValue(false)));
    assertTrue(Values.isTruthy(new Value.BoolValue(true)));
    assertTrue(Values.isTruthy(new Value.IntValue(0)));
    assertTrue(Values.isTruthy(new Value.StringValue("")));
  }

  @Test
  void incomparableTypesThrowTypeError() {
    EvalException e =
        assertThrows(
            EvalException.class,
            () -> Values.compare(BinOp.LT, new Value.StringValue("a"), new Value.IntValue(1)));
    assertEquals("scorium::eval::type_error", e.code());
  }

  @Test
  void stringOrderingUsesCodePointsNotUtf16Units() {
    Value emoji = new Value.StringValue("😀");
    Value halfwidth = new Value.StringValue("｡");
    Value ligature = new Value.StringValue("ﬀ");
    assertTrue(Values.compare(BinOp.GT, emoji, halfwidth));
    assertTrue(Values.compare(BinOp.GT, emoji, ligature));
    assertTrue(Values.compare(BinOp.LT, new Value.StringValue("a"), new Value.StringValue("ab")));
    assertTrue(Values.compare(BinOp.LTE, new Value.StringValue("😀"), new Value.StringValue("😀")));
    assertFalse(Values.compare(BinOp.LT, new Value.StringValue("b"), new Value.StringValue("a")));
  }
}
