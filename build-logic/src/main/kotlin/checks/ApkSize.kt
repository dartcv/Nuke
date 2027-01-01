package checks

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.io.File
import java.util.zip.ZipFile

data class SizeEntry(val compressed: Long, val uncompressed: Long)

/** [total] sums the entries, without ZIP headers or the signing block; [apkBytes] is the APK file's size. */
data class SizeReport(val apk: String, val apkBytes: Long, val components: Map<String, SizeEntry>) {
    val total: SizeEntry
        get() = SizeEntry(components.values.sumOf { it.compressed }, components.values.sumOf { it.uncompressed })
}

object ApkSize {
    private const val TOTAL = "total"
    private val SO = Regex("^lib/[^/]+/([^/]+\\.so)$")
    private val DEX = Regex("^classes\\d*\\.dex$")

    fun componentOf(entryName: String): String {
        SO.find(entryName)?.let { return "so/${it.groupValues[1]}" }
        return when {
            DEX.matches(entryName) -> "dex"
            entryName.startsWith("assets/webui/") -> "webui"
            entryName == "resources.arsc" -> "resources.arsc"
            entryName.startsWith("res/") -> "res"
            entryName.startsWith("zygisk/") -> "zygisk"
            else -> "other"
        }
    }

    fun measure(apk: File): SizeReport {
        val sizes = sortedMapOf<String, SizeEntry>()
        ZipFile(apk).use { zip ->
            for (entry in zip.entries()) {
                if (entry.isDirectory) continue
                val component = componentOf(entry.name)
                val previous = sizes[component] ?: SizeEntry(0, 0)
                sizes[component] = SizeEntry(previous.compressed + entry.compressedSize, previous.uncompressed + entry.size)
            }
        }
        return SizeReport(apk.name, apk.length(), sizes)
    }

    private fun SizeEntry.toMap() = linkedMapOf("compressed" to compressed, "uncompressed" to uncompressed)

    fun toJson(report: SizeReport): String {
        val json = linkedMapOf(
            "apk" to report.apk,
            "apkBytes" to report.apkBytes,
            "components" to report.components.toSortedMap().mapValuesTo(linkedMapOf()) { it.value.toMap() },
            TOTAL to report.total.toMap(),
        )
        return JsonOutput.prettyPrint(JsonOutput.toJson(json)) + "\n"
    }

    fun fromJson(json: String): SizeReport {
        val root = JsonSlurper().parseText(json) as Map<*, *>
        val components = (root["components"] as Map<*, *>).entries.associate { (name, value) ->
            val sizes = value as Map<*, *>
            name as String to SizeEntry((sizes["compressed"] as Number).toLong(), (sizes["uncompressed"] as Number).toLong())
        }
        return SizeReport(root["apk"] as String, (root["apkBytes"] as Number).toLong(), components)
    }

    fun toMarkdown(report: SizeReport): String = buildString {
        appendLine("# APK size: ${report.apk} (${report.apkBytes} B)")
        appendLine()
        appendLine("| Component | Compressed | Uncompressed |")
        appendLine("|---|---:|---:|")
        report.components.toSortedMap().forEach { (name, size) -> appendLine("| $name | ${size.compressed} | ${size.uncompressed} |") }
        appendLine("| $TOTAL | ${report.total.compressed} | ${report.total.uncompressed} |")
    }

    fun parseBudget(json: String): Map<String, Long> =
        (JsonSlurper().parseText(json) as Map<*, *>).entries.associate { (k, v) -> k as String to (v as Number).toLong() }

    fun budgetViolations(report: SizeReport, budget: Map<String, Long>): List<String> =
        (report.components.toSortedMap() + (TOTAL to report.total)).mapNotNull { (name, size) ->
            val limit = budget[name]
            when {
                limit == null -> "size-budget.json has no entry for '$name' (measured ${size.compressed} B compressed)"
                size.compressed > limit ->
                    "'$name' is ${size.compressed} B compressed, over its budget of $limit B by ${size.compressed - limit} B"
                else -> null
            }
        }
}
