package io.github.scoriumlang.scorium.kt

import io.github.scoriumlang.scorium.Entry
import io.github.scoriumlang.scorium.Value
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EvalOptionsDslTest {
    @Test
    fun hostValueRegisteredViaTheDslIsVisibleToExpressions() {
        val options =
            evalOptions {
                hostValue("environment", Value.StringValue("production"))
            }
        val entries = "known = environment\n".parseScorium().evaluate(options)
        val leaf = entries.single() as Entry.LeafEntry
        assertEquals(Value.StringValue("production"), leaf.value())
    }

    @Test
    fun hostFunctionRegisteredViaTheDslIsCallable() {
        val options =
            evalOptions {
                hostFunction("shout") { args -> Value.StringValue(args[0].asStringOrNull()!!.uppercase()) }
            }
        val entries = "shout(\"hi\")\n".parseScorium().evaluate(options)
        val call = entries.single() as Entry.HostCallEntry
        assertEquals(Value.StringValue("HI"), call.result())
    }
}
