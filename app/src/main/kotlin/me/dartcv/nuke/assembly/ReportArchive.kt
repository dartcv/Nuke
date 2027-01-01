package me.dartcv.nuke.assembly

import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONObject

/**
 * The diagnostics report as a zip (docs/11 section 6): a summary to read first, the whole report as JSON, the failures with
 * their stack traces and the module's log. In English, so that it reads the same whatever language the user picked.
 */
internal object ReportArchive {
    fun name(time: Long): String = "nuke-diagnostics-${format("yyyyMMdd-HHmmss", time)}.zip"

    /** [report] is what module.diagnostics.report answers. Closes [out]. */
    fun write(out: OutputStream, report: Map<String, Any?>, log: String, time: Long) = ZipOutputStream(out).use { zip ->
        fun file(name: String, text: String) {
            zip.putNextEntry(ZipEntry(name).also { it.time = time })
            zip.write(text.toByteArray())
            zip.closeEntry()
        }
        file("summary.txt", summary(report, time))
        file("report.json", JSONObject(report).toString(2))
        report.list("failures").takeIf { it.isNotEmpty() }?.let { file("failures.txt", failures(it)) }
        file("log.txt", log)
    }

    private fun summary(report: Map<String, Any?>, time: Long): String = buildString {
        appendLine("Nuke diagnostics report")
        appendLine("Generated: ${format("yyyy-MM-dd HH:mm:ss Z", time)}")
        appendLine("Safe mode: ${report["safeMode"]}")
        for (name in listOf("info", "wechat", "phone", "system", "memory", "storage", "screen", "webView", "mcp")) section(name, facts(report.map(name)))
        val broken = report.list("features").filter { it["status"] != "DISABLED" }
        section("features", listOf("Enabled: ${(report["enabledFeatures"] as? List<*>).orEmpty().size}", "Not working: ${broken.size}") + broken.map { "  ${it["id"]} ${it["status"]}" })
        val queries = report.map("queries")
        section(
            "queries",
            listOf("Found: ${queries["ok"]} of ${queries["total"]}, not searched yet: ${queries["pending"]}") + queries.list("failed").map { "  ${it["id"]} ${it["status"]}" },
        )
        section("capabilities", report.list("capabilities").let { all -> listOf("Not working: ${all.size}") + all.map { "  ${it["id"]}" } })
        section("failures", report.list("failures").map { "${date(it["timestamp"])} ${it["ownerType"]} ${it["ownerId"]} ${it["phase"]} ${it["errorClass"]}" })
        // A map when the phone does not tell.
        section(
            "recentExits",
            facts(report.map("recentExits")) + report.list("recentExits").map { "${date(it["timestamp"])} ${it["reason"]} ${it["process"]} status=${it["status"]} ${it["description"] ?: ""}".trimEnd() },
        )
    }

    private fun failures(all: List<Map<*, *>>): String = all.withIndex().joinToString("\n\n") { (i, it) ->
        """
            |=== ${i + 1}/${all.size} ${it["ownerId"]} ===
            |Kind: ${it["ownerType"]}
            |Phase: ${it["phase"]}
            |Time: ${date(it["timestamp"])}
            |Process: ${it["process"]}
            |Host: ${it["hostVersion"]} (${it["hostIdentity"]})
            |Loader: ${it["loader"]}
            |Module build: ${it["moduleBuild"]}
            |
        """.trimMargin() + "\n" + it["stackTrace"]
    }

    private fun StringBuilder.section(name: String, lines: List<String>) {
        appendLine("\n[$name]")
        lines.ifEmpty { listOf("none") }.forEach(::appendLine)
    }

    private fun facts(all: Map<*, *>): List<String> = all.entries.filter { it.value != null }.map { (key, value) ->
        "$key: ${if (value is List<*>) value.joinToString() else value.toString().replace("\n", "; ")}"
    }

    private fun Map<*, *>.map(key: String): Map<*, *> = this[key] as? Map<*, *> ?: emptyMap<Any, Any>()

    private fun Map<*, *>.list(key: String): List<Map<*, *>> = (this[key] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()

    private fun date(time: Any?): String = format("yyyy-MM-dd HH:mm:ss", time as? Long ?: 0)

    private fun format(pattern: String, time: Long): String = SimpleDateFormat(pattern, Locale.ROOT).format(Date(time))
}
