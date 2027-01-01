package me.dartcv.nuke.feature.api.runtime

import me.dartcv.nuke.feature.api.ActionOption
import me.dartcv.nuke.feature.api.FeatureDescriptor
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FileOption
import me.dartcv.nuke.feature.api.Option
import me.dartcv.nuke.feature.api.OptionSpec
import me.dartcv.nuke.query.QuerySnapshot
import me.dartcv.nuke.query.QueryStatus
import me.dartcv.nuke.query.QueryStore
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Stage
import me.dartcv.nuke.runtime.config.ModuleConfig
import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import me.dartcv.nuke.runtime.diagnostics.LockReason
import me.dartcv.nuke.runtime.hook.HookService
import java.io.File

/** docs/11 section 2. */
enum class FeatureStatus {
    AVAILABLE, PENDING, DISABLED, LOCKED_QUERY, LOCKED_DEPENDENCY, LOCKED_FAILURE, SAFE_MODE, NOT_IN_PROCESS,
}

/** [reasons] lead from the first missing query, capability or event to the root of the problem. */
data class FeatureState(
    val status: FeatureStatus,
    val enabled: Boolean,
    val installed: Boolean,
    val restartRequired: Boolean,
    val reasons: List<LockReason> = emptyList(),
)

/**
 * Installs this process's features stage by stage, follows their switches and stops the ones that fail (docs/07
 * sections 3 to 5). System features always run: no switch, failure or safe mode turns them off.
 */
