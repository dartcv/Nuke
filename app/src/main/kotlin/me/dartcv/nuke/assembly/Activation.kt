package me.dartcv.nuke.assembly

import android.content.pm.PackageManager
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Whether a framework loads the module, as far as the module's own app can tell. An XP82 framework loads it into this app,
 * too, where the entry reports itself; one with API 102 hands over a service instead. Zygisk leaves no trace here.
 */
object Activation {
    /** What the service of a framework says. [stale]: a process of WeChat runs another build of the module. */
    internal class Service(val name: String, val api: Int, val scope: Collection<String>, val stale: Boolean)

    @Volatile private var legacy: String? = null
    @Volatile private var service: XposedService? = null
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private var listening = false

    /** Called by name from the XP82 entry (LoaderProfiles.kt), which is in another class loader. */
    @JvmStatic
    fun report(framework: String) {
        legacy = framework
    }

    /** Main thread. [onChange] runs on any thread, until the returned function is called. */
    internal fun listen(onChange: () -> Unit): () -> Unit {
        listeners += onChange
        connect()
        return { listeners -= onChange }
    }

    private fun connect() {
        if (listening) return
        listening = true
        // A service that came before is handed over at once.
        XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
            override fun onServiceBind(bound: XposedService) {
                service = bound
                listeners.forEach { it() }
            }

            override fun onServiceDied(dead: XposedService) {
                if (service === dead) service = null
                listeners.forEach { it() }
            }
        })
    }

    /** Asks the framework, so not on the main thread. */
    internal fun read(packages: PackageManager): Map<String, Any?> = describe(legacy, service?.let(::ask), instructionSet(packages))

    /** [isa] is the instruction set that WeChat runs with, or null when it is not known. */
    internal fun describe(legacy: String?, service: Service?, isa: String?): Map<String, Any?> {
        val inScope = if (service == null) legacy != null else HOST_SCOPE.packageName in service.scope
        val state = when {
            inScope && isa != null && isa != "arm64" -> "UNSUPPORTED"
            inScope && service?.stale == true -> "STALE"
            inScope -> "ACTIVE"
            service != null -> "OUT_OF_SCOPE"
            else -> "NONE"
        }
        return mapOf("state" to state, "framework" to (service?.name ?: legacy), "api" to (service?.api ?: if (legacy != null) 82 else null))
    }

    private fun ask(service: XposedService): Service? = try {
        val api = service.apiVersion
        val targets = if (api >= XposedService.API_102) service.runningTargets else emptyList()
        val name = HOST_SCOPE.packageName
        Service(
            "${service.frameworkName} ${service.frameworkVersion}", api, service.scope,
            targets.any { (it.processName == name || it.processName.startsWith("$name:")) && it.state != HookedTarget.State.UP_TO_DATE },
        )
    } catch (_: XposedService.ServiceException) {
        // It died meanwhile.
        null
    }

    /** The folder of an app's libraries is named after it. */
    private fun instructionSet(packages: PackageManager): String? = try {
        packages.getApplicationInfo(HOST_SCOPE.packageName, 0).nativeLibraryDir?.let { File(it).name }?.takeIf { it in setOf("arm64", "arm", "x86_64", "x86") }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
}
