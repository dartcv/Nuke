package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.feature.api.ActionOption
import me.dartcv.nuke.feature.api.FeatureDescriptor
import me.dartcv.nuke.feature.api.FileOption
import me.dartcv.nuke.feature.api.Option
import me.dartcv.nuke.feature.api.OptionKind
import me.dartcv.nuke.feature.api.SecretOption
import me.dartcv.nuke.feature.api.runtime.FeatureManager
import me.dartcv.nuke.feature.api.runtime.FeatureStatus
import me.dartcv.nuke.feature.api.runtime.OptionValues
import me.dartcv.nuke.host.storage.BootGuard
import me.dartcv.nuke.host.storage.ConfigStore
import me.dartcv.nuke.host.storage.FailureStore
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.query.QuerySession
import me.dartcv.nuke.query.QueryStatus
import me.dartcv.nuke.query.ScanState
import me.dartcv.nuke.runtime.config.FeatureSettings
import me.dartcv.nuke.runtime.config.ModuleConfig
import me.dartcv.nuke.runtime.diagnostics.FailureRecord
import me.dartcv.nuke.runtime.diagnostics.FailureRecorder
import me.dartcv.nuke.runtime.diagnostics.LockReason
import me.dartcv.nuke.runtime.diagnostics.OwnerType
import me.dartcv.nuke.runtime.log.Log
import me.dartcv.nuke.ui.bridge.BridgeError
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The module.* management endpoints (docs/05 section 1). Calls block and must not come from the main thread; [onMain]
 * runs its argument there and waits, after the config listeners that were posted before it.
 */
