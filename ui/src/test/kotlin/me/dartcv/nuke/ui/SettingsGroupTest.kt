package me.dartcv.nuke.ui

import android.app.Activity
import android.content.ContextWrapper
import android.content.res.Resources
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI
import com.tencent.mm.plugin.setting.ui.setting_new.settings.SettingAdditionHeaderSearch
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Method

/** The views of android.jar remember nothing, so these keep what the group looks at. */
class SettingsGroupTest {
    @Suppress("DEPRECATION") // The only constructor.
    private object Texts : Resources(null, null, null) {
        override fun getString(id: Int): String = if (id == R.string.settings_group) "Plugins" else "Nuke"
    }

    private open class Box(vararg views: View) : FrameLayout(ContextWrapper(null)) {
        private val views = views.toList()
        var tap: OnClickListener? = null
        override fun getChildCount() = views.size
        override fun getChildAt(index: Int) = views[index]
        override fun setOnClickListener(listener: OnClickListener?) = Unit.also { tap = listener }
    }

    private class Text(private val viewId: Int = View.NO_ID) : TextView(null) {
        var shown: CharSequence? = null
        var visible = View.GONE
        override fun getId() = viewId
        override fun setText(text: CharSequence?, type: BufferType?) = Unit.also { shown = text }
        override fun setVisibility(visibility: Int) = Unit.also { visible = visibility }
    }

    private class SearchBox : View(null) { override fun getId() = SEARCH }

    /** The item with the search box. WeChat finds the box by its id, and it is the item itself. */
    private class Item : RelativeLayout(null) {
        val views = ArrayList<View>()
        override fun getId() = BOX
        override fun getChildCount() = views.size
        override fun getChildAt(index: Int) = views[index]
        override fun addView(child: View, params: ViewGroup.LayoutParams?) {
            assertTrue("$params", params is RelativeLayout.LayoutParams)
            views += child
        }

        /** What WeChat does each time the item comes on the screen. */
        fun fill() {
            views.clear()
            views += SearchBox()
        }
    }

    /** A setting: the heading that only the first of a group shows, then what is tapped. */
    private class Row {
        val heading = Text()
        val title = Text(android.R.id.title)
        val body = Box(Text(android.R.id.summary), Box(title))
        val view = Box(heading, body)
    }

    private val rows = ArrayList<Row>()
    private val made = ArrayList<Int>()
    private val item = Item()
    private val list = RecyclerView(null)
    private val holder = RecyclerView.Holder(item).apply { mOwnerRecyclerView = list }
    private val activity = MainSettingsUI()
    private val search = SettingAdditionHeaderSearch(activity)

    private val hooked = ArrayList<Method>()
    private var filled: ((Any, Any, Int) -> Unit)? = null
    private val opened = ArrayList<Activity>()
    private val failures = ArrayList<Throwable>()
    private val entry = SettingsEntry.GroupOnPage({ method, action -> hooked += method; filled = action }, { opened += it }) { failures += it }

    @Before fun texts() = Strings.install(Texts)

    @Before fun settings() = list.setAdapter(RecyclerView.Adapter(listOf(6, 1, 1, 2)) { kind ->
        made += kind
        if (kind == 6) Item() else Row().also { rows += it }.view
    })

    /** WeChat shows the item, and the Hook runs after it. */
    private fun show() {
        item.fill()
        filled!!(search, holder, BOX)
    }

    @Test fun theGroupStandsUnderTheSearchBox() {
        entry.onCreated(activity)
        show()
        val row = rows.single()
        assertEquals("rows of the first kind with a title", listOf(6, 1), made)
        assertEquals(2, item.views.size)
        assertTrue(item.views[0] is SearchBox)
        assertSame(row.view, item.views[1])
        assertEquals("Plugins", row.heading.shown)
        assertEquals(View.VISIBLE, row.heading.visible)
        assertEquals("Nuke", row.title.shown)
        assertNull("the heading is no button", row.view.tap)
        row.body.tap!!.onClick(row.body)
        assertEquals(listOf<Activity>(activity), opened)
        assertEquals(emptyList<Throwable>(), failures)
    }

    /** The item is emptied when it scrolled away and comes back. */
    @Test fun theGroupComesBackWithTheSearchBox() {
        entry.onCreated(activity)
        repeat(3) { show() }
        assertEquals(2, item.views.size)
        assertSame(rows.last().view, item.views[1])
        assertEquals(emptyList<Throwable>(), failures)
    }

    @Test fun whatFillsTheItemIsHookedOnce() {
        repeat(2) { entry.onCreated(activity) }
        assertEquals(listOf("x8"), hooked.map { it.name })
    }

    @Test fun otherPagesAreLeftAlone() {
        entry.onCreated(Activity())
        assertEquals(emptyList<Method>(), hooked)
        assertEquals(emptyList<Throwable>(), failures)
    }

    @Test fun anotherShapeFailsOnceAndLeavesTheItemAlone() {
        list.setAdapter(RecyclerView.Adapter(listOf(1)) { Box(Text()) })
        entry.onCreated(activity)
        repeat(2) { show() }
        assertEquals(1, failures.size)
        assertEquals(1, item.views.size)
    }

    @Test fun otherShapesAreRefused() {
        fun refused(holder: RecyclerView.Holder = this.holder, box: Int = BOX) {
            assertThrows(NoSuchElementException::class.java) { SettingsGroup.add(holder, box, "Plugins", "Nuke") {} }
        }
        item.fill()
        refused(box = BOX + 1)
        refused(RecyclerView.Holder(item)) // Of no list.
        list.setAdapter(RecyclerView.Adapter(listOf(1)) { Box(Box(Text(android.R.id.title))) }) // Without a heading.
        refused()
        list.setAdapter(RecyclerView.Adapter(listOf(1)) { Box(Text(android.R.id.title)) })
        refused()
        settings()
        item.views += View(null) // WeChat put something there itself, or did not empty it.
        refused()
        item.views.clear()
        refused()
    }

    /** Its name is obfuscated. */
    @Test fun theMethodIsKnownByItsParameters() {
        assertEquals("x8", SettingsGroup.filler(javaClass.classLoader!!).name)
        assertThrows(ClassNotFoundException::class.java) { SettingsGroup.filler(object : ClassLoader(null) {}) }
    }

    private companion object {
        const val BOX = 7
        const val SEARCH = 8
    }
}
