package me.dartcv.nuke.feature.other

import android.os.Debug
import android.os.Process
import me.dartcv.nuke.feature.api.DetailRow
import me.dartcv.nuke.feature.api.DetailSection
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import java.io.File

/** Shows how WeChat's memory is made up, from Android's own numbers and what the process says about itself. */
@Feature(id = "other.profile_memory", category = Category.OTHER, hotToggle = true)
object ProfileMemory : FeatureEntry {
    val show = actionOption()

    override fun FeatureScope.install() = onTap(show) { background { snapshot().let { rows -> post { display(rows) } } } }

    private fun FeatureScope.display(rows: List<DetailRow>) {
        ui.dialog {
            DialogContent(
                title = Strings.get(R.string.feature_other_profile_memory_title),
                sections = listOf(DetailSection("", rows)),
                buttons = listOf(DialogButton(Strings.get(R.string.web_close), isMain = true)),
            )
        }
    }

    internal fun snapshot(): List<DetailRow> {
        val info = Debug.MemoryInfo().also(Debug::getMemoryInfo)
        val runtime = Runtime.getRuntime()
        val status = procStatus()
        val heapUsed = (runtime.totalMemory() - runtime.freeMemory()) / 1024
        val heapMax = runtime.maxMemory() / 1024
        return listOf(
            DetailRow("pid", Process.myPid().toString()),
            DetailRow("PSS total (kB)", info.totalPss.toString()),
            DetailRow("Dalvik PSS (kB)", info.dalvikPss.toString()),
            DetailRow("Native PSS (kB)", info.nativePss.toString()),
            DetailRow("Other PSS (kB)", info.otherPss.toString()),
            DetailRow("Private dirty (kB)", info.totalPrivateDirty.toString()),
            DetailRow("Private clean (kB)", info.totalPrivateClean.toString()),
            DetailRow("Java heap (kB)", "$heapUsed / $heapMax"),
            DetailRow("VmRSS (kB)", status["VmRSS"] ?: "?"),
            DetailRow("VmPeak (kB)", status["VmPeak"] ?: "?"),
            DetailRow("VmSwap (kB)", status["VmSwap"] ?: "?"),
            DetailRow("Threads", status["Threads"] ?: "?"),
        )
    }

    private fun procStatus(): Map<String, String> = buildMap {
        runCatching {
            File("/proc/self/status").forEachLine { line ->
                val parts = line.split(Regex(":\\s+"), limit = 2)
                if (parts.size == 2) put(parts[0].trim(), parts[1].trim().removeSuffix(" kB"))
            }
        }
    }
}
