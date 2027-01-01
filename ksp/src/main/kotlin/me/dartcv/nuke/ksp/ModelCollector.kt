package me.dartcv.nuke.ksp

import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.symbol.ClassKind
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSDeclaration
import com.google.devtools.ksp.symbol.KSFile
import com.google.devtools.ksp.symbol.KSNode
import com.google.devtools.ksp.symbol.KSPropertyDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.google.devtools.ksp.symbol.KSValueParameter
import com.google.devtools.ksp.symbol.Modifier
import me.dartcv.nuke.ksp.model.CodecModel
import me.dartcv.nuke.ksp.model.DataModel
import me.dartcv.nuke.ksp.model.FieldModel
import me.dartcv.nuke.ksp.model.Names
import me.dartcv.nuke.ksp.model.SchemaWriter
import me.dartcv.nuke.ksp.model.SealedModel
import java.util.regex.PatternSyntaxException

/** Turns @Model classes into codec descriptions with their schemas (docs/05 section 2) and reports the wrong ones. */
class ModelCollector(private val logger: KSPLogger) {
    /** A schema, and the expression of the codec that enforces it. */
    data class Type(val codec: String, val schema: Map<String, Any>)

    private class Found(val model: CodecModel, val type: Type)

    private val found = LinkedHashMap<String, Found?>()
    private val open = ArrayList<String>()

    val files = LinkedHashSet<KSFile>()

    /** Every model so far, each after those it uses. */
    val models: List<CodecModel> get() = found.values.mapNotNull { it?.model }

    /** Null when [type] is wrong, which has been reported. */
    fun model(type: KSClassDeclaration): Type? = found(type)?.type

    private fun found(type: KSClassDeclaration): Found? {
        val name = type.fullName
        val tag = variantName(type)
        if (name in found) return found[name]
        if (name in open) {
            logger.error("Model cycle: ${(open.dropWhile { it != name } + name).joinToString(" -> ")}", type)
            return null
        }
        open += name
        val result = when {
            generateSequence<KSDeclaration>(type) { it.parentDeclaration }.any { it.isHidden() } ||
                type.typeParameters.isNotEmpty() -> fail("$name: must not be generic, private or protected", type)
            Modifier.DATA in type.modifiers && type.classKind == ClassKind.CLASS -> data(type, tag)
            tag != null -> fail("$name: a variant must be a data class", type)
            Modifier.SEALED in type.modifiers && type.classKind == ClassKind.INTERFACE -> sealed(type)
            else -> fail("$name: a @Model must be a data class or a sealed interface", type)
        }
        open -= name
        val twin = result?.let { r -> models.firstOrNull { it.codecName == r.model.codecName } }
        if (twin != null) fail("Models ${listOf(twin.className, name).sorted().joinToString(" and ")} need different names", type)
        type.containingFile?.let(files::add)
        found[name] = result
        return result
    }

    private fun data(type: KSClassDeclaration, tag: String?): Found? {
        val name = type.fullName
        val fields = type.primaryConstructor!!.parameters.map { p ->
            val field = p.name!!.asString()
            if (tag != null && field == "type") fail("$name.type: a variant's field cannot be named type", p) else field(p, "$name.$field", type)
        }
        if (fields.any { it == null }) return null
        val known = fields.filterNotNull()
        // The decoder has one constructor call for each combination of missing fields.
        if (known.count { it.first.hasDefault } > 4) return fail("$name: at most 4 properties may have defaults", type)
        val schema = SchemaWriter.objectSchema(known.map { (f, t) -> Triple(f.name, t.schema, f.hasDefault || f.isNullable) }, tag)
        return found(DataModel(name, codecName(type), tag, known.map { it.first }), schema)
    }

