package me.dartcv.nuke.feature.api

import me.dartcv.nuke.query.SingleMethodQuery
import me.dartcv.nuke.runtime.hook.AfterFrame
import me.dartcv.nuke.runtime.hook.BeforeFrame
import me.dartcv.nuke.runtime.hook.CallFrame
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.hook.InterceptFrame
import me.dartcv.nuke.runtime.hook.Outcome
import me.dartcv.nuke.runtime.hook.Subscription
import me.dartcv.nuke.runtime.hook.after
import me.dartcv.nuke.runtime.hook.before
import me.dartcv.nuke.runtime.hook.forceResult
import me.dartcv.nuke.runtime.hook.intercept
import me.dartcv.nuke.runtime.hook.mapResult
import me.dartcv.nuke.runtime.hook.skip
import java.lang.reflect.Executable
import java.lang.reflect.Method

// The verbs of HookService for features (docs/07 section 4): on methods, or on the queries that find them.

fun FeatureScope.before(
    vararg targets: Executable,
    priority: Int = HookService.DEFAULT_PRIORITY,
    callback: BeforeFrame.() -> Unit,
): Subscription = hooks.before(*targets, priority = priority, callback = callback)

fun FeatureScope.before(
    vararg targets: SingleMethodQuery,
    priority: Int = HookService.DEFAULT_PRIORITY,
    callback: BeforeFrame.() -> Unit,
): Subscription = hooks.before(*found(targets), priority = priority, callback = callback)

fun FeatureScope.after(
    vararg targets: Executable,
    priority: Int = HookService.DEFAULT_PRIORITY,
    callback: AfterFrame.() -> Unit,
): Subscription = hooks.after(*targets, priority = priority, callback = callback)

fun FeatureScope.after(
    vararg targets: SingleMethodQuery,
    priority: Int = HookService.DEFAULT_PRIORITY,
    callback: AfterFrame.() -> Unit,
): Subscription = hooks.after(*found(targets), priority = priority, callback = callback)

fun FeatureScope.replace(target: Executable, callback: CallFrame.() -> Outcome): Subscription = hooks.replace(target, callback)

fun FeatureScope.replace(target: SingleMethodQuery, callback: CallFrame.() -> Outcome): Subscription =
    hooks.replace(queries.method(target), callback)

fun FeatureScope.intercept(vararg targets: Executable, callback: InterceptFrame.() -> Outcome): Subscription =
    hooks.intercept(*targets, callback = callback)

fun FeatureScope.intercept(vararg targets: SingleMethodQuery, callback: InterceptFrame.() -> Outcome): Subscription =
    hooks.intercept(*found(targets), callback = callback)

fun FeatureScope.forceResult(target: Executable, value: Any?): Subscription = hooks.forceResult(target, value)

fun FeatureScope.forceResult(target: SingleMethodQuery, value: Any?): Subscription = hooks.forceResult(queries.method(target), value)

fun FeatureScope.forceResult(vararg targets: Executable, value: Any?): Subscription = hooks.forceResult(*targets, value = value)

fun FeatureScope.forceResult(vararg targets: SingleMethodQuery, value: Any?): Subscription = hooks.forceResult(*found(targets), value = value)

fun FeatureScope.skip(vararg targets: Executable): Subscription = hooks.skip(*targets)

fun FeatureScope.skip(vararg targets: SingleMethodQuery): Subscription = hooks.skip(*found(targets))

inline fun <reified T> FeatureScope.mapResult(
    vararg targets: Executable,
    priority: Int = HookService.DEFAULT_PRIORITY,
    crossinline transform: AfterFrame.(T) -> T,
): Subscription = hooks.mapResult<T>(*targets, priority = priority) { transform(it) }

inline fun <reified T> FeatureScope.mapResult(
    vararg targets: SingleMethodQuery,
    priority: Int = HookService.DEFAULT_PRIORITY,
    crossinline transform: AfterFrame.(T) -> T,
): Subscription = hooks.mapResult<T>(*found(targets), priority = priority) { transform(it) }

@PublishedApi
internal fun FeatureScope.found(targets: Array<out SingleMethodQuery>): Array<Method> = Array(targets.size) { queries.method(targets[it]) }
