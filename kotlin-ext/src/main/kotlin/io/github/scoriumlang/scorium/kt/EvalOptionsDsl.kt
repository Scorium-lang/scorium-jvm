package io.github.scoriumlang.scorium.kt

import io.github.scoriumlang.scorium.EvalOptions
import io.github.scoriumlang.scorium.HostFunction
import io.github.scoriumlang.scorium.IncludePolicy
import io.github.scoriumlang.scorium.IncludeResolver
import io.github.scoriumlang.scorium.SandboxOptions
import io.github.scoriumlang.scorium.Value

/**
 * Named-default-argument sugar over [EvalOptions.Builder] -- the plain builder is already usable
 * from Kotlin as-is; this just reads more like the rest of the language's own idiom.
 */
fun evalOptions(block: EvalOptionsDsl.() -> Unit = {}): EvalOptions {
    val builder = EvalOptions.builder()
    EvalOptionsDsl(builder).block()
    return builder.build()
}

class EvalOptionsDsl internal constructor(
    private val builder: EvalOptions.Builder,
) {
    var baseDir: String? = null
        set(value) {
            field = value
            builder.baseDir(value)
        }

    var includePolicy: IncludePolicy = IncludePolicy.DEFAULT
        set(value) {
            field = value
            builder.includePolicy(value)
        }

    var includeResolver: IncludeResolver? = null
        set(value) {
            field = value
            builder.includeResolver(value)
        }

    var sandbox: SandboxOptions = SandboxOptions.DEFAULT
        set(value) {
            field = value
            builder.sandbox(value)
        }

    fun hostFunction(
        name: String,
        function: HostFunction,
    ) {
        builder.hostFunction(name, function)
    }

    fun hostValue(
        name: String,
        value: Value,
    ) {
        builder.hostValue(name, value)
    }
}
