package me.dartcv.nuke.feature.common

import android.annotation.SuppressLint
import android.content.Context
import java.lang.reflect.Field
import java.lang.reflect.Modifier

/** The fields that each object of this class has beside those of the classes it extends, if their type [fits]. */
internal fun Class<*>.instanceFields(fits: (Class<*>) -> Boolean): List<Field> =
    declaredFields.filter { !Modifier.isStatic(it.modifiers) && fits(it.type) }.onEach { it.isAccessible = true }

/** The id of WeChat's drawable "icons_[name]". It keeps the names of its drawables; 0 where it has dropped one. */
@SuppressLint("DiscouragedApi")
internal fun Context.hostIcon(name: String): Int = resources?.getIdentifier("icons_$name", "drawable", packageName) ?: 0

/**
 * WeChat's colour [name] as it is now: by night, and with the colours of a feature that changes them. It keeps the names of the
 * colours that its pages share; [otherwise] stands in for one that it has dropped.
 */
@SuppressLint("DiscouragedApi")
internal fun Context.hostColor(name: String, otherwise: Int): Int =
    resources?.getIdentifier(name, "color", packageName)?.takeIf { it != 0 }?.let(::getColor) ?: otherwise

internal fun Context.filledIcon(name: String): Int = hostIcon("filled_$name")

/** What a listener of WeChat's works for: it is made from a lambda in an object of [type], which is in its one field of that type. */
internal fun ownerOf(listener: Any, type: Class<*>): Any {
    val field = listener.javaClass.declaredFields.single { type.isAssignableFrom(it.type) }
    return checkNotNull(field.apply { isAccessible = true }.get(listener))
}
