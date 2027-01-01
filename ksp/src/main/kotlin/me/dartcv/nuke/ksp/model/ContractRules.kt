package me.dartcv.nuke.ksp.model

/** One property of a model; [codec] is the Kotlin expression of its codec. */
data class FieldModel(val name: String, val codec: String, val isNullable: Boolean, val hasDefault: Boolean)

/** A class that gets a codec named [codecName] in GeneratedCodecs. */
sealed interface CodecModel {
    val className: String
    val codecName: String
}

/** [tag] is the variant's name if it is one. */
data class DataModel(override val className: String, override val codecName: String, val tag: String?, val fields: List<FieldModel>) : CodecModel

/** [variants] are the tags with the variants' models. */
data class SealedModel(override val className: String, override val codecName: String, val variants: List<Pair<String, CodecModel>>) : CodecModel

/** A codec's expression with the schema of what it reads. */
data class Payload(val codec: String, val schema: String)

/** A capability, or an event if [response] is null; the event's payload is [request]. */
data class ContractModel(
    val id: String,
    val className: String,
    val risk: String,
    val audience: String,
    val summary: String,
    val timeoutMs: Long,
    val request: Payload,
    val response: Payload?,
) {
    val isEvent: Boolean get() = response == null
}

object ContractRules {
    private val ID = Regex("""^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$""")

    fun isValidId(id: String): Boolean = ID.matches(id)

    /** Ids share one namespace, and MCP tool names and string keys turn dots into underscores. */
    fun conflicts(contracts: List<ContractModel>): List<String> =
        contracts.groupBy { it.id.replace('.', '_') }.toSortedMap().values.filter { it.size > 1 }.map { same ->
            val sorted = same.sortedWith(compareBy({ it.id }, { it.className }))
            "Contract ids ${sorted.joinToString(", ") { "\"${it.id}\"" }} are the same or differ only in dots and underscores: " +
                sorted.joinToString(", ") { it.className }
        }

    /** The string keys derived from a contract; events have none. */
    fun strings(contract: ContractModel): List<String> =
        if (contract.isEvent) emptyList() else contract.id.replace('.', '_').let { listOf("cap_${it}_title", "cap_${it}_desc") }
}
