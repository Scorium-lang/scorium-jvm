package io.github.scoriumlang.scorium;

import java.util.List;

/**
 * Operations on {@link Value} that deliberately do not live on the record types themselves:
 * arithmetic, ordering, runtime equality, and display. See {@link Value}'s own doc comment for why
 * record-derived {@code equals()} cannot serve any of these.
 */
public final class Values {

  private static final double I64_MIN_AS_F64 = -9223372036854775808.0;
  private static final double I64_MAX_PLUS_ONE_AS_F64 = 9223372036854775808.0;

  private Values() {}

  /**
   * The human-readable type name used in diagnostic messages ("expected an integer, found string").
   */
  public static String typeName(Value v) {
    return switch (v) {
      case Value.IntValue ignored -> "int";
      case Value.FloatValue ignored -> "float";
      case Value.BoolValue ignored -> "bool";
      case Value.NilValue ignored -> "nil";
      case Value.StringValue ignored -> "string";
      case Value.ColorValue ignored -> "color";
      case Value.DurationValue ignored -> "duration";
      case Value.ListValue ignored -> "list";
    };
  }

  /** Lua-style truthiness: everything is truthy except {@code nil} and {@code false}. */
  public static boolean isTruthy(Value v) {
    return switch (v) {
      case Value.NilValue ignored -> false;
      case Value.BoolValue(boolean b) -> b;
      default -> true;
    };
  }

  /**
   * Renders a color as {@code "#RRGGBBAA"}, alpha always explicit -- matches scorium-spec's
   * conformance tagged-value encoding.
   */
  public static String colorToHex8(Value.ColorValue v) {
    return "#%02X%02X%02X%02X".formatted(v.r(), v.g(), v.b(), v.a());
  }

  /** Renders a duration in source style ({@code "600ms"}, {@code "1.5s"}, {@code "2m"}). */
  public static String durationToString(Value.DurationValue v) {
    return formatFloatPlain(v.amount()) + v.unit().text();
  }

  /**
   * Renders a finite float as the shortest decimal string that round-trips to the same {@code
   * double}, always in plain (non-scientific) notation -- matches Go's {@code
   * strconv.FormatFloat(f, 'f', -1, 64)}, used for duration amounts and value display. {@link
   * Double#toString} already computes the same shortest-round-trip digit sequence Go's formatter
   * does (both implement a Ryu/Grisu-family algorithm; the digits are a mathematical property of
   * the double, not a language choice), but switches to scientific notation outside {@code [1e-3,
   * 1e7)} where Go's {@code 'f'} mode never does -- {@link java.math.BigDecimal} losslessly
   * re-renders those same digits in plain form without recomputing them. Package-private: {@link
   * Format} reuses this directly rather than duplicating it.
   *
   * <p>Non-finite values have no decimal digits at all, so they use scorium-rs's display spellings
   * ({@code inf}, {@code -inf}, {@code NaN}) instead of reaching {@link java.math.BigDecimal},
   * which cannot represent them.
   */
  static String formatFloatPlain(double f) {
    if (Double.isNaN(f)) {
      return "NaN";
    }
    if (Double.isInfinite(f)) {
      return f > 0 ? "inf" : "-inf";
    }
    if (f == 0.0) {
      // BigDecimal has no negative zero; Go's formatter preserves the sign bit.
      return Double.doubleToRawLongBits(f) != 0 ? "-0" : "0";
    }
    return new java.math.BigDecimal(Double.toString(f)).stripTrailingZeros().toPlainString();
  }

  /**
   * Renders a float using scorium-spec's conformance tagged-value encoding: the fixed tokens for
   * the three non-finite cases.
   */
  public static String formatFloatTagged(double f) {
    if (Double.isNaN(f)) {
      return "nan";
    }
    if (Double.isInfinite(f)) {
      return f > 0 ? "inf" : "-inf";
    }
    return formatFloatPlain(f);
  }

