package me.dartcv.nuke.assembly

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Process
import android.view.Display
import android.webkit.WebView
import java.util.Locale

/**
 * What the diagnostics report says about the phone and about WeChat's processes (docs/11 section 6). It tells one model
 * of phone from another, never one phone from another. Read when a report is made; do not call it on the main thread.
 */
internal object ReportFacts {
    private const val MB = 1L shl 20

    fun read(context: Context): Map<String, Any?> = mapOf(
        "wechat" to facts { host(context) },
        "phone" to facts { phone() },
        "system" to facts { system() },
        "memory" to facts { memory(context) },
        "storage" to facts { context.filesDir.run { mapOf("freeMb" to usableSpace / MB, "totalMb" to totalSpace / MB) } },
        "screen" to facts { screen(context) },
        "webView" to facts { WebView.getCurrentWebViewPackage()?.let { mapOf("package" to it.packageName, "version" to it.versionName) } ?: unavailable("none installed") },
        "recentExits" to if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) unavailable("needs Android 11") else try {
            exits(context)
        } catch (e: Exception) {
            unavailable(e.javaClass.name)
        },
    )

    /** Each part stands on its own: what one phone refuses does not cost the rest. */
    private fun facts(read: () -> Map<String, Any?>): Map<String, Any?> = try {
        read()
    } catch (e: Exception) {
        unavailable(e.javaClass.name)
    }

    private fun unavailable(why: String) = mapOf("unavailable" to why)

    private fun host(context: Context): Map<String, Any?> {
        @Suppress("DEPRECATION") // longVersionCode needs API 28 and the PackageInfoFlags overload API 33; minSdk is 27.
        return context.packageManager.getPackageInfo(context.packageName, 0).run {
            mapOf("package" to packageName, "version" to versionName, "versionCode" to versionCode, "targetSdk" to applicationInfo?.targetSdkVersion)
        }
    }

    private fun phone(): Map<String, Any?> = mapOf(
        "brand" to Build.BRAND,
        "manufacturer" to Build.MANUFACTURER,
        "marketName" to marketName(),
        "model" to Build.MODEL,
        "device" to Build.DEVICE,
        "hardware" to Build.HARDWARE,
        "soc" to if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else null,
        "cores" to Runtime.getRuntime().availableProcessors(),
        "abis" to Build.SUPPORTED_ABIS.toList(),
        "process64Bit" to Process.is64Bit(),
    )

    /** The name in the shops, which some makers give besides the model number; null where there is none. */
    @SuppressLint("PrivateApi") // The public API has no such name.
    private fun marketName(): String? = try {
        val get = Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
        listOf("ro.vendor.oplus.market.name", "ro.product.marketname", "ro.vivo.market.name", "ro.config.marketing_name")
            .firstNotNullOfOrNull { (get.invoke(null, it) as? String)?.takeIf(String::isNotBlank) }
    } catch (_: ReflectiveOperationException) {
        null
    }

    private fun system(): Map<String, Any?> = mapOf(
        "android" to Build.VERSION.RELEASE,
        "sdk" to Build.VERSION.SDK_INT,
        "securityPatch" to Build.VERSION.SECURITY_PATCH,
        "build" to Build.DISPLAY,
        "incremental" to Build.VERSION.INCREMENTAL,
        "fingerprint" to Build.FINGERPRINT,
        "buildType" to "${Build.TYPE}/${Build.TAGS}",
        "kernel" to System.getProperty("os.version"),
        "language" to Locale.getDefault().toLanguageTag(),
    )

    private fun memory(context: Context): Map<String, Any?> {
        val device = ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val heap = Runtime.getRuntime()
        return mapOf(
            "freeMb" to device.availMem / MB, "totalMb" to device.totalMem / MB, "low" to device.lowMemory,
            "heapUsedMb" to (heap.totalMemory() - heap.freeMemory()) / MB, "heapLimitMb" to heap.maxMemory() / MB,
        )
    }

    private fun screen(context: Context): Map<String, Any?> {
        val metrics = context.resources.displayMetrics
        val configuration = context.resources.configuration
        return mapOf(
            "pixels" to "${metrics.widthPixels}x${metrics.heightPixels}",
            "densityDpi" to metrics.densityDpi,
            "refreshRate" to context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.toInt(),
            "fontScale" to configuration.fontScale.toString(),
            "night" to (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES),
        )
    }

    /** How WeChat's processes ended lately, the latest first. The traces the system keeps with them stay there: they may hold chats. */
    private fun exits(context: Context): List<Map<String, Any?>> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        return context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 0).map {
            mapOf(
                "timestamp" to it.timestamp, "process" to it.processName, "reason" to reason(it.reason), "status" to it.status,
                "importance" to it.importance, "description" to it.description?.let(ReportPrivacy::mask),
            )
        }
    }

    private fun reason(code: Int): String = when (code) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_FREEZER -> "FREEZER"
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "PACKAGE_STATE_CHANGE"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "PACKAGE_UPDATED"
        else -> "OTHER_$code"
    }
}
