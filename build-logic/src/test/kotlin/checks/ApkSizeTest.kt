package checks

import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkSizeTest {
    @get:Rule val tmp = TemporaryFolder()
    private val report = SizeReport("app-release-unsigned.apk", 4000, mapOf("dex" to SizeEntry(1500, 3000), "res" to SizeEntry(100, 200)))

    private fun apk(vararg entries: Pair<String, Int>, stored: Set<String> = emptySet()): File {
        val file = tmp.root.resolve("a.apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            for ((name, n) in entries) {
                val bytes = ByteArray(n) { 'a'.code.toByte() }
                val entry = ZipEntry(name)
                if (name in stored) {
                    entry.method = ZipEntry.STORED
                    entry.size = n.toLong()
                    entry.compressedSize = n.toLong()
                    entry.crc = CRC32().apply { update(bytes) }.value
                } else {
                    entry.method = ZipEntry.DEFLATED
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return file
    }

    @Test fun componentsByEntryName() = mapOf(
        "classes.dex" to "dex", "classes2.dex" to "dex", "lib/arm64-v8a/libdexkit.so" to "so/libdexkit.so",
        "assets/webui/index.html" to "webui", "resources.arsc" to "resources.arsc", "res/xml/a.xml" to "res",
        "AndroidManifest.xml" to "other", "META-INF/CERT.RSA" to "other",
    ).forEach { (entry, component) -> assertEquals(entry, component, ApkSize.componentOf(entry)) }

    @Test fun measuresBothSizes() {
        val r = ApkSize.measure(apk("classes.dex" to 1000, "classes2.dex" to 500, "resources.arsc" to 300, stored = setOf("resources.arsc")))
        assertEquals("a.apk", r.apk)
        assertEquals(1500L, r.components.getValue("dex").uncompressed)
        assertEquals(300L, r.components.getValue("resources.arsc").compressed)
        assertEquals(r.components.values.sumOf { it.compressed }, r.total.compressed)
    }

    @Test fun jsonRoundTrip() = assertEquals(report, ApkSize.fromJson(ApkSize.toJson(report)))

    @Test fun withinBudgetPasses() =
        assertEquals(emptyList<String>(), ApkSize.budgetViolations(report, mapOf("dex" to 1500L, "res" to 100L, "total" to 1600L)))

    @Test fun overBudgetNamesComponentAndSizes() {
        val v = ApkSize.budgetViolations(report, mapOf("dex" to 1000L, "res" to 100L, "total" to 5000L)).single()
        assertTrue(v.contains("'dex'") && v.contains("1500") && v.contains("1000"))
    }

    @Test fun componentWithoutBudgetFails() {
        val v = ApkSize.budgetViolations(report, mapOf("dex" to 1500L, "total" to 5000L)).single()
        assertTrue(v.contains("'res'") && v.contains("size-budget.json"))
    }

    @Test fun totalIsBudgeted() {
        assertTrue(ApkSize.budgetViolations(report, mapOf("dex" to 1500L, "res" to 100L)).single().contains("'total'"))
        assertTrue(ApkSize.budgetViolations(report, mapOf("dex" to 1500L, "res" to 100L, "total" to 1599L)).single().contains("'total'"))
    }

    @Test fun budgetParsing() = assertEquals(mapOf("dex" to 10L, "total" to 20L), ApkSize.parseBudget("{\"dex\": 10, \"total\": 20}"))

    @Test fun markdownListsComponentsAndTotal() {
        val md = ApkSize.toMarkdown(report)
        listOf("| dex |", "| res |", "| total |").forEach { assertTrue(it, md.contains(it)) }
    }
}