  /**
   * Renders a value the way the CLI's human-readable outline does (strings quoted, everything else
   * in its natural form).
   */
  public static String toDisplayForm(Value v) {
    return switch (v) {
      case Value.IntValue(long n) -> Long.toString(n);
      case Value.FloatValue(double f) -> formatFloatPlain(f);
      case Value.BoolValue(boolean b) -> Boolean.toString(b);
      case Value.NilValue ignored -> "nil";
      case Value.StringValue(String s) -> "\"" + s + "\"";
      case Value.ColorValue color -> colorToHex8(color);
      case Value.DurationValue duration -> durationToString(duration);
      case Value.ListValue(List<Value> items) ->
          items.stream()
              .map(Values::toDisplayForm)
              .reduce((a, b) -> a + ", " + b)
              .map(joined -> "[" + joined + "]")
              .orElse("[]");
    };
  }

  /**
   * Renders a value for {@code $}-interpolation into a bare string -- distinct from {@link
   * #toDisplayForm} (the CLI's human-readable form, which always quotes strings) and from {@link
   * #colorToHex8} (the conformance tagged-value encoding, which always includes alpha):
   * interpolated strings are unquoted, and a fully opaque color omits its alpha digits.
   */
  public static String displayValue(Value v) {
    return switch (v) {
      case Value.IntValue(long n) -> Long.toString(n);
      case Value.FloatValue(double f) -> formatFloatPlain(f);
      case Value.BoolValue(boolean b) -> Boolean.toString(b);
      case Value.NilValue ignored -> "nil";
      case Value.StringValue(String s) -> s;
      case Value.ColorValue(int r, int g, int b, int a) ->
          a != 255 ? "#%02X%02X%02X%02X".formatted(r, g, b, a) : "#%02X%02X%02X".formatted(r, g, b);
      case Value.DurationValue duration -> durationToString(duration);
      case Value.ListValue(List<Value> items) ->
          items.stream()
              .map(Values::displayValue)
              .reduce((a, b) -> a + ", " + b)
              .map(joined -> "[" + joined + "]")
              .orElse("[]");
    };
  }

  /**
   * Describes the first {@code null} found in {@code v} or anywhere inside it (a list item, a
   * string's text, a duration's unit), or returns {@code null} when the value is fully formed.
   * Host-supplied values are checked with this before they reach the evaluator, which never
   * produces nulls itself.
   */
  static String findNull(Value v) {
    return switch (v) {
      case null -> "a null value";
      case Value.StringValue(String s) -> s == null ? "a StringValue with null text" : null;
      case Value.DurationValue(double ignored, DurationUnit unit) ->
          unit == null ? "a DurationValue with a null unit" : null;
      case Value.ListValue(List<Value> items) -> {
        if (items == null) {
          yield "a ListValue with a null item list";
        }
        for (Value item : items) {
          String found = findNull(item);
          if (found != null) {
            yield found + " inside a list";
          }
        }
        yield null;
      }
      default -> null;
    };
  }

  public static Value parseColor(String hexDigits) {
    int r = hexByte(hexDigits, 0);
    int g = hexByte(hexDigits, 2);
    int b = hexByte(hexDigits, 4);
    int a = hexDigits.length() == 8 ? hexByte(hexDigits, 6) : 255;
    return new Value.ColorValue(r, g, b, a);
  }

  private static int hexByte(String s, int at) {
    return Integer.parseInt(s.substring(at, at + 2), 16);
  }

  /** {@code Int} or {@code Float} as a {@code double}, or {@code null} for any other kind. */
  public static Double numberOf(Value v) {
    return switch (v) {
      case Value.IntValue(long n) -> (double) n;
      case Value.FloatValue(double f) -> f;
      default -> null;
    };
  }

  public static double requireNumber(Value v) {
    Double n = numberOf(v);
    if (n == null) {
      throw new EvalException(
          "scorium::eval::type_error", "expected a number, found " + typeName(v));
    }
    return n;
  }

  /**
   * Exact Int/Float ordering (scorium-spec §2): never casts the integer to {@code double} first.
   * Returns {@code null} for an incomparable pair (the float operand is NaN).
   */
  private static Integer compareIntFloat(long i, double f) {
    if (Double.isNaN(f)) {
      return null;
    }
    if (f < I64_MIN_AS_F64) {
      return 1;
    }
    if (f >= I64_MAX_PLUS_ONE_AS_F64) {
      return -1;
    }
    long truncated =
        (long) f; // truncates toward zero, matching Go's math.Trunc for |f| within long range
    if (i == truncated) {
      double fract = f - (double) truncated;
      if (fract > 0) {
        return -1;
      }
      if (fract < 0) {
        return 1;
      }
      return 0;
    }
    return i < truncated ? -1 : 1;
  }

