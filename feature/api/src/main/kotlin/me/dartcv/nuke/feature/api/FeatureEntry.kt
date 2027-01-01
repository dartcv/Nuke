package me.dartcv.nuke.feature.api

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.client.CapabilityClient
import me.dartcv.nuke.capability.client.EventSubscription
import me.dartcv.nuke.query.Query
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.runtime.hook.HookService
import java.io.File

/** A feature's behaviour; the class carries @Feature and its options (docs/07 section 2). */
interface FeatureEntry {
    fun FeatureScope.install()
}

/** What a feature may use while installed (docs/07 section 4). */
interface FeatureScope {
    /** Hooks owned by this feature. */
    val hooks: HookService

    /** This feature's options. */
    val config: FeatureConfig

    /** Results of the queries named in @Requires and @Optional. */
    val queries: QueryResults

    /** Calls the capabilities named in @Requires and @Optional; results that come after the scope closed are dropped. */
    val caps: CapabilityClient

    /** Listens to the events named there. */
    val events: FeatureEvents

    val ui: FeatureUi

    /** [action] runs on the main thread when the user taps the button that [option] is among this feature's options. */
    fun onTap(option: ActionOption, action: () -> Unit)

    /** A folder of this feature's own in WeChat's private storage; it exists. */
    val folder: File

    /** Any thread. Runs [action] on the main thread after [delayMs], unless the scope closes before. */
    fun post(delayMs: Long = 0, action: () -> Unit): Pending

    /** Any thread. Runs [action] on a thread that may wait for files and the network; it is not stopped when the scope closes. */
    fun background(action: () -> Unit)

    /** True once the scope closed, for long work in [background]. */
    val isClosed: Boolean

    /** Whether an @Optional [query] can be used. */
    fun isAvailable(query: Query): Boolean = queries.isAvailable(query)

    /** Whether an @Optional [capability] can be used now. */
    fun isAvailable(capability: Capability<*, *>): Boolean

    /** Whether an @Optional [event] can be heard now. */
    fun isAvailable(event: Event<*>): Boolean

    /** Runs when the scope closes; closing releases everything the feature registered. */
    fun onClose(action: () -> Unit)
}

interface FeatureEvents {
    /** [listener] runs on the event thread until the scope closes. */
    fun <E : Any> subscribe(event: Event<E>, listener: (E) -> Unit): EventSubscription
}
