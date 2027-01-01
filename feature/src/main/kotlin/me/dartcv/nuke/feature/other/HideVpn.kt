package me.dartcv.nuke.feature.other

import android.net.NetworkCapabilities
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.forceResult
import me.dartcv.nuke.query.defs.SystemQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Requires

/** Android tells WeChat of no VPN. WeChat's Java code always asks the capabilities of a network; its native code has ways of its own. */
@Feature(
    id = "other.hide_vpn",
    category = Category.OTHER,
    hotToggle = true,
    process = [ProcessKind.MAIN, ProcessKind.MINI_APP, ProcessKind.OTHER],
)
@Requires(queries = [SystemQueries.VpnUsed::class])
object HideVpn : FeatureEntry {
    override fun FeatureScope.install() {
        forceResult(SystemQueries.VpnUsed, value = false)
        val number = Int::class.javaPrimitiveType
        before(NetworkCapabilities::class.java.getMethod("hasTransport", number)) {
            if (args[0] == NetworkCapabilities.TRANSPORT_VPN) returnEarly(false)
        }
        before(NetworkCapabilities::class.java.getMethod("hasCapability", number)) {
            if (args[0] == NetworkCapabilities.NET_CAPABILITY_NOT_VPN) returnEarly(true)
        }
    }
}