  private enum Order {
    INCOMPARABLE,
    UNORDERED,
    LESS,
    EQUAL,
    GREATER
  }

  private static Order orderFromInt(int n) {
    if (n < 0) {
      return Order.LESS;
    }
    if (n > 0) {
      return Order.GREATER;
    }
    return Order.EQUAL;
  }

  private static Order ordering(Value l, Value r) {
    if (l instanceof Value.IntValue(long li) && r instanceof Value.IntValue(long ri)) {
      return Long.compare(li, ri) < 0 ? Order.LESS : (li == ri ? Order.EQUAL : Order.GREATER);
    }
    if (l instanceof Value.FloatValue(double lf) && r instanceof Value.FloatValue(double rf)) {
      if (Double.isNaN(lf) || Double.isNaN(rf)) {
        return Order.UNORDERED;
      }
      return lf < rf ? Order.LESS : (lf > rf ? Order.GREATER : Order.EQUAL);
    }
    if (l instanceof Value.IntValue(long li) && r instanceof Value.FloatValue(double rf)) {
      Integer res = compareIntFloat(li, rf);
      return res == null ? Order.UNORDERED : orderFromInt(res);
    }
    if (l instanceof Value.FloatValue(double lf) && r instanceof Value.IntValue(long ri)) {
      Integer res = compareIntFloat(ri, lf);
      return res == null ? Order.UNORDERED : orderFromInt(-res);
    }
    if (l instanceof Value.StringValue(String ls) && r instanceof Value.StringValue(String rs)) {
      int c = compareCodePoints(ls, rs);
      return c < 0 ? Order.LESS : (c > 0 ? Order.GREATER : Order.EQUAL);
    }
    return Order.INCOMPARABLE;
  }

  /**
   * Orders strings by Unicode code point (scorium-spec §2), the same order as comparing their UTF-8
   * bytes. {@link String#compareTo} compares UTF-16 units instead, which puts a supplementary
   * character such as {@code 😀} (a surrogate pair, {@code 0xD83D...}) before {@code
   * U+E000..U+FFFF}.
   */
  static int compareCodePoints(String a, String b) {
    int i = 0;
    int j = 0;
    while (i < a.length() && j < b.length()) {
      int ca = a.codePointAt(i);
      int cb = b.codePointAt(j);
      if (ca != cb) {
        return Integer.compare(ca, cb);
      }
      i += Character.charCount(ca);
      j += Character.charCount(cb);
    }
    return Integer.compare(a.length() - i, b.length() - j);
  }

  /**
   * {@code <}/{@code >}/{@code <=}/{@code >=} per scorium-spec §2. Throws {@code
   * scorium::eval::type_error} for an incomparable pair.
   */
  public static boolean compare(BinOp op, Value l, Value r) {
    Order o = ordering(l, r);
    if (o == Order.INCOMPARABLE) {
      throw new EvalException(
          "scorium::eval::type_error", "cannot compare " + typeName(l) + " and " + typeName(r));
    }
    if (o == Order.UNORDERED) {
      return false; // NaN: every ordered comparison is false
    }
    return switch (op) {
      case LT -> o == Order.LESS;
      case GT -> o == Order.GREATER;
      case LTE -> o == Order.LESS || o == Order.EQUAL;
      default -> o == Order.GREATER || o == Order.EQUAL; // GTE
    };
  }

