package me.dartcv.nuke.feature.moments

import java.time.ZoneOffset
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.moments.Details.Detail
import me.dartcv.nuke.host.service.StoredPost
import me.dartcv.nuke.query.defs.MomentsQueries
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailsTest {
    private val timeText = HostRow::class.java.getMethod("timeText")
    private val scope = FakeScope(mapOf(MomentsQueries.OfRow to HostRow::class.java.getMethod("toStored"), MomentsQueries.TimeText to timeText)).install(Details)

    private fun line(post: HostPost, vararg shown: Detail) = Details.line(StoredPost(post), "now", shown.toSet(), ZoneOffset.UTC)

    @Test fun tellsWhatIsChosen() {
        val post = HostPost(field_snsId = -1, field_createTime = 86_400)
        assertEquals("now · 1970-01-02 00:00:00", line(post, Detail.TIME, Detail.AGO))
        assertEquals("wxid_a · 18446744073709551615", line(post, Detail.AUTHOR, Detail.ID))
    }

    @Test fun aPostWithoutAnIdHasNone() = assertEquals("now", line(HostPost(field_snsId = 0), Detail.AGO, Detail.ID))

    @Test fun nothingChosenLeavesTheLine() {
        scope.change(Details.shown, emptySet())
        val row = HostRow(HostPost())
        assertEquals("1 hour ago", scope.call(timeText, receiver = row) { row.timeText() })
    }
}
