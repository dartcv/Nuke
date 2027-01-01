package me.dartcv.nuke.query.scan

import me.dartcv.nuke.query.ClassQuery
import me.dartcv.nuke.query.FieldQuery
import me.dartcv.nuke.query.HostClass
import me.dartcv.nuke.query.HostField
import me.dartcv.nuke.query.HostMethod
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.MethodsQuery
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.QueryContext
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindField
import org.luckypray.dexkit.query.FindMethod

/**
 * Searches the code that [hostLoader] has loaded, which includes hot patches the APK does not contain. Opening it loads
 * libdexkit.so, from [nativeDir] when there is one, and reads the host's dex files, so do that on a background thread.
 */
class DexKitScanner(hostLoader: ClassLoader, nativeDir: String?) : Scanner {
    private val bridge: DexKitBridge

    init {
        if (nativeDir != null) System.load("$nativeDir/libdexkit.so") else System.loadLibrary("dexkit")
        bridge = DexKitBridge.create(hostLoader, true)
    }

    override fun find(query: Query, context: QueryContext): List<String> = when (query) {
        is ClassQuery -> bridge.findClass(FindClass().apply { query.find(this, context) }).map { it.descriptor }
        is MethodQuery -> bridge.findMethod(FindMethod().apply { query.find(this, context) }).filter(query::accepts).map { it.descriptor }
        is MethodsQuery -> bridge.findMethod(FindMethod().apply { query.find(this, context) }).map { it.descriptor }
        is FieldQuery -> bridge.findField(FindField().apply { query.find(this, context) }).filter(query::accepts).map { it.descriptor }
        is HostClass, is HostMethod, is HostField -> error("Found by reflection")
    }

    override fun close() = bridge.close()
}
