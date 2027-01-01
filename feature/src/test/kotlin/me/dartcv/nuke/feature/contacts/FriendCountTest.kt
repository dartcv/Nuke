package me.dartcv.nuke.feature.contacts

import android.app.Activity
import android.content.Context
import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.ContactListQueries
import me.dartcv.nuke.query.defs.ConversationListQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FriendCountTest {
    class MainScreen : Activity() {
        companion object {
            @JvmStatic fun current(): MainScreen? = null
        }
    }

    class CountView(val page: Context) : View(null) {
        @Suppress("unused") private var isShown = true
        var isFixed = false
        var count = 0
        fun set(count: Int) {
            isFixed = true
            this.count = count
        }
        @Suppress("UNUSED_PARAMETER") fun measure() = Unit
    }

    private val measure = CountView::class.java.getMethod("measure")
    private val scope = FakeScope(
        mapOf(
            ContactListQueries.CountMeasured to measure,
            ContactListQueries.SetCount to CountView::class.java.getMethod("set", Int::class.java),
            ConversationListQueries.MainScreen to MainScreen::class.java.getMethod("current"),
        ),
    ).install(FriendCount)

    @Before fun knowThePages() {
        contextOf = { (it as CountView).page }
    }

    private fun measured(view: CountView) = view.also { scope.call(measure, receiver = it) }

    @Test fun `shows the number until it ends`() {
        val view = measured(CountView(MainScreen()))
        assertEquals(5000, view.count)
        scope.change(FriendCount.count, 7)
        assertEquals(7, view.count)
        scope.close()
        assertFalse(view.isFixed)
        assertTrue(scope.failures.isEmpty())
    }

    @Test fun `leaves other lists and the numbers of WeChat alone`() {
        assertFalse(measured(CountView(Activity())).isFixed)
        val own = CountView(MainScreen()).apply { set(3) }
        measured(own)
        scope.close()
        assertTrue(own.isFixed)
    }
}
