package me.dartcv.nuke.capability.impl

import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.HandlerThread
import me.dartcv.nuke.capability.spi.Bootstrappable
import me.dartcv.nuke.capability.spi.EventSink
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.runtime.annotation.Stage
import me.dartcv.nuke.runtime.hook.HookService

/** What one handler or event source may ask for in its constructor, bound to its own id (docs/05 section 8). */
class HandlerServices(
    val hooks: HookService,
    /** Limited to the queries in @Requires and @Optional. */
    val queries: QueryResults,
    val host: HostServices,
    private val sinks: (Event<*>) -> EventSink<*>,
) {
    @Suppress("UNCHECKED_CAST") // The sink of an event takes what the event carries.
    fun <E : Any> sink(event: Event<E>): EventSink<E> = sinks(event) as EventSink<E>
}

/** Ids of queries and contracts from @Requires and @Optional. */
class Needs(val queries: List<String>, val optionalQueries: List<String>, val contracts: List<String>, val optionalContracts: List<String>)

/** Generated for each @CapabilityHandler class. */
class HandlerDescriptor(
    val id: String,
    val thread: HandlerThread,
    val stage: Stage,
    val needs: Needs,
    private val factory: (HandlerServices) -> Handler<*, *>,
) {
    fun create(services: HandlerServices): Handler<*, *> = factory(services)
}

/** Generated for each @EventSource class. */
class EventSourceDescriptor(val id: String, val stage: Stage, val needs: Needs, private val factory: (HandlerServices) -> Bootstrappable) {
    fun create(services: HandlerServices): Bootstrappable = factory(services)
}
