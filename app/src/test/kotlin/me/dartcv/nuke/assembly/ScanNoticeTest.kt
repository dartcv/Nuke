package me.dartcv.nuke.assembly

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanNoticeTest {
    private val shown = mutableListOf<Pair<String, ScanNotice.Content>>()
    private val ending = mutableSetOf<String>()
    private val content = ScanNotice.Content(ok = 3, failed = 1, restart = true)
    private val notice = ScanNotice<String>({ it !in ending }) { activity, c -> shown += activity to c }

    @Test fun showsOnTheVisibleActivity() {
        notice.resumed("main")
        assertEquals(0, shown.size)
        notice.finished(content)
        assertEquals(listOf("main" to content), shown)
    }

    @Test fun waitsForTheNextActivity() {
        notice.resumed("main")
        notice.paused("main")
        notice.finished(content)
        assertEquals(0, shown.size)
        notice.resumed("chat")
        assertEquals(listOf("chat" to content), shown)
    }

    @Test fun skipsAnActivityThatIsEnding() {
        ending += "main"
        notice.resumed("main")
        notice.finished(content)
        notice.resumed("chat")
        assertEquals(listOf("chat"), shown.map { it.first })
    }

    @Test fun showsOnce() {
        notice.resumed("main")
        repeat(2) { notice.finished(content) }
        notice.resumed("chat")
        assertEquals(1, shown.size)
    }

    /** Android resumes the next Activity before the previous one's late callbacks arrive. */
    @Test fun aLatePauseOfAnotherActivityDoesNotCount() {
        notice.resumed("main")
        notice.resumed("chat")
        notice.paused("main")
        notice.finished(content)
        assertEquals(listOf("chat"), shown.map { it.first })
    }

    @Test fun recheckShowsWhatWasHeldBack() {
        var allowed = false
        val held = ScanNotice<String>({ allowed }) { activity, c -> shown += activity to c }
        held.resumed("main")
        held.finished(content)
        assertEquals(0, shown.size)
        allowed = true
        held.recheck()
        assertEquals(listOf("main" to content), shown)
    }
}
