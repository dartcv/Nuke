package me.dartcv.nuke.runtime.annotation

import kotlin.reflect.KClass

/** An object whose nested objects are queries (docs/06 section 2); a query's id is "[name].<object name>". */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class QueryGroup(val name: String)

/** Queries whose results this query's matcher uses; they run first, and this one fails with them. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class DependsOn(vararg val queries: KClass<*>)

/**
 * What a feature, a capability handler or an event source cannot work without: it is locked while one of these is
 * unavailable (docs/06 section 3).
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class Requires(
    val queries: Array<KClass<*>> = [],
    val capabilities: Array<KClass<*>> = [],
    val events: Array<KClass<*>> = [],
)

/** What the same classes use when available; a feature asks FeatureScope.isAvailable first. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class Optional(
    val queries: Array<KClass<*>> = [],
    val capabilities: Array<KClass<*>> = [],
    val events: Array<KClass<*>> = [],
)
