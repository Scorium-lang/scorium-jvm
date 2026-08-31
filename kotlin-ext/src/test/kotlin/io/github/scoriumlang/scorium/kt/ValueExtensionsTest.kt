package io.github.scoriumlang.scorium.kt

import io.github.scoriumlang.scorium.Value
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ValueExtensionsTest {
    @Test
    fun asIntOrNullMatchesOnlyIntValue() {
        assertEquals(8080L, Value.IntValue(8080).asIntOrNull())
        assertNull(Value.StringValue("nope").asIntOrNull())
    }

    @Test
    fun asStringOrNullMatchesOnlyStringValue() {
        assertEquals("web", Value.StringValue("web").asStringOrNull())
        assertNull(Value.IntValue(1).asStringOrNull())
    }

    @Test
    fun asListOrNullReturnsTheUnderlyingItems() {
        val items = listOf<Value>(Value.IntValue(1), Value.IntValue(2))
        assertEquals(items, Value.ListValue(items).asListOrNull())
    }

    @Test
    fun asDurationOrNullPairsAmountAndUnit() {
        val duration = Value.DurationValue(1.5, io.github.scoriumlang.scorium.DurationUnit.S)
        assertEquals(1.5 to io.github.scoriumlang.scorium.DurationUnit.S, duration.asDurationOrNull())
    }

    @Test
    fun isNilOnlyTrueForNilValue() {
        assertTrue(Value.NilValue().isNil)
        assertTrue(!Value.BoolValue(false).isNil)
    }
}
