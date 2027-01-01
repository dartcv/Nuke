package me.dartcv.nuke.feature.other

import android.annotation.SuppressLint
import android.content.pm.PackageInfo
import android.content.pm.PackageItemInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.mapResult
import me.dartcv.nuke.feature.api.stringListOption
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import java.lang.reflect.Method

/**
 * WeChat finds neither this module, the apps that belong to it nor their code in a stack trace. This holds for what is asked through
 * Java, also by native code; what that reads by itself, such as its memory map, stays as it is.
 */
@Feature(
    id = "other.hide_framework",
    category = Category.OTHER,
    hotToggle = true,
    process = [ProcessKind.MAIN, ProcessKind.MINI_APP, ProcessKind.OTHER],
)
object HideFramework : FeatureEntry {
    /** Package names to hide besides [KNOWN]. */
    val packages = stringListOption(maxItems = 100)

    private val KNOWN = setOf(
        "me.dartcv.nuke",
        "de.robv.android.xposed.installer", "org.meowcat.edxposed.manager", "org.lsposed.manager", "org.lsposed.lspatch",
        "com.topjohnwu.magisk", "io.github.vvb2060.magisk", "me.weishu.kernelsu", "com.rifsxd.ksunext", "me.bmax.apatch",
    )

    /** "nk" is where the release build of this module puts its classes. */
    private val CODE = listOf("me.dartcv.nuke.", "nk.", "de.robv.android.xposed.", "io.github.libxposed.", "org.lsposed.", "LSPHooker_")

    private val LISTS = setOf(
        "getInstalledPackages", "getInstalledApplications", "getPackagesHoldingPermissions",
        "queryIntentActivities", "queryIntentServices", "queryIntentContentProviders", "queryBroadcastReceivers",
    )
    private val SINGLE = setOf("getPackageInfo", "getApplicationInfo")

    @SuppressLint("PrivateApi") // There is no public name for the class behind PackageManager.
    override fun FeatureScope.install() = installOn(Class.forName("android.app.ApplicationPackageManager"))

    /** For tests, which have no such class. */
    internal fun FeatureScope.installOn(packageManager: Class<*>) {
        // The class has them once for flags of each kind.
        fun named(names: Set<String>): Array<Method> =
            packageManager.declaredMethods.filter { it.name in names }.also { check(it.isNotEmpty()) { "No method of $names" } }.toTypedArray()

        fun isHidden(name: String?) = name != null && (name in KNOWN || name in config[packages])
        mapResult<List<Any?>?>(*named(LISTS)) { found -> if (found?.any { isHidden(packageOf(it)) } == true) found.filterNot { isHidden(packageOf(it)) } else found }
        before(*named(SINGLE)) {
            // PackageInfo is also found by a package with a version.
            val name = args[0] as? String
            if (isHidden(name)) throwEarly(PackageManager.NameNotFoundException(name))
        }
        mapResult<Array<StackTraceElement>?>(
            Throwable::class.java.getMethod("getStackTrace"),
            Thread::class.java.getMethod("getStackTrace"),
        ) { frames -> if (frames?.any(::isCode) == true) frames.filterNot(::isCode).toTypedArray() else frames }
    }

    private fun packageOf(item: Any?): String? = when (item) {
        is PackageInfo -> item.packageName
        is PackageItemInfo -> item.packageName
        is ResolveInfo -> (item.activityInfo ?: item.serviceInfo ?: item.providerInfo)?.packageName
        else -> null
    }

    private fun isCode(frame: StackTraceElement): Boolean = CODE.any { frame.className.startsWith(it) }
}
