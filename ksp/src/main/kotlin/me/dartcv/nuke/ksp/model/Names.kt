package me.dartcv.nuke.ksp.model

/** Package names, generated names and derived string keys (docs/02 sections 3-4, docs/03 section 4). */
object Names {
    const val ANNOTATION_PACKAGE = "me.dartcv.nuke.runtime.annotation"
    const val API_PACKAGE = "me.dartcv.nuke.feature.api"
    const val QUERY_PACKAGE = "me.dartcv.nuke.query"
    const val CAPABILITY_PACKAGE = "me.dartcv.nuke.capability"
    const val INDEX_PACKAGE = "me.dartcv.nuke.generated.index"
    private const val GENERATED_PACKAGE = "me.dartcv.nuke.generated"

    private val ID = Regex("""^[a-z][a-z0-9_]*\.[a-z][a-z0-9_]*$""")
    private val LOWER_THEN_UPPER = Regex("([a-z0-9])([A-Z])")
    private val ACRONYM_THEN_WORD = Regex("([A-Z]+)([A-Z][a-z])")

    /** A property name in lower snake case: autoReadMode -> auto_read_mode, maxURLCount -> max_url_count. */
    fun optionKey(property: String): String =
        ACRONYM_THEN_WORD.replace(LOWER_THEN_UPPER.replace(property, "$1_$2"), "$1_$2").lowercase()

    fun isValidId(id: String): Boolean = ID.matches(id)

    fun featureKeys(id: String): List<String> = keyBase(id).let { listOf("feature_${it}_title", "feature_${it}_desc") }

    fun optionKeys(id: String, key: String, values: List<String>): List<String> {
        val base = "option_${keyBase(id)}_$key"
        return listOf("${base}_title", "${base}_desc") + values.map { "${base}_${it.lowercase()}" }
    }

    fun categoryKey(category: String): String = "category_${category.lowercase()}"

    fun modulePackage(module: String): String = "$GENERATED_PACKAGE.$module"

    fun indexName(module: String): String =
        module.split('.').joinToString("") { part -> part.replaceFirstChar { it.uppercase() } } + "Index"

    private fun keyBase(id: String): String = id.replace('.', '_')
}
