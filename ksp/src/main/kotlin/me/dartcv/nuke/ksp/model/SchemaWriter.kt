package me.dartcv.nuke.ksp.model

/** Builds JSON Schemas (2020-12) as maps and writes them as compact text; the order of keys is kept. */
object SchemaWriter {
    /** [fields] are the names, their schemas and whether they may be left out; [tag] is a variant's value of "type". */
    fun objectSchema(fields: List<Triple<String, Map<String, Any>, Boolean>>, tag: String? = null): Map<String, Any> {
        val type = if (tag == null) emptyList() else listOf(Triple("type", mapOf("const" to tag), false))
        val all = type + fields
        return linkedMapOf(
            "type" to "object",
            "properties" to all.associate { it.first to it.second },
            "required" to all.filterNot { it.third }.map { it.first },
            "additionalProperties" to false,
        )
    }

    fun nullable(schema: Map<String, Any>): Map<String, Any> {
        val type = schema["type"]
        val simple = type is String && type != "object" && "enum" !in schema
        return if (simple) schema + ("type" to listOf(type, "null")) else mapOf("anyOf" to listOf(schema, mapOf("type" to "null")))
    }

    fun write(value: Any): String = when (value) {
        is Map<*, *> -> value.entries.joinToString(",", "{", "}") { (k, v) -> "${quote(k as String)}:${write(v!!)}" }
        is List<*> -> value.joinToString(",", "[", "]") { write(it!!) }
        is String -> quote(value)
        else -> value.toString()
    }

    private fun quote(s: String): String = buildString {
        append('"')
        for (c in s) when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c == '\n' -> append("\\n")
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }
}