  /**
   * Runtime equality per scorium-spec §2: exact for Int/Float pairs, {@code false} for other
   * mismatched-type pairs (not an error), NaN unequal to itself.
   */
  public static boolean runtimeEquals(Value l, Value r) {
    if (l instanceof Value.IntValue(long li) && r instanceof Value.FloatValue(double rf)) {
      Integer res = compareIntFloat(li, rf);
      return res != null && res == 0;
    }
    if (l instanceof Value.FloatValue(double lf) && r instanceof Value.IntValue(long ri)) {
      Integer res = compareIntFloat(ri, lf);
      return res != null && res == 0;
    }
    if (l instanceof Value.IntValue(long li) && r instanceof Value.IntValue(long ri)) {
      return li == ri;
    }
    if (l instanceof Value.FloatValue(double lf) && r instanceof Value.FloatValue(double rf)) {
      return lf == rf;
    }
    if (l instanceof Value.BoolValue(boolean lb) && r instanceof Value.BoolValue(boolean rb)) {
      return lb == rb;
    }
    if (l instanceof Value.NilValue && r instanceof Value.NilValue) {
      return true;
    }
    if (l instanceof Value.StringValue(String ls) && r instanceof Value.StringValue(String rs)) {
      return ls.equals(rs);
    }
    if (l instanceof Value.ColorValue(int lr, int lg, int lb2, int la)
        && r instanceof Value.ColorValue(int rr, int rg, int rb, int ra)) {
      return lr == rr && lg == rg && lb2 == rb && la == ra;
    }
    if (l instanceof Value.DurationValue(double la2, DurationUnit lu)
        && r instanceof Value.DurationValue(double ra2, DurationUnit ru)) {
      return la2 == ra2 && lu == ru;
    }
    if (l instanceof Value.ListValue(List<Value> li)
        && r instanceof Value.ListValue(List<Value> ri)) {
      if (li.size() != ri.size()) {
        return false;
      }
      for (int i = 0; i < li.size(); i++) {
        if (!runtimeEquals(li.get(i), ri.get(i))) {
          return false;
        }
      }
      return true;
    }
    return false;
  }

  private static long int64EuclidMod(long a, long b) {
    long r = a % b;
    if (r < 0) {
      r += (b < 0) ? -b : b;
    }
    return r;
  }

  private static double float64EuclidMod(double a, double b) {
    double r = a % b;
    if (r < 0) {
      r += Math.abs(b);
    }
    return r;
  }

  private static EvalException arithmeticOverflow() {
    return new EvalException(
        "scorium::eval::arithmetic_overflow",
        "integer arithmetic overflowed the 64-bit signed range");
  }

  private static EvalException divisionByZero() {
    return new EvalException("scorium::eval::division_by_zero", "division by zero");
  }

  /**
   * {@code +}/{@code -}/{@code *}/{@code /}/{@code %} per scorium-spec §2, Int-checked-overflow and
   * Int/Float-mixing rules included.
   */
  public static Value arith(BinOp op, Value l, Value r) {
    if (l instanceof Value.IntValue(long li) && r instanceof Value.IntValue(long ri)) {
      switch (op) {
        case ADD:
          try {
            return new Value.IntValue(Math.addExact(li, ri));
          } catch (ArithmeticException e) {
            throw arithmeticOverflow();
          }
        case SUB:
          try {
            return new Value.IntValue(Math.subtractExact(li, ri));
          } catch (ArithmeticException e) {
            throw arithmeticOverflow();
          }
        case MUL:
          try {
            return new Value.IntValue(Math.multiplyExact(li, ri));
          } catch (ArithmeticException e) {
            throw arithmeticOverflow();
          }
        case MOD:
          if (ri == 0) {
            throw divisionByZero();
          }
          if (ri == -1) {
            // mirrors scorium-rust: avoids the Long.MIN_VALUE / -1 overflow case
            return new Value.IntValue(0);
          }
          return new Value.IntValue(int64EuclidMod(li, ri));
        case DIV:
          if (ri == 0) {
            throw divisionByZero();
          }
          return new Value.FloatValue((double) li / (double) ri);
        default:
          break;
      }
    }
    Double ln = numberOf(l);
    Double rn = numberOf(r);
    if (ln != null && rn != null) {
      switch (op) {
        case ADD:
          return new Value.FloatValue(ln + rn);
        case SUB:
          return new Value.FloatValue(ln - rn);
        case MUL:
          return new Value.FloatValue(ln * rn);
        case DIV:
          if (rn == 0) {
            throw divisionByZero();
          }
          return new Value.FloatValue(ln / rn);
        case MOD:
          if (rn == 0) {
            throw divisionByZero();
          }
          return new Value.FloatValue(float64EuclidMod(ln, rn));
        default:
          break;
      }
    }
    throw new EvalException(
        "scorium::eval::type_error",
        "cannot apply arithmetic to " + typeName(l) + " and " + typeName(r));
  }
}
