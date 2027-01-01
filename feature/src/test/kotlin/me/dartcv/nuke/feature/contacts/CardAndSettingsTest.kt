package me.dartcv.nuke.feature.contacts

import android.app.Activity
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.RelativeLayout
import android.widget.TextView
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.InfoPageQueries
import me.dartcv.nuke.query.defs.ProfileQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CardAndSettingsTest {
    class SettingsPage : Activity()
    class Rows(@Suppress("unused") private val context: Context, vararg keys: String) {
        @JvmField val hidden = hashSetOf(*keys)
        fun refresh() = Unit
    }

    @Test fun `only the settings of a person get their rows`() {
        val refresh = Rows::class.java.getMethod("refresh")
        val scope = FakeScope(mapOf(InfoPageQueries.Refresh to refresh, InfoPageQueries.SettingsPage to SettingsPage::class.java)).install(HiddenSettings)
        fun hidden(page: Activity) = Rows(page, "setting_star", "setting_delete", "clear_chatbot_msg").also { scope.call(refresh, receiver = it) }.hidden
        assertEquals(setOf("clear_chatbot_msg"), hidden(SettingsPage()))
        assertEquals(3, hidden(Activity()).size)
        assertTrue(scope.failures.isEmpty())
    }

    /** Views with what the stubs of Android forget. */
    private class Box(private vararg val views: View) : RelativeLayout(null) {
        private var params: ViewGroup.LayoutParams = LayoutParams(0, 0)
        override fun getChildCount() = views.size
        override fun getChildAt(index: Int) = views[index]
        override fun getLayoutParams() = params
        override fun setLayoutParams(params: ViewGroup.LayoutParams) = Unit.also { this.params = params }
    }

    private class Picture : ImageView(null) {
        private var params: ViewGroup.LayoutParams = RelativeLayout.LayoutParams(0, 0)
        override fun getLayoutParams() = params
        override fun setLayoutParams(params: ViewGroup.LayoutParams) = Unit.also { this.params = params }
    }

    private class Id : TextView(null) {
        private var side = 3
        override fun getGravity() = side
        override fun setGravity(value: Int) = Unit.also { side = value }
    }

    private class Name : View(null) {
        private var side = 3
        fun getGravity() = side
        @Suppress("unused") fun setGravity(value: Int) = Unit.also { side = value }
    }

    class Cards {
        @Suppress("UNUSED_PARAMETER") fun fill(view: View) = Unit
    }

    private val fill = Cards::class.java.getMethod("fill", View::class.java)
    private val cards = FakeScope(mapOf(ProfileQueries.FillCard to fill, ProfileQueries.CardName to Name::class.java)).also { contextOf = { null } }.install(CenterCard)

    @Test fun `the card is in the middle until the feature ends`() {
        val name = Name()
        val id = Id()
        val picture = Picture()
        val lines = Box(Box(name), Box(id))
        val view = Box(Box(Box(picture, lines)))
        val before = listOf(picture.layoutParams, lines.layoutParams)
        fill(view)
        val after = listOf(picture.layoutParams, lines.layoutParams)
        before.zip(after).forEach { (old, new) -> assertNotSame(old, new) }
        assertEquals(listOf(Gravity.CENTER, Gravity.CENTER), listOf(name.getGravity(), id.gravity))
        fill(view)
        assertSame("once", after[0], picture.layoutParams)
        cards.close()
        assertSame(before[0], picture.layoutParams)
        assertSame(before[1], lines.layoutParams)
        assertEquals(listOf(3, 3), listOf(name.getGravity(), id.gravity))
        assertTrue(cards.failures.isEmpty())
    }

    @Test fun `a card that is built in another way stays`() {
        val name = Name()
        fill(Box(Box(name)))
        fill(Box())
        cards.close()
        assertEquals(3, name.getGravity())
        assertTrue(cards.failures.isEmpty())
    }

    private fun fill(view: View) = cards.call(fill, view)
}
