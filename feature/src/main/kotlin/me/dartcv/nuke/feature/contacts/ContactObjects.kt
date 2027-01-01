package me.dartcv.nuke.feature.contacts

import android.content.Context
import android.content.ContextWrapper
import android.view.View
import java.lang.reflect.Field
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.host.reflect.Members

// WeChat's objects of people and groups. Each has the columns of their table as fields, whose names it keeps.

private const val ID = "field_username"

/** The field in which objects of this class keep such an object; they have only one. */
internal fun Class<*>.contactField(): Field =
    instanceFields { type -> generateSequence(type) { it.superclass }.any { owner -> owner.declaredFields.any { it.name == ID } } }.single()

/** The id of the person or group that [contact] is about. */
internal fun contactId(contact: Any?): String? = contact?.let { Members.fieldOrNull(it, ID) } as String?

/** Replaced in tests, whose views have none. */
internal var contextOf: (View) -> Context? = { it.context }

/** Whether the view belongs to a page of this type. */
internal fun View.isOn(page: Class<*>): Boolean = generateSequence(contextOf(this)) { (it as? ContextWrapper)?.baseContext }.any(page::isInstance)
