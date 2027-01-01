package me.dartcv.nuke.feature.other

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import me.dartcv.nuke.feature.FakeScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class HideFrameworkTest {
    @Suppress("unused", "UNUSED_PARAMETER")
    private class Packages {
        fun getInstalledPackages(flags: Int): List<PackageInfo> = error("runs")
        fun getInstalledApplications(flags: Int): List<ApplicationInfo> = error("runs")
        fun queryIntentServices(intent: String, flags: Int): List<ResolveInfo> = error("runs")
        fun getPackageInfo(name: String, flags: Int): PackageInfo = error("runs")
        fun getName(uid: Int): String = error("runs")
    }

    private val number = Int::class.javaPrimitiveType
    private val scope = FakeScope().apply { with(HideFramework) { installOn(Packages::class.java) } }

    private fun list(method: String, vararg types: Class<*>?, result: List<Any>): List<*> =
        scope.call(Packages::class.java.getDeclaredMethod(method, *types), *Array(types.size) { 0 }, receiver = Packages()) { result } as List<*>

    private fun installed(vararg names: String) = names.map { PackageInfo().apply { packageName = it } }

    @Test fun listsLackTheHiddenApps() {
        val all = installed("com.android.chrome", "org.lsposed.manager", "me.dartcv.nuke")
        assertEquals(listOf(all[0]), list("getInstalledPackages", number, result = all))
        val harmless = installed("com.android.chrome")
        assertSame("the same list", harmless, list("getInstalledPackages", number, result = harmless))
        val service = ResolveInfo().apply { serviceInfo = ServiceInfo().apply { packageName = "com.topjohnwu.magisk" } }
        assertEquals(emptyList<Any>(), list("queryIntentServices", String::class.java, number, result = listOf(service)))
    }

    @Test fun theUserAddsMore() {
        val app = ApplicationInfo().apply { packageName = "other.module" }
        assertEquals(listOf(app), list("getInstalledApplications", number, result = listOf(app)))
        scope.change(HideFramework.packages, listOf("other.module"))
        assertEquals(emptyList<Any>(), list("getInstalledApplications", number, result = listOf(app)))
    }

    @Test fun aHiddenAppIsNotFound() {
        val target = Packages::class.java.getDeclaredMethod("getPackageInfo", String::class.java, number)
        assertThrows(PackageManager.NameNotFoundException::class.java) { scope.call(target, "me.dartcv.nuke", 0, receiver = Packages()) }
        assertEquals("found", scope.call(target, "com.tencent.mm", 0, receiver = Packages()) { "found" })
    }

    @Test fun stackTracesLackTheCodeOfTheFramework() {
        fun frame(name: String) = StackTraceElement(name, "run", null, 1)
        val target = Throwable::class.java.getMethod("getStackTrace")
        val frames = listOf("com.tencent.mm.ui.LauncherUI", "nk.a", "LSPHooker_", "de.robv.android.xposed.XposedBridge", "nkit.Real").map(::frame)
        val seen = scope.call(target, receiver = Throwable()) { frames.toTypedArray() } as Array<*>
        assertEquals(listOf(frames[0], frames[4]), seen.toList())
    }
}
