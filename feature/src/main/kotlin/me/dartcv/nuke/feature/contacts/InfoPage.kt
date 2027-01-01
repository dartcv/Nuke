package me.dartcv.nuke.feature.contacts

import android.app.Activity
import android.content.Context
import android.widget.BaseAdapter
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.InfoPageQueries
import java.lang.reflect.Constructor
import java.lang.reflect.Method

/** The page about the person or group with this [id]. [group] is the one from whose members the user came to a person. */
internal class InfoPage(val activity: Activity, val id: String, val group: String?) {
    val isGroup: Boolean get() = group == id

    /** A person among the members of [group]. */
    val isMember: Boolean get() = group != null && !isGroup
}

/** A row that a feature has put on such a page. */
internal class InfoRow(val page: InfoPage, private val write: (String) -> Unit) {
    /** Main thread. Shows [value] at the end of the row. */
    fun show(value: String) = write(value)
}

/**
 * Adds a row to the page about a person and to that about a group. [title] is a string of the module and tells the row from
 * others. [value] says what stands at its end; null leaves the row out. [onTap] runs on the main thread. A feature that uses this
 * names all of [InfoPageQueries] in @Requires.
 */
internal fun FeatureScope.addToInfoPage(title: Int, value: (InfoPage) -> String?, onTap: (InfoRow) -> Unit) {
    val insert = queries.method(InfoPageQueries.Insert)
    val list = insert.declaringClass
    val context = list.instanceFields { it == Context::class.java }.single()
    val rows = RowMembers(queries.constructor(InfoPageQueries.NewRow))
    val find = list.declaredMethods.single { it.returnType == rows.type && it.parameterTypes.contentEquals(arrayOf(String::class.java)) }
    // One looks among all rows and one among those that are shown, where a row is never further down.
    val places = list.declaredMethods.filter { it.returnType == Int::class.javaPrimitiveType && it.parameterTypes.contentEquals(arrayOf(String::class.java)) }
    val key = "nuke_$title"

    before(InfoPageQueries.Refresh) {
        val page = pageOf(context.get(receiver) as? Activity ?: return@before) ?: return@before
        // WeChat empties the page and fills it anew from time to time.
        if (Members.invoke(find, receiver, key) != null) return@before
        val above = places.maxOf { Members.invoke(it, receiver, if (page.isGroup) LAST_OF_GROUP else LAST_OF_PERSON) as Int }
        if (above < 0) return@before
        val row = rows.create(page.activity, Strings.get(title), value(page) ?: return@before)
        Members.invoke(queries.method(InfoPageQueries.SetKey), row, key)
        Members.invoke(insert, receiver, row, above + 1)
    }
    before(InfoPageQueries.Tapped) {
        val adapter = args[0] as BaseAdapter
        val row = args[1] ?: return@before
        if (Members.invoke(find, adapter, key) !== row) return@before
        returnEarly(null)
        val page = pageOf(context.get(adapter) as Activity) ?: return@before
        onTap(InfoRow(page) { text ->
            rows.setValue(row, text)
            adapter.notifyDataSetChanged()
        })
    }
}

/** What a row is made with. Its title and what stands at its end are set alike, and only the latter can be read again. */
private class RowMembers(private val new: Constructor<*>) {
    val type: Class<*> = new.declaringClass
    private val setters = type.declaredMethods.filter { it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(CharSequence::class.java)) }
    private val value = type.declaredMethods.single { it.returnType == CharSequence::class.java && it.parameterCount == 0 }
    private var valueSetter: Method? = null

    fun create(context: Context, title: String, value: String): Any {
        val row = new.newInstance(context)
        val setter = valueSetter ?: setters.first { Members.invoke(it, row, value); Members.invoke(this.value, row) != null }.also { valueSetter = it }
        setValue(row, value)
        Members.invoke(setters.single { it != setter }, row, title)
        return row
    }

    fun setValue(row: Any, value: String) {
        Members.invoke(checkNotNull(valueSetter), row, value)
    }
}

/** How the person was added, and how they came into the group. WeChat hides what it does not know, and the row stays in its place. */
private const val LAST_OF_PERSON = "contact_info_invite_source"

/** Since when the user is in the group. */
private const val LAST_OF_GROUP = "room_join_time"

private fun FeatureScope.pageOf(activity: Activity): InfoPage? {
    fun extra(name: String) = activity.intent?.getStringExtra(name)?.ifEmpty { null }
    if (queries.clazz(InfoPageQueries.PersonPage).isInstance(activity)) return extra("Contact_User")?.let { InfoPage(activity, it, extra("Contact_ChatRoomId")) }
    if (queries.clazz(InfoPageQueries.GroupPage).isInstance(activity)) return extra("RoomInfo_Id")?.let { InfoPage(activity, it, it) }
    return null
}
