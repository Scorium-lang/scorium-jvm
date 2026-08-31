package io.github.scoriumlang.scorium.kt

import io.github.scoriumlang.scorium.DurationUnit
import io.github.scoriumlang.scorium.Value

/**
 * Kotlin-idiomatic unwrapping for [Value], as an alternative to a Java-style `when`/`instanceof`
 * pattern match. Each accessor delegates straight to the sealed interface's own variant -- no new
 * coercion or widening logic lives here.
 */
fun Value.asIntOrNull(): Long? = (this as? Value.IntValue)?.value()

fun Value.asFloatOrNull(): Double? = (this as? Value.FloatValue)?.value()

fun Value.asBooleanOrNull(): Boolean? = (this as? Value.BoolValue)?.value()

fun Value.asStringOrNull(): String? = (this as? Value.StringValue)?.value()

fun Value.asListOrNull(): List<Value>? = (this as? Value.ListValue)?.items()

fun Value.asColorOrNull(): Value.ColorValue? = this as? Value.ColorValue

fun Value.asDurationOrNull(): Pair<Double, DurationUnit>? = (this as? Value.DurationValue)?.let { it.amount() to it.unit() }

val Value.isNil: Boolean
    get() = this is Value.NilValue