internal class ManagementEndpoints(
    private val features: FeatureManager,
    private val config: ConfigStore,
    private val failures: FailureStore,
    private val recorder: FailureRecorder,
    private val boot: BootGuard,
    private val safeMode: Boolean,
    private val info: Map<String, Any?>,
    private val onMain: (() -> Unit) -> Unit,
    private val queries: QuerySession,
    private val capabilities: CapabilityHost,
    private val mcp: McpHost,
    private val account: () -> Map<String, Any?>,
    private val peers: () -> List<Map<String, Any?>>,
    /** Pictures of those among them, by their ids, as data URLs. */
    private val pictures: (ids: List<String>) -> Map<String, String>,
    /** What a feature, by its id, did on its own. */
    private val records: (id: String) -> RecordBook,
    private val files: OptionFiles,
    private val rescan: () -> Unit,
    private val settings: UiSettings,
    /** The parts of the diagnostics report that are not about the module, by name. */
    private val facts: () -> Map<String, Any?>,
    private val log: () -> String,
    /** Puts a diagnostics report where other apps see it and tells where. */
    private val saveReport: (Map<String, Any?>) -> String,
    /** Endpoints that need nothing from here. */
    others: Map<String, Endpoint>,
) {
    private val import = ConfigImport(features)

    val endpoints: Map<String, Endpoint> = mapOf(
        "module.info.get" to read("Version of the module, WeChat and the framework.") { info + mapOf("safeMode" to safeMode) },
        // Not for MCP clients, whose tokens may not cover who the user is.
        "module.account.get" to own(write = false) { account() },
        "module.peers.list" to own(write = false) { mapOf("peers" to peers()) },
        "module.peers.pictures" to own(write = false) { input ->
            mapOf("pictures" to pictures(input.required<JSONArray>("ids").values().map { requireNotNull(it as? String) { "ids must hold strings" } }))
        },
        "module.features.list" to read("Lists the features with their state and options.") { mapOf("features" to features.descriptors.filterNot { it.system }.map(::describe)) },
        // They name friends, so they are not for MCP clients.
        "module.features.records" to own(write = false) { input ->
            mapOf("records" to records(userFeature(input).id).all().map { mapOf("id" to it.id, "time" to it.time, "title" to it.title, "outcome" to it.outcome.name, "detail" to it.detail) })
        },
        "module.features.set" to write("Switches a feature on or off.", """{"type":"object","properties":{"id":{"type":"string"},"enabled":{"type":"boolean"}},"required":["id","enabled"],"additionalProperties":false}""", run = ::setFeature),
        // Not for MCP clients: what a button does may need more than their tokens allow.
        "module.features.run" to own(write = true, run = ::runAction),
        "module.options.set" to write("Sets an option of a feature; module_features_list shows what it takes.", """{"type":"object","properties":{"id":{"type":"string"},"key":{"type":"string"},"value":{}},"required":["id","key","value"],"additionalProperties":false}""", run = ::setOption),
        // Not for MCP clients: it takes a file from where Android's file picker left it. SettingsPage calls it then, and the page itself to remove one.
        "module.options.set_file" to own(write = true, run = ::setFile),
        "module.config.export" to read("Returns the configuration as text.") { mapOf("text" to import.export(config.current)) },
        "module.config.import" to write("Replaces features and settings by an exported configuration.", """{"type":"object","properties":{"text":{"type":"string"}},"required":["text"],"additionalProperties":false}""") { input ->
            val imported = import.parse(input.required<String>("text"))
            config.update { import.merge(it, imported) }
            onMain {}
            emptyMap()
        },
        "module.diagnostics.get" to read("Lists recorded failures with stack traces.") {
            mapOf(
                "failures" to failures.all().map(::describe),
                "safeMode" to safeMode,
                "safeModeNextStart" to boot.peek().safeMode,
            )
        },
        "module.diagnostics.report" to read("Returns a report without personal data.") { report() },
        "module.diagnostics.log" to read("Returns the latest lines of the module's log since WeChat started.") { mapOf("text" to log()) },
        "module.diagnostics.export" to write("Saves the diagnostics report and the module's log as a zip on the phone and tells where. module_diagnostics_report and module_diagnostics_log return the contents.") { mapOf("place" to saveReport(report())) },
        "module.failures.clear" to write("Clears failure records, which puts what they locked back into service.", """{"type":"object","properties":{"ownerType":{"type":"string","enum":["FEATURE","CAPABILITY","EVENT","QUERY","SYSTEM"]},"ownerId":{"type":"string"}},"required":[],"additionalProperties":false}""", run = ::clearFailures),
        "module.data.clear" to own(write = true) {
            // First, so that no token outlives a failure of the rest.
            mcp.reset()
            config.clear()
            settings.clear()
            failures.clear()
            features.descriptors.forEach { d ->
                records(d.id).clear()
                d.options.forEach { if (it.kind == OptionKind.FILE) files.clean(d.id, it.key) }
            }
            recorder.forget()
            boot.setSafeMode(false)
            onMain {
                capabilities.unlock(null)
                features.unlock(null)
            }
            rescan()
            emptyMap()
        },
        "module.queries.get" to read("Tells which code of WeChat was found.") { queries() },
        "module.capabilities.list" to read("Lists capabilities and events with the reasons why some do not work.") { mapOf("capabilities" to capabilities()) },
        "module.queries.rescan" to write("Searches WeChat's code again.") {
            rescan()
            emptyMap()
        },
        "module.safe_mode.set" to write("Switches safe mode for the next start of WeChat.", """{"type":"object","properties":{"on":{"type":"boolean"}},"required":["on"],"additionalProperties":false}""") { input ->
            val on = input.required<Boolean>("on")
            boot.setSafeMode(on)
            mapOf("safeModeNextStart" to on, "restartRequired" to (on != safeMode))
        },
    ) + settings.endpoints + mcp.endpoints + others

    fun list(): JSONArray = endpoints.toJson()

    /** Blocks. */
    fun call(id: String, input: JSONObject): JSONObject {
        endpoints[id]?.let { return it.call(id, input) }
        if (capabilities.ownerType(id) == null) throw BridgeError("NOT_FOUND", "Unknown endpoint: $id")
        // The page may use what other callers may; docs/10 section 5.
        return when (val result = capabilities.dynamic.callJson(id, input, Caller.WebUi).execute()) {
            is CapResult.Ok -> result.value
            is CapResult.Err -> throw BridgeError(result.error.code.name, result.error.message)
        }
    }

    private fun setFeature(input: JSONObject): Map<String, Any?> {
        val d = userFeature(input)
        val enabled = input.required<Boolean>("enabled")
        updateFeature(d.id) { it.copy(enabled = enabled) }
        return describe(d)
    }

    private fun setOption(input: JSONObject): Map<String, Any?> {
        val d = userFeature(input)
        val key = input.required<String>("key")
        val option = option(d, key)
        require(option !is FileOption) { "Only the user can choose a file" }
        // What the caller got instead of the secret, and gives back unchanged.
        if (option is SecretOption && input.opt("value") == HIDDEN) return describe(d)
        val value = OptionValues.toJson(option, OptionValues.parse(option, plain(input.opt("value"))))
        config.setOption(d.id, key, value)
        onMain {}
        return describe(d)
    }

    private fun setFile(input: JSONObject): Map<String, Any?> {
        val d = userFeature(input)
        val key = input.required<String>("key")
        val option = requireNotNull(option(d, key) as? FileOption) { "This option is no file" }
        require(input.has("file")) { "file is missing" }
        val stored = if (input.isNull("file")) "" else {
            val file = File(input.required<String>("file"))
            require(file.length() <= option.maxBytes) { "Larger than ${option.maxBytes shr 10} KiB" }
            files.take(d.id, key, file, input.required("name"))
        }
        updateFeature(d.id) { it.copy(options = it.options + (key to stored)) }
        // Last, so that the option never names a file that is gone.
        files.clean(d.id, key, stored)
        return describe(d)
    }

    private fun option(d: FeatureDescriptor, key: String): Option<*> = features.options(d.id).firstOrNull { it.first.key == key }?.second
        ?: throw BridgeError("NOT_FOUND", "Unknown option: ${d.id}.$key")

    private fun runAction(input: JSONObject): Map<String, Any?> {
        val d = userFeature(input)
        val option = requireNotNull(option(d, input.required("key")) as? ActionOption) { "This option is no button" }
        onMain { if (!features.tap(d.id, option)) throw BridgeError("UNAVAILABLE", "${d.id} is not running") }
        return emptyMap()
    }

    private fun updateFeature(id: String, change: (FeatureSettings) -> FeatureSettings) {
        config.update { it.copy(features = it.features + (id to change(it.features[id] ?: FeatureSettings()))) }
        onMain {}
    }

    private fun userFeature(input: JSONObject): FeatureDescriptor {
        val id = input.required<String>("id")
        val d = features.descriptors.firstOrNull { it.id == id } ?: throw BridgeError("NOT_FOUND", "Unknown feature: $id")
        if (d.system) throw BridgeError("FORBIDDEN", "System features cannot be changed: $id")
        return d
    }

    private fun clearFailures(input: JSONObject): Map<String, Any?> {
        val type = if (input.has("ownerType")) {
            val name = input.required<String>("ownerType")
            requireNotNull(OwnerType.entries.firstOrNull { it.name == name }) { "Unknown ownerType: $name" }
        } else {
            null
        }
        val id = if (input.has("ownerId")) input.required<String>("ownerId") else null
        failures.clear(type, id)
        recorder.forget(type, id)
        onMain {
            when (type) {
                null -> {
                    capabilities.unlock(id)
                    features.unlock(id)
                }
                OwnerType.FEATURE -> features.unlock(id)
                OwnerType.CAPABILITY, OwnerType.EVENT -> {
                    capabilities.unlock(id)
                    features.dependenciesChanged()
                }
                OwnerType.QUERY, OwnerType.SYSTEM -> Unit
            }
        }
        return emptyMap()
    }

    /** docs/11 section 6, as far as the layers exist: no option values, message contents or account numbers. */
    private fun report(): Map<String, Any?> = mapOf(
        "info" to info,
        "safeMode" to safeMode,
    ) + facts() + mapOf(
        "features" to features.descriptors.mapNotNull { d ->
            features.state(d.id).status.takeIf { it != FeatureStatus.AVAILABLE }?.let { mapOf("id" to d.id, "status" to it.name, "reasons" to features.state(d.id).reasons.map { r -> r.subjectId }) }
        },
        "queries" to queries().let { q ->
            val failed = (q["failed"] as List<*>).map { it as Map<*, *> }.map { mapOf("id" to it["id"], "status" to it["status"]) }
            val scan = (q["scan"] as Map<*, *>) + ("error" to (queries.state as? ScanState.Failed)?.error?.substringBefore(':'))
            q + mapOf("failed" to failed, "scan" to scan)
        },
        "capabilities" to capabilities().filter { it["available"] == false }.map { c ->
            mapOf("id" to c["id"], "pending" to c["pending"], "reasons" to (c["reasons"] as List<*>).map { (it as Map<*, *>)["subjectId"] })
        },
        "calls" to capabilities.calls().map { mapOf("time" to it.time, "id" to it.capabilityId, "ms" to it.elapsedMs, "error" to it.code?.name) },
        "failures" to failures.all().map { describe(ReportPrivacy.clean(it)) },
        "mcp" to mcp.report(),
        "enabledFeatures" to features.descriptors.filter { !it.system && features.state(it.id).enabled }.map { it.id }.sorted(),
    )

    private fun describe(d: FeatureDescriptor): Map<String, Any?> {
        // Options first: a feature that cannot be created is locked by reading them.
        val options = features.options(d.id).map { (spec, option) ->
            val value = OptionValues.toJson(option, features.value(d.id, spec, option))
            OptionValues.schema(spec, option) + ("value" to if (option is SecretOption && value != "") HIDDEN else value)
        }
        val state = features.state(d.id)
        return mapOf(
            "id" to d.id,
            "category" to d.category.name.lowercase(),
            "hotToggle" to d.hotToggle,
            "status" to state.status.name,
            "enabled" to state.enabled,
            "installed" to state.installed,
            "restartRequired" to state.restartRequired,
            "options" to options,
            "hasRecords" to !records(d.id).isEmpty,
            "reasons" to state.reasons.map(::describe),
        )
    }

    /** Capabilities and events by id. */
    private fun capabilities(): List<Map<String, Any?>> =
        (capabilities.contracts.map { it.id to it.risk } + capabilities.events.map { it.id to it.risk }).sortedBy { it.first }.map { (id, risk) ->
            val state = capabilities.state(id)
            mapOf(
                "id" to id,
                "kind" to capabilities.ownerType(id)?.name,
                "risk" to risk.name,
                "available" to state.isAvailable,
                "pending" to state.isPending,
                "reasons" to state.reasons.map(::describe),
            )
        }

    private fun queries(): Map<String, Any?> {
        val results = queries.store.snapshot()
        val entries = queries.ids.associateWith { results.entry(it).status }
        val scan = queries.state
        return mapOf(
            "identity" to queries.identity,
            "total" to entries.size,
            "ok" to entries.values.count { it == QueryStatus.OK },
            "pending" to entries.values.count { it == QueryStatus.PENDING },
            "failed" to entries.filterValues { it != QueryStatus.OK && it != QueryStatus.PENDING }.map { (id, status) ->
                mapOf("id" to id, "status" to status.name, "reasons" to results.reasons(id).map(::describe))
            },
            // System features are not in the list, but may gain from a restart as well.
            "restartRequired" to features.descriptors.any { features.state(it.id).restartRequired },
            "scan" to mapOf(
                "state" to when (scan) {
                    ScanState.Idle -> "IDLE"
                    is ScanState.Running -> "RUNNING"
                    is ScanState.Finished -> "FINISHED"
                    is ScanState.Failed -> "FAILED"
                },
                "done" to ((scan as? ScanState.Running)?.done ?: 0),
                "total" to ((scan as? ScanState.Running)?.total ?: 0),
                "error" to (scan as? ScanState.Failed)?.error,
            ),
        )
    }

    private fun describe(r: LockReason): Map<String, Any?> = mapOf("kind" to r.kind.name, "subjectId" to r.subjectId, "detail" to r.detail)

    private fun describe(r: FailureRecord): Map<String, Any?> = mapOf(
        "ownerType" to r.ownerType.name,
        "ownerId" to r.ownerId,
        "phase" to r.phase.name,
        "errorClass" to r.errorClass,
        "message" to r.message,
        "stackTrace" to r.stackTrace,
        "timestamp" to r.timestamp,
        "hostVersion" to r.hostVersion,
        "hostIdentity" to r.hostIdentity,
        "loader" to r.loader.name,
        "moduleBuild" to r.moduleBuild,
        "process" to r.process,
    )

    private fun read(summary: String, run: (JSONObject) -> Map<String, Any?>) = Endpoint(false, Audience.ADMIN, summary, NOTHING, run)

    private fun write(summary: String, input: String = NOTHING, run: (JSONObject) -> Map<String, Any?>) = Endpoint(true, Audience.ADMIN, summary, input, run)

    /** Not for MCP: it would take away the token that asked for it. */
    private fun own(write: Boolean, run: (JSONObject) -> Map<String, Any?>) = Endpoint(write, Audience.UI_ONLY, "", NOTHING, run)

    private companion object {
        const val NOTHING = """{"type":"object","additionalProperties":false}"""

        /** Stands for a secret that is set. */
        const val HIDDEN = "••••••••"
    }
}