    private fun field(p: KSValueParameter, name: String, owner: KSClassDeclaration): Pair<FieldModel, Type>? {
        val property = owner.declarations.firstOrNull { it.simpleName.asString() == p.name!!.asString() && it is KSPropertyDeclaration }
        if (property?.isHidden() != false) return fail("$name: must not be private or protected", p)
        val resolved = expandAliases(p.type.resolve())
        val plain = type(resolved.makeNotNullable(), name, p) ?: return null
        val checked = rules(p, plain, name, resolved) ?: return null
        val full = if (resolved.isMarkedNullable) nullable(checked) else checked
        val doc = p.arguments("Doc", Names.CAPABILITY_PACKAGE)?.get("text") as String?
        val type = if (doc == null) full else full.copy(schema = full.schema + ("description" to doc))
        return FieldModel(p.name!!.asString(), type.codec, resolved.isMarkedNullable, p.hasDefault) to type
    }

    private fun type(type: KSType, name: String, at: KSNode): Type? {
        val declaration = type.declaration as? KSClassDeclaration
        val arguments = type.arguments.map { a -> a.type?.resolve()?.let(::expandAliases) }
        return when (val qualified = declaration?.fullName) {
            "kotlin.Boolean" -> Type("Codecs.BOOLEAN", mapOf("type" to "boolean"))
            "kotlin.Int" -> Type("Codecs.INT", mapOf("type" to "integer", "minimum" to Int.MIN_VALUE, "maximum" to Int.MAX_VALUE))
            "kotlin.Long" -> Type("Codecs.LONG", mapOf("type" to "integer"))
            "kotlin.Double" -> Type("Codecs.DOUBLE", mapOf("type" to "number"))
            "kotlin.String" -> Type("Codecs.STRING", mapOf("type" to "string"))
            "kotlin.ByteArray" -> Type("Codecs.BYTES", mapOf("type" to "string", "contentEncoding" to "base64"))
            "org.json.JSONObject" -> Type("Codecs.OBJECT", mapOf("type" to "object"))
            "kotlin.collections.List" -> item(arguments[0], name, at)?.let { Type("Codecs.list(${it.codec})", mapOf("type" to "array", "items" to it.schema)) }
            "kotlin.collections.Map" ->
                if (arguments[0]?.declaration?.fullName != "kotlin.String" || arguments[0]!!.isMarkedNullable) {
                    fail("$name: a map's keys must be String", at)
                } else {
                    item(arguments[1], name, at)?.let { Type("Codecs.map(${it.codec})", mapOf("type" to "object", "additionalProperties" to it.schema)) }
                }
            else -> when {
                declaration == null -> fail("$name: type $type is not supported", at)
                declaration.classKind == ClassKind.ENUM_CLASS && !declaration.isHidden() -> {
                    val values = declaration.declarations.filterIsInstance<KSClassDeclaration>().filter { it.classKind == ClassKind.ENUM_ENTRY }
                    declaration.containingFile?.let(files::add)
                    Type("Codecs.enum(${ModuleOutput.path(qualified!!)}.entries)", mapOf("type" to "string", "enum" to values.map { it.simpleName.asString() }.toList()))
                }
                declaration.arguments("Model", Names.CAPABILITY_PACKAGE) != null -> model(declaration)
                else -> fail("$name: type ${declaration.simpleName.asString()} is not supported", at)
            }
        }
    }

    private fun item(type: KSType?, name: String, at: KSNode): Type? {
        if (type == null) return fail("$name: star projections are not supported", at)
        val plain = type(type.makeNotNullable(), name, at) ?: return null
        return if (type.isMarkedNullable) nullable(plain) else plain
    }

    private fun nullable(type: Type) = Type("Codecs.nullable(${type.codec})", SchemaWriter.nullable(type.schema))

