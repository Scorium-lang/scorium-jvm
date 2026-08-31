package io.github.scoriumlang.scorium;

/**
 * Statement-execution control flow: either falls through normally, or is unwinding a {@code
 * return}.
 */
sealed interface Flow {

  Flow NORMAL = new Normal();

  record Normal() implements Flow {}

  record Return(Value value, SourceSpan span) implements Flow {}
}
