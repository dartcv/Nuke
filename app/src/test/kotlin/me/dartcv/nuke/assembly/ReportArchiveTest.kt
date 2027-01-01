package me.dartcv.nuke.assembly

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.TimeZone
import java.util.zip.ZipInputStream
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ReportArchiveTest {
    private val zone = TimeZone.getDefault()

    @Before fun setUp() = TimeZone.setDefault(TimeZone.getTimeZone("GMT+8"))
    @After fun tearDown() = TimeZone.setDefault(zone)

    private val failure = mapOf(
        "ownerType" to "FEATURE", "ownerId" to "chat.repeat", "phase" to "INSTALL", "errorClass" to "java.lang.NoSuchMethodError", "message" to null,
        "stackTrace" to "java.lang.NoSuchMethodError\n\tat a.b(c.kt:1)", "timestamp" to 0L, "hostVersion" to "41.8.0", "hostIdentity" to "id",
        "loader" to "ZYGISK", "moduleBuild" to "b1", "process" to "main",
    )
    private val report = mapOf(
        "info" to mapOf("version" to "0.2.0", "zygiskRecord" to "pre_ok\nartifacts_written", "framework" to null),
        "safeMode" to false,
        "phone" to mapOf("brand" to "OnePlus", "abis" to listOf("arm64-v8a", "armeabi-v7a")),
        "webView" to mapOf("unavailable" to "java.lang.SecurityException"),
        "recentExits" to listOf(mapOf("timestamp" to 0L, "process" to "main", "reason" to "ANR", "status" to 0, "description" to "slow")),
        "features" to listOf(mapOf("id" to "chat.repeat", "status" to "LOCKED_FAILURE", "reasons" to emptyList<String>()), mapOf("id" to "misc.off", "status" to "DISABLED", "reasons" to emptyList<String>())),
        "queries" to mapOf("total" to 4, "ok" to 2, "pending" to 1, "failed" to listOf(mapOf("id" to "q.Lost", "status" to "NOT_FOUND"))),
        "capabilities" to listOf(mapOf("id" to "message.send", "pending" to false, "reasons" to emptyList<String>())),
        "calls" to emptyList<Any>(),
        "failures" to listOf(failure),
        "mcp" to mapOf("enabled" to false),
        "enabledFeatures" to listOf("chat.repeat", "misc.on"),
    )

    private fun files(report: Map<String, Any?>): Map<String, String> {
        val out = ByteArrayOutputStream()
        ReportArchive.write(out, report, "a log line", 0)
        return ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
            generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
        }
    }

    @Test fun theNameSaysWhen() = assertEquals("nuke-diagnostics-19700101-080000.zip", ReportArchive.name(0))

    @Test fun holdsTheWholeReportAndTheLog() {
        val files = files(report)
        assertEquals(setOf("summary.txt", "report.json", "failures.txt", "log.txt"), files.keys)
        assertEquals("OnePlus", JSONObject(files.getValue("report.json")).getJSONObject("phone").getString("brand"))
        assertEquals("a log line", files["log.txt"])
    }

    @Test fun theSummaryIsForReading() {
        val text = files(report).getValue("summary.txt")
        for (
            line in listOf(
                "Generated: 1970-01-01 08:00:00 +0800", "[phone]\nbrand: OnePlus\nabis: arm64-v8a, armeabi-v7a", "zygiskRecord: pre_ok; artifacts_written",
                "unavailable: java.lang.SecurityException", "Enabled: 2", "Not working: 1\n  chat.repeat LOCKED_FAILURE", "Found: 2 of 4, not searched yet: 1\n  q.Lost NOT_FOUND",
                "  message.send", "1970-01-01 08:00:00 FEATURE chat.repeat INSTALL java.lang.NoSuchMethodError", "1970-01-01 08:00:00 ANR main status=0 slow",
            )
        ) assertTrue("$line\n---\n$text", text.contains(line))
        assertFalse("switched off is not broken", text.contains("misc.off"))
        assertFalse(text, text.contains("null"))
    }

    @Test fun failuresHaveTheirStackTraces() {
        val text = files(report).getValue("failures.txt")
        assertTrue(text, text.contains("=== 1/1 chat.repeat ===") && text.contains("Host: 41.8.0 (id)") && text.contains("\tat a.b(c.kt:1)"))
    }

    @Test fun withoutFailuresThereIsNoFileOfThem() {
        val files = files(report + ("failures" to emptyList<Any>()) + ("recentExits" to mapOf("unavailable" to "needs Android 11")))
        assertFalse("failures.txt" in files)
        assertTrue(files.getValue("summary.txt").contains("[failures]\nnone"))
        assertTrue(files.getValue("summary.txt").contains("[recentExits]\nunavailable: needs Android 11"))
    }
}
