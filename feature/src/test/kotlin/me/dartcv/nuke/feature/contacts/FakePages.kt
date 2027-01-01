package me.dartcv.nuke.feature.contacts

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.InfoPageQueries

/** WeChat's rows: a title, and what stands at the end, which alone can be read again. */
open class FakeRow(@Suppress("unused") private val context: Context?) {
    var key: String? = null
        private set
    @JvmField
    var title: CharSequence? = null
    private var end: CharSequence? = null

    @Suppress("unused") fun a(text: CharSequence?) = Unit.also { end = text }
    @Suppress("unused") fun b(text: CharSequence?) = Unit.also { title = text }
    fun c(): CharSequence? = end
    fun d(text: String?) = Unit.also { key = text }
}

/** WeChat's list of them: all in their order, and those that are shown. */
class FakeRows(@Suppress("unused") private val context: Context) : BaseAdapter() {
    val all = ArrayList<FakeRow>()
    private val hidden = HashSet<String>()
    private val shown get() = all.filter { it.key !in hidden }

    fun fill(vararg keys: String) {
        all.clear()
        keys.forEach { key -> all += FakeRow(null).apply { d(key) } }
    }

    fun hide(key: String) = Unit.also { hidden += key }
    @Suppress("unused") fun e(key: String): FakeRow? = all.find { it.key == key }
    @Suppress("unused") fun f(key: String): Int = all.indexOfFirst { it.key == key }
    @Suppress("unused") fun g(key: String): Int = shown.indexOfFirst { it.key == key }
    fun insert(row: FakeRow, place: Int) = all.add(place, row)
    override fun getCount(): Int = shown.size
    override fun getItem(position: Int): Any = shown[position]
    override fun getItemId(position: Int): Long = 0
    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View? = null
    override fun notifyDataSetChanged() = Unit
}

class FakeIntent(private val extras: Map<String, String>) : Intent() {
    override fun getStringExtra(name: String): String? = extras[name]
}

open class FakePage(extras: Map<String, String>) : Activity() {
    private val asked = FakeIntent(extras)
    override fun getIntent(): Intent = asked
    fun tapped(@Suppress("unused") rows: FakeRows, @Suppress("unused") row: FakeRow) = Unit
}

class FakePersonPage(extras: Map<String, String>, @Suppress("unused") private val person: Any? = null) : FakePage(extras)
class FakeGroupPage(extras: Map<String, String>) : FakePage(extras)

object InfoPages {
    val refresh = FakeRows::class.java.getMethod("notifyDataSetChanged")
    private val tapped = FakePage::class.java.getMethod("tapped", FakeRows::class.java, FakeRow::class.java)

    fun results() = mapOf(
        InfoPageQueries.PersonPage to FakePersonPage::class.java,
        InfoPageQueries.GroupPage to FakeGroupPage::class.java,
        InfoPageQueries.NewRow to FakeRow::class.java.getConstructor(Context::class.java),
        InfoPageQueries.SetKey to FakeRow::class.java.getMethod("d", String::class.java),
        InfoPageQueries.Refresh to refresh,
        InfoPageQueries.Insert to FakeRows::class.java.getMethod("insert", FakeRow::class.java, Int::class.java),
        InfoPageQueries.Tapped to tapped,
    )

    fun person(id: String, group: String? = null) = FakePersonPage(listOfNotNull("Contact_User" to id, group?.let { "Contact_ChatRoomId" to it }).toMap())
    fun group(id: String) = FakeGroupPage(mapOf("RoomInfo_Id" to id))

    /** True when the module took the tap and WeChat hears nothing of it. */
    fun tap(scope: FakeScope, rows: FakeRows, row: FakeRow): Boolean {
        var isPassed = false
        scope.call(tapped, rows, row) { isPassed = true }
        return !isPassed
    }
}
