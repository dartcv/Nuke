package me.dartcv.nuke.capability

import me.dartcv.nuke.runtime.annotation.Stage
import kotlin.reflect.KClass

/** Declares a [Capability]. [id] never changes once released; [summary] is English and read by language models. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class CapabilitySpec(
    val id: String,
    val risk: Risk,
    val summary: String,
    val audience: Audience = Audience.PUBLIC,
    val timeoutMs: Long = 10_000,
)

/** Declares an [Event]. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class EventSpec(val id: String, val risk: Risk, val summary: String)

/** A data class, or a sealed interface of [Variant]s, that gets a JSON codec and a schema. It never holds WeChat objects. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class Model

/** One case of a sealed [Model]; JSON tells the cases apart by the field "type". */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class Variant(val name: String)

/** The schema's description of a property. */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class Doc(val text: String)

/** Bounds of a String's length in code points, or of the size of a List or Map. */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class Size(val min: Int = 0, val max: Int = Int.MAX_VALUE)

/** Inclusive bounds of an Int or a Long. */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class Range(val min: Long = Long.MIN_VALUE, val max: Long = Long.MAX_VALUE)

/** A regular expression that a String must contain a match of; anchor it to cover the whole value. */
@Target(AnnotationTarget.VALUE_PARAMETER)
@Retention(AnnotationRetention.BINARY)
annotation class Pattern(val regex: String)

/** Where a handler runs. */
enum class HandlerThread { CALLER, MAIN, WORKER }

/** Marks the handler of [capability]; [stage] is when a Bootstrappable one installs its hooks. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class CapabilityHandler(
    val capability: KClass<out Capability<*, *>>,
    val thread: HandlerThread = HandlerThread.WORKER,
    val stage: Stage = Stage.EARLY,
)

/** Marks the class that observes WeChat and emits [event]; it is Bootstrappable. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class EventSource(val event: KClass<out Event<*>>, val stage: Stage = Stage.EARLY)
