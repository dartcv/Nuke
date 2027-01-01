package checks

/** Source of :i18n's StringTable: names to R.string ids, so R8 keeps strings that are only looked up by name (docs/03 section 3). */
object StringTableSource {
    fun kotlin(keys: List<String>): String {
        val sorted = keys.distinct().sorted()
        return buildString {
            append("// Generated from i18n/src/main/res/values.\n")
            append("package me.dartcv.nuke.i18n\n\n")
            append("object StringTable {\n")
            append("    /** Every string key, sorted. */\n")
            append("    val keys: Array<String> = arrayOf(${sorted.joinToString(", ") { "\"$it\"" }})\n\n")
            append("    /** The resource ids, in the order of [keys]. */\n")
            append("    val ids: IntArray = intArrayOf(${sorted.joinToString(", ") { "R.string.$it" }})\n\n")
            append("    /** The id of [key], or 0. */\n")
            append("    fun id(key: String): Int = keys.binarySearch(key).let { if (it >= 0) ids[it] else 0 }\n")
            append("}\n")
        }
    }
}
