package io.github.scoriumlang.scorium.kt

import io.github.scoriumlang.scorium.schema.BuiltinType
import io.github.scoriumlang.scorium.schema.CustomType
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SchemaDslTest {
    private val portSchema =
        schema {
            node("server") {
                requiredKey("port", BuiltinType.INTEGER)
                key("tags", list(BuiltinType.STRING))
            }
        }

    @Test
    fun validSourcePassesAndInvalidSourceFails() {
        val ok = "server {\n    port = 8080\n    tags = [\"a\", \"b\"]\n}\n".parseScorium().evaluate()
        assertTrue(portSchema.validate(ok).isValid)

        val missingPort = "server {\n}\n".parseScorium().evaluate()
        assertFalse(portSchema.validate(missingPort).isValid)
    }

    @Test
    fun customTypeRunsHostDefinedValidation() {
        val portType =
            custom("port") { value ->
                val port = value.asIntOrNull()
                if (port != null && port in 1..65535) {
                    CustomType.Result.OK
                } else {
                    CustomType.Result.reject("must be between 1 and 65535")
                }
            }
        val withCustomType =
            schema {
                requiredKey("port", portType)
            }

        assertTrue(withCustomType.validate("port = 8080\n".parseScorium().evaluate()).isValid)
        assertFalse(withCustomType.validate("port = 99999\n".parseScorium().evaluate()).isValid)
    }
}
