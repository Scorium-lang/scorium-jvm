package io.github.scoriumlang.scorium.kt

import io.github.scoriumlang.scorium.Value
import io.github.scoriumlang.scorium.schema.CustomType
import io.github.scoriumlang.scorium.schema.DuplicateKeyPolicy
import io.github.scoriumlang.scorium.schema.HeaderValidator
import io.github.scoriumlang.scorium.schema.ListType
import io.github.scoriumlang.scorium.schema.NodeSchema
import io.github.scoriumlang.scorium.schema.NodeSchemaBuilder
import io.github.scoriumlang.scorium.schema.Schema
import io.github.scoriumlang.scorium.schema.SchemaBuilder
import io.github.scoriumlang.scorium.schema.ValueType

/** Lambda-with-receiver DSL over [Schema.builder]/[NodeSchema.builder] -- no validation logic of its own. */
fun schema(block: SchemaDsl.() -> Unit): Schema {
    val builder = Schema.builder()
    SchemaDsl(builder).block()
    return builder.build()
}

/** [ListType.of]'s Kotlin-DSL spelling. */
fun list(items: ValueType): ValueType = ListType.of(items)

fun custom(
    name: String,
    validate: (Value) -> CustomType.Result,
): ValueType = CustomType.of(name) { v -> validate(v) }

class SchemaDsl internal constructor(
    private val builder: SchemaBuilder,
) {
    var allowUnknownNodes: Boolean = false
        set(value) {
            field = value
            builder.allowUnknownNodes(value)
        }

    fun key(
        name: String,
        type: ValueType,
    ) {
        builder.key(name, type)
    }

    fun requiredKey(
        name: String,
        type: ValueType,
    ) {
        builder.requiredKey(name, type)
    }

    fun node(
        name: String,
        block: NodeSchemaDsl.() -> Unit,
    ) {
        val nodeBuilder = NodeSchema.builder()
        NodeSchemaDsl(nodeBuilder).block()
        builder.node(name, nodeBuilder.build())
    }
}

class NodeSchemaDsl internal constructor(
    private val builder: NodeSchemaBuilder,
) {
    var allowUnknownKeys: Boolean = false
        set(value) {
            field = value
            builder.allowUnknownKeys(value)
        }

    var duplicateKeyPolicy: DuplicateKeyPolicy = DuplicateKeyPolicy.ERROR
        set(value) {
            field = value
            builder.duplicateKeyPolicy(value)
        }

    fun key(
        name: String,
        type: ValueType,
    ) {
        builder.key(name, type)
    }

    fun requiredKey(
        name: String,
        type: ValueType,
    ) {
        builder.requiredKey(name, type)
    }

    fun node(
        name: String,
        block: NodeSchemaDsl.() -> Unit,
    ) {
        val childBuilder = NodeSchema.builder()
        NodeSchemaDsl(childBuilder).block()
        builder.node(name, childBuilder.build())
    }

    fun header(validator: HeaderValidator) {
        builder.header(validator)
    }
}