class FeatureManager(
    val descriptors: List<FeatureDescriptor>,
    private val process: ProcessKind?,
    private val safeMode: Boolean,
    private val hooks: (owner: String) -> HookService,
    private val config: () -> ModuleConfig,
    private val queries: QueryStore,
    private val contracts: ContractAccess,
    private val surroundings: Surroundings,
    private val onFailure: (id: String, phase: FailurePhase, error: Throwable) -> Unit,
) {
    private class Instance(val entry: FeatureEntry, val options: List<Option<*>>)

    private val byId = descriptors.associateBy { it.id }

    // Guards the collections only; feature code never runs while it is held.
    private val lock = Any()
    private val instances = HashMap<String, Instance>()
    private val scopes = HashMap<String, ActiveScope>()
    private val locked = HashSet<String>()
    private val reached = HashSet<Stage>()

    // Those that could not start with what was scanned so far. They are PENDING for as long as something optional is.
    private val waiting = HashSet<String>()

    // Features on since the host started; for those of another process this tells whether they run there.
    private val onSinceStart = byId.keys.filterTo(HashSet(), ::isEnabled)

    /** Keeps [ids] off until [unlock]; at startup these are the features with failure records. */
    fun lock(ids: Set<String>) {
        synchronized(lock) { locked += ids.filterNot(::isSystem) }
    }

    /** Main thread. */
    fun install(stage: Stage) {
        synchronized(lock) { reached += stage }
        for (d in descriptors) if (d.stage == stage) startIfWanted(d)
    }

    /** Main thread. Applies switches, then tells every running feature. */
    fun configChanged() {
        synchronized(lock) { onSinceStart.removeAll { !isEnabled(it) } }
        applySwitches()
        for ((id, scope) in synchronized(lock) { scopes.toMap() }) {
            scope.configChanged { onFailure(id, FailurePhase.EVENT_DELIVERY, it) }
        }
    }

    /** Main thread. Hot features start whose queries, capabilities and events now all work; those that lost one stop. */
    fun dependenciesChanged() = applySwitches()

    /** Any thread. Stops the feature for the rest of this process; the caller has recorded the failure. */
    fun callbackFailed(id: String) {
        if (isSystem(id) || id !in byId) return
        val scope = synchronized(lock) {
            locked += id
            scopes.remove(id)
        }
        scope?.close()
    }

    /** Main thread. Lifts the lock of [id], or of every feature; hot features start again at once. */
    fun unlock(id: String?) {
        synchronized(lock) { if (id == null) locked.clear() else locked -= id }
        applySwitches()
    }

    fun state(id: String): FeatureState {
        val d = descriptor(id)
        val results = queries.snapshot()
        val status = status(d, results)
        val enabled = d.system || isEnabled(id)
        val scope = synchronized(lock) { scopes[id] }
        val installed = scope != null
        val restart = when (status) {
            FeatureStatus.SAFE_MODE, FeatureStatus.LOCKED_FAILURE, FeatureStatus.LOCKED_QUERY, FeatureStatus.LOCKED_DEPENDENCY,
            FeatureStatus.PENDING,
            -> false
            FeatureStatus.NOT_IN_PROCESS -> !d.system && !d.hotToggle && enabled && synchronized(lock) { id !in onSinceStart }
            else -> !d.hotToggle && synchronized(lock) { d.stage in reached } && enabled != installed ||
                // A scan found something that the running feature could not use when it started.
                scope != null && d.optional.any { scope.basis.entry(it).status != QueryStatus.OK && results.entry(it).status == QueryStatus.OK } ||
                scope != null && d.optionalContracts.any { it !in scope.basisContracts && contracts.state(it).isAvailable }
        }
        val reasons = when (status) {
            FeatureStatus.LOCKED_QUERY, FeatureStatus.LOCKED_DEPENDENCY, FeatureStatus.PENDING ->
                missingQuery(d, results)?.let(results::reasons) ?: missingContract(d)?.reasons.orEmpty()
            else -> emptyList()
        }
        return FeatureState(status, enabled, installed, restart, reasons)
    }

    /** Main thread. The user tapped [option], a button of the feature [id]. False while the feature does not run. */
    fun tap(id: String, option: ActionOption): Boolean {
        val scope = synchronized(lock) { scopes[id] } ?: return false
        scope.tap(option)
        return true
    }

    /** The options of [id] with their defaults and limits; empty when the feature cannot be created. */
    fun options(id: String): List<Pair<OptionSpec, Option<*>>> {
        val d = descriptor(id)
        return try {
            d.options.zip(instance(d).options)
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            onFailure(id, FailurePhase.INSTALL, t)
            callbackFailed(id)
            emptyList()
        }
    }

    /** What [option], one of [options], of the feature [id] is set to. */
    fun value(id: String, spec: OptionSpec, option: Option<*>): Any? {
        val value = OptionValues.read(option, config().features[id]?.options.orEmpty(), spec.key)
        return if (option is FileOption && value is File) surroundings.folder(id).resolve(value).takeIf(File::isFile) else value
    }

    /** Switching off always stops a feature at once; only hot features start without a restart (docs/07 section 5). */
    private fun applySwitches() {
        for (d in descriptors) {
            if (!synchronized(lock) { d.stage in reached }) continue
            val scope = synchronized(lock) { scopes[d.id] }
            if (scope == null) {
                if (d.hotToggle) startIfWanted(d)
            } else if (!shouldRun(d, queries.snapshot())) {
                synchronized(lock) { scopes -= d.id }
                scope.close()
            }
        }
    }

    /** The feature keeps the results that this decision was based on, whatever is published later. */
    private fun startIfWanted(d: FeatureDescriptor) {
        val results = queries.snapshot()
        if (shouldRun(d, results)) start(d, results)
    }

    private fun start(d: FeatureDescriptor, results: QuerySnapshot) {
        if (synchronized(lock) { d.id in scopes }) return
        var scope: ActiveScope? = null
        try {
            val instance = instance(d)
            scope = ActiveScope(
                d, contracts, hooks(d.id), results, results.resultsFor(d.id, d.requires + d.optional),
                surroundings, { read(d, instance, it) }, { option, value -> write(d, instance, option, value) },
                { onFailure(d.id, FailurePhase.EVENT_DELIVERY, it) }, { onFailure(d.id, FailurePhase.UNINSTALL, it) },
            )
            // Registered first, so that a callback failing during install finds the scope to close.
            synchronized(lock) { scopes[d.id] = scope }
            with(instance.entry) { scope.install() }
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
            // A scope closed by callbackFailed makes the rest of install fail; that failure is already recorded.
            val isRecorded = scope?.isClosed == true
            // Without any of several optional queries a feature may give up. That says nothing before all of them were scanned.
            val waits = !isRecorded && !d.system && optionalToScan(d, results) != null
            if (!isRecorded && !waits) onFailure(d.id, FailurePhase.INSTALL, t)
            synchronized(lock) {
                scopes -= d.id
                if (waits) waiting += d.id else if (!d.system) locked += d.id
            }
            scope?.close()
        }
    }

    private fun instance(d: FeatureDescriptor): Instance {
        synchronized(lock) { instances[d.id] }?.let { return it }
        val entry = d.create()
        val created = Instance(entry, d.options(entry))
        return synchronized(lock) { instances.getOrPut(d.id) { created } }
    }

    private fun read(d: FeatureDescriptor, instance: Instance, option: Option<*>): Any? = value(d.id, spec(d, instance, option), option)

    private fun write(d: FeatureDescriptor, instance: Instance, option: Option<*>, value: Any?) {
        val json = OptionValues.toJson(option, value)
        OptionValues.parse(option, json) // Refuses what the page could not set either.
        surroundings.setOption(d.id, spec(d, instance, option).key, json)
    }

    private fun spec(d: FeatureDescriptor, instance: Instance, option: Option<*>): OptionSpec {
        val index = instance.options.indexOfFirst { it === option }
        require(index >= 0) { "Not an option of ${d.id}" }
        return d.options[index]
    }

    private fun status(d: FeatureDescriptor, results: QuerySnapshot): FeatureStatus = when {
        process == null || process !in d.processes -> FeatureStatus.NOT_IN_PROCESS
        d.system -> FeatureStatus.AVAILABLE
        safeMode -> FeatureStatus.SAFE_MODE
        synchronized(lock) { d.id in locked } -> FeatureStatus.LOCKED_FAILURE
        else -> queryStatus(d, results) ?: contractStatus(d) ?: if (isEnabled(d.id)) FeatureStatus.AVAILABLE else FeatureStatus.DISABLED
    }

    /** Asks for the switch first, so that queries of features that are off are not resolved at startup. */
    private fun shouldRun(d: FeatureDescriptor, results: QuerySnapshot): Boolean =
        (d.system || isEnabled(d.id)) && status(d, results) == FeatureStatus.AVAILABLE

    private fun queryStatus(d: FeatureDescriptor, results: QuerySnapshot): FeatureStatus? {
        val missing = missingQuery(d, results) ?: return null
        return if (results.entry(missing).status == QueryStatus.PENDING) FeatureStatus.PENDING else FeatureStatus.LOCKED_QUERY
    }

    /** The first required query that failed, else the first one still to be run. */
    private fun missingQuery(d: FeatureDescriptor, results: QuerySnapshot): String? {
        val missing = d.requires.filter { results.entry(it).status != QueryStatus.OK }
        return missing.firstOrNull { results.entry(it).status != QueryStatus.PENDING } ?: missing.firstOrNull()
            ?: if (synchronized(lock) { d.id in waiting }) optionalToScan(d, results) else null
    }

    private fun optionalToScan(d: FeatureDescriptor, results: QuerySnapshot): String? =
        d.optional.firstOrNull { results.entry(it).status == QueryStatus.PENDING }

    private fun contractStatus(d: FeatureDescriptor): FeatureStatus? =
        missingContract(d)?.let { if (it.isPending) FeatureStatus.PENDING else FeatureStatus.LOCKED_DEPENDENCY }

    /** The first required capability or event that is locked, else the first one waiting for a scan. */
    private fun missingContract(d: FeatureDescriptor): ContractState? {
        val missing = d.requiredContracts.map(contracts::state).filterNot { it.isAvailable }
        return missing.firstOrNull { !it.isPending } ?: missing.firstOrNull()
    }

    private fun isEnabled(id: String): Boolean = config().features[id]?.enabled ?: (byId[id]?.defaultEnabled == true)

    private fun isSystem(id: String): Boolean = id.startsWith(FeatureDescriptor.SYSTEM_PREFIX)

    private fun descriptor(id: String): FeatureDescriptor = requireNotNull(byId[id]) { "Unknown feature: $id" }
}
