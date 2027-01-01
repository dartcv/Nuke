package me.dartcv.nuke.ksp

import me.dartcv.nuke.ksp.ModuleOutput.literal
import me.dartcv.nuke.ksp.ModuleOutput.path
import me.dartcv.nuke.ksp.model.CodecModel
import me.dartcv.nuke.ksp.model.ContractModel
import me.dartcv.nuke.ksp.model.DataModel
import me.dartcv.nuke.ksp.model.Names
import me.dartcv.nuke.ksp.model.SealedModel

/** Text of a module's codecs and contract registry. */
object ContractOutput {
    const val CODECS = "GeneratedCodecs"
    const val REGISTRY = "GeneratedContracts"

    /** [models] must list a model after those it uses, since each codec is created with the object. */
    fun codecs(module: String, models: List<CodecModel>): String = buildString {
        append(ModuleOutput.HEADER)
        append("package ${Names.modulePackage(module)}\n\n")
        listOf("Codec", "Codecs", "DecodeException", "ObjectReader").forEach { append("import ${Names.CAPABILITY_PACKAGE}.codec.$it\n") }
        append("import org.json.JSONObject\n\n")
        append("internal object $CODECS {\n")
        append(models.joinToString("\n") { if (it is DataModel) data(it) else sealed(it as SealedModel) })
        append("}\n")
    }

    private fun data(m: DataModel): String = buildString {
        val type = path(m.className)
        append("    val ${m.codecName}: Codec<$type> = object : Codec<$type> {\n")
        if (m.tag != null) append("        private val tag = Codecs.constant(${literal(m.tag)})\n")
        m.fields.forEachIndexed { i, f -> append("        private val f$i = ${f.codec}\n") }
        append("        private val names = setOf<String>(${(listOfNotNull(m.tag?.let { "type" }) + m.fields.map { it.name }).joinToString(", ", transform = ::literal)})\n\n")
        append("        override fun encode(value: $type): Any = JSONObject()\n")
        if (m.tag != null) append("            .put(\"type\", ${literal(m.tag)})\n")
        m.fields.forEachIndexed { i, f -> append("            .put(${literal(f.name)}, f$i.encode(value.${path(f.name)}))\n") }
        append("\n        override fun decode(json: Any?, path: String): $type {\n")
        append("            val r = ObjectReader(json, path, names)\n")
        if (m.tag != null) append("            r.required(\"type\", tag)\n")
        val defaults = m.fields.withIndex().filter { it.value.hasDefault }
        // The constructor sees all values at once, so that its checks and defaults that use other properties hold.
        fun create(present: Int): String = m.fields.withIndex().filter { f -> defaults.indexOf(f).let { it < 0 || present shr it and 1 == 1 } }
            .joinToString(", ", "$type(", ")") { (i, f) ->
                val read = if (f.isNullable && !f.hasDefault) "optional" else "required"
                "${path(f.name)} = r.$read(${literal(f.name)}, f$i)"
            }
        if (defaults.isEmpty()) {
            append("            return ObjectReader.build(path) { ${create(0)} }\n")
        } else {
            append("            return ObjectReader.build(path) {\n")
            append("                when (${defaults.withIndex().joinToString(" or ") { (bit, f) -> "(if (r.has(${literal(f.value.name)})) ${1 shl bit} else 0)" }}) {\n")
            val all = (1 shl defaults.size) - 1
            for (present in 0..all) append("                    ${if (present == all) "else" else "$present"} -> ${create(present)}\n")
            append("                }\n            }\n")
        }
        append("        }\n    }\n")
    }

    private fun sealed(m: SealedModel): String = buildString {
        val type = path(m.className)
        append("    val ${m.codecName}: Codec<$type> = object : Codec<$type> {\n")
        append("        override fun encode(value: $type): Any = when (value) {\n")
        m.variants.forEach { (_, v) -> append("            is ${path(v.className)} -> $CODECS.${v.codecName}.encode(value)\n") }
        append("        }\n\n")
        append("        override fun decode(json: Any?, path: String): $type = when (ObjectReader.tag(json, path)) {\n")
        m.variants.forEach { (tag, v) -> append("            ${literal(tag)} -> $CODECS.${v.codecName}.decode(json, path)\n") }
        val tags = literal("expected one of ${m.variants.joinToString(", ") { it.first }}")
        append("            else -> throw DecodeException(\"\$path.type\", $tags)\n")
        append("        }\n    }\n")
    }

    /** [contracts] arrive sorted by id. */
    fun registry(module: String, contracts: List<ContractModel>): String = buildString {
        append(ModuleOutput.HEADER)
        append("package ${Names.modulePackage(module)}\n\n")
        listOf("Audience", "Contract", "EventContract", "Risk", "codec.Codecs").forEach { append("import ${Names.CAPABILITY_PACKAGE}.$it\n") }
        val (events, capabilities) = contracts.partition { it.isEvent }
        append("\nobject $REGISTRY {\n    val capabilities: List<Contract<*, *>> = listOf(\n")
        for (c in capabilities) {
            append("        Contract(${path(c.className)}, ${literal(c.id)}, Risk.${c.risk}, Audience.${c.audience}, ${literal(c.summary)}, ${c.timeoutMs}L, ")
            append("${c.request.codec}, ${c.response!!.codec}, ${literal(c.request.schema)}, ${literal(c.response.schema)}),\n")
        }
        append("    )\n\n    val events: List<EventContract<*>> = listOf(\n")
        for (e in events) {
            append("        EventContract(${path(e.className)}, ${literal(e.id)}, Risk.${e.risk}, ${literal(e.summary)}, ${e.request.codec}, ${literal(e.request.schema)}),\n")
        }
        append("    )\n}\n")
    }
}