    /** Applies @Size, @Range and @Pattern. */
    private fun rules(p: KSValueParameter, plain: Type, name: String, type: KSType): Type? {
        val simpleName = type.declaration.simpleName.asString()
        var result = plain
        p.arguments("Size", Names.CAPABILITY_PACKAGE)?.let { a ->
            val (low, high) = when (type.declaration.fullName) {
                "kotlin.String" -> "minLength" to "maxLength"
                "kotlin.collections.List" -> "minItems" to "maxItems"
                "kotlin.collections.Map" -> "minProperties" to "maxProperties"
                else -> return fail("$name: @Size does not apply to $simpleName", p)
            }
            val min = a["min"] as Int
            val max = a["max"] as Int
            if (min < 0 || min > max) return fail("$name: @Size needs 0 <= min <= max", p)
            val bounds = listOfNotNull((low to min).takeIf { min > 0 }, (high to max).takeIf { max < Int.MAX_VALUE })
            result = Type("Codecs.size(${result.codec}, $min, $max)", result.schema + bounds)
        }
        p.arguments("Range", Names.CAPABILITY_PACKAGE)?.let { a ->
            if (type.declaration.fullName !in listOf("kotlin.Int", "kotlin.Long")) return fail("$name: @Range does not apply to $simpleName", p)
            val min = a["min"] as Long
            val max = a["max"] as Long
            if (min > max) return fail("$name: @Range needs min <= max", p)
            val bounds = listOfNotNull(("minimum" to min).takeIf { min > Long.MIN_VALUE }, ("maximum" to max).takeIf { max < Long.MAX_VALUE })
            result = Type("Codecs.range(${result.codec}, ${long(min)}, ${long(max)})", result.schema + bounds)
        }
        p.arguments("Pattern", Names.CAPABILITY_PACKAGE)?.let { a ->
            if (type.declaration.fullName != "kotlin.String") return fail("$name: @Pattern does not apply to $simpleName", p)
            val regex = a["regex"] as String
            try {
                Regex(regex)
            } catch (_: PatternSyntaxException) {
                return fail("$name: @Pattern is not a regular expression", p)
            }
            result = Type("Codecs.pattern(${result.codec}, ${ModuleOutput.literal(regex)})", result.schema + ("pattern" to regex))
        }
        return result
    }

    private fun sealed(type: KSClassDeclaration): Found? {
        val name = type.fullName
        val variants = type.getSealedSubclasses().sortedBy { it.fullName }.toList().map { v ->
            val tag = variantName(v)
            if (tag == null) fail("${v.fullName}: needs @Variant", v) else found(v)?.let { tag to it }
        }
        if (variants.isEmpty()) return fail("$name: has no variants", type)
        if (variants.any { it == null }) return null
        val known = variants.filterNotNull().sortedBy { it.first }
        val same = known.groupBy({ it.first }, { it.second.model.className }).entries.firstOrNull { it.value.size > 1 }
        if (same != null) return fail("$name: variant \"${same.key}\" is used by ${same.value.joinToString(", ")}", type)
        return found(SealedModel(name, codecName(type), known.map { it.first to it.second.model }), mapOf("oneOf" to known.map { it.second.type.schema }))
    }

    private fun found(model: CodecModel, schema: Map<String, Any>) = Found(model, Type("GeneratedCodecs.${model.codecName}", schema + MARKS[model.className]?.let { mapOf(it to true) }.orEmpty()))

    private fun variantName(type: KSClassDeclaration): String? = type.arguments("Variant", Names.CAPABILITY_PACKAGE)?.get("name") as String?

    private fun codecName(type: KSClassDeclaration): String = type.fullName.removePrefix("${type.packageName.asString()}.").replace('.', '_')

    /** Long.MIN_VALUE has no literal. */
    private fun long(value: Long): String = if (value == Long.MIN_VALUE) "Long.MIN_VALUE" else "${value}L"

    private fun fail(message: String, at: KSNode): Nothing? {
        logger.error(message, at)
        return null
    }

    private companion object {
        /** Keywords that tell the MCP server which values name a conversation or quote people (docs/09 section 5). */
        val MARKS = mapOf(
            "${Names.CAPABILITY_PACKAGE}.model.Peer" to "x-peer",
            "${Names.CAPABILITY_PACKAGE}.model.Element" to "x-message-content",
        )
    }
}
