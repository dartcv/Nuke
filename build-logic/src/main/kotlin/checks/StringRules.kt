package checks

/** [positional] holds specs such as "1$s"; [unpositioned] holds whole placeholders such as "%d". */
data class Placeholders(val positional: Set<String>, val unpositioned: List<String>)

object StringRules {
    private const val DEFAULT = "values"
    private val KEY = Regex("^[a-z][a-z0-9_]*$")
    private val PLACEHOLDER = Regex("""%(\d+\$)?[-#+ 0,(<]*\d*(?:\.\d+)?[a-zA-Z%]""")
    private val QUOTE = Regex("""(?<!\\)["']""")
    private val FOREIGN = Regex("""<(?:string|plurals|string-array)[\s>/]""")

    fun placeholders(text: String): Placeholders {
        val positional = mutableSetOf<String>()
        val unpositioned = mutableListOf<String>()
        for (match in PLACEHOLDER.findAll(text)) {
            val value = match.value
            if (value == "%%" || value == "%n") continue
            if (match.groups[1] != null) positional += value.substring(1) else unpositioned += value
        }
        return Placeholders(positional, unpositioned)
    }

    /** A values directory whose qualifiers name a region may hold only the strings that differ from its language. */
    fun isPartialLocale(dirName: String): Boolean =
        dirName.split('-').drop(1).any { qualifier ->
            if (qualifier.startsWith("b+")) {
                qualifier.split('+').drop(2).any { it.matches(Regex("^[A-Z]{2}$|^\\d{3}$")) }
            } else {
                qualifier.matches(Regex("^r[A-Z]{2}$"))
            }
        }

    fun checkLocales(locales: Map<String, ParsedValues>): List<String> {
        val default = locales[DEFAULT] ?: return listOf("i18n has no default '$DEFAULT' directory")
        val defaults = default.strings.associateBy { it.key }
        val violations = mutableListOf<String>()

        for ((dir, values) in locales.toSortedMap(compareBy({ it != DEFAULT }, { it }))) {
            values.otherElements.forEach { violations += "$dir: <${it.substringBefore(':')}> '${it.substringAfter(':')}' is not allowed; use <string> only" }
            for (entry in values.strings) {
                if (!KEY.matches(entry.key)) violations += "$dir: key '${entry.key}' must match ${KEY.pattern}"
                if (QUOTE.containsMatchIn(entry.text)) violations += "$dir: '${entry.key}' has a quote without a backslash, which Android leaves out"
                val formatted = defaults[entry.key]?.formatted ?: entry.formatted
                if (formatted) {
                    placeholders(entry.text).unpositioned.forEach {
                        violations += "$dir: '${entry.key}' uses $it; placeholders must be positional, such as %1\$s"
                    }
                }
                if (dir == DEFAULT) continue
                val base = defaults[entry.key]
                when {
                    base == null -> violations += "$dir: '${entry.key}' is not in $DEFAULT/"
                    !base.translatable -> violations += "$dir: '${entry.key}' is translatable=\"false\" and must not be translated"
                    formatted && placeholders(base.text).positional != placeholders(entry.text).positional ->
                        violations += "$dir: '${entry.key}' placeholders ${placeholders(entry.text).positional.sorted()} " +
                            "differ from $DEFAULT/ ${placeholders(base.text).positional.sorted()}"
                }
            }
            if (dir != DEFAULT && !isPartialLocale(dir)) {
                val present = values.strings.map { it.key }.toSet()
                default.strings.filter { it.translatable && it.key !in present }.forEach {
                    violations += "$dir: missing translation for '${it.key}'"
                }
            }
        }
        return violations
    }

    fun parseRequiredKeys(text: String): Set<String> =
        text.lines().map(String::trim).filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()

    fun checkRequired(defaultKeys: Set<String>, required: Set<String>): List<String> =
        (required - defaultKeys).sorted().map { "Required string '$it' is missing from i18n $DEFAULT/" }

    fun checkForeignResources(files: Map<String, String>): List<String> =
        files.toSortedMap().filterValues { FOREIGN.containsMatchIn(it) }.keys.map {
            "$it: string resources belong in :i18n (i18n/src/main/res)"
        }
}
