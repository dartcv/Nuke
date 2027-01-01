package me.dartcv.nuke.feature.contacts

import android.app.Activity
import android.content.Context
import android.view.View
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.query.defs.ProfileQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.ref.WeakReference

class NoProfileLimitsTest {
    class NamePage : Activity()
    class Field(val page: Context) : View(null)
    class Limits(@Suppress("unused") private val field: WeakReference<View>?) {
        @JvmField var least = 2
        @JvmField var most = 32
        fun limit() = Unit
    }

    class StatusPage {
        private val most: Int = listOf(10).first()

        @Suppress("unused") @JvmField var other = 3
        fun most() = most
    }

    class StatusWatcher(@Suppress("unused") private val page: StatusPage) {
        fun afterTextChanged() = Unit
    }

    private val limit = Limits::class.java.getMethod("limit")
    private val typed = StatusWatcher::class.java.getMethod("afterTextChanged")
    private val scope = FakeScope(
        mapOf(
            ProfileQueries.SignaturePage to NamePage::class.java, ProfileQueries.NamePage to NamePage::class.java, ProfileQueries.GroupNamePage to NamePage::class.java,
            ProfileQueries.Limit to limit, ProfileQueries.StatusTyped to typed, ProfileQueries.StatusPage to StatusPage::class.java,
        ),
    )

    @Before fun knowThePages() {
        contextOf = { (it as Field).page }
        scope.install(NoProfileLimits)
    }

    private fun limited(field: View?) = Limits(field?.let(::WeakReference)).also { scope.call(limit, receiver = it) }.let { it.least to it.most }

    @Test fun `only the pages about the user take more`() {
        assertEquals(2 to NoProfileLimits.MOST, limited(Field(NamePage())))
        assertEquals(2 to 32, limited(Field(Activity())))
        assertEquals(2 to 32, limited(null))
        assertTrue(scope.failures.isEmpty())
    }

    @Test fun `the status takes more`() {
        val page = StatusPage()
        scope.call(typed, receiver = StatusWatcher(page))
        assertEquals(NoProfileLimits.MOST, page.most())
        assertTrue(scope.failures.isEmpty())
    }
}
