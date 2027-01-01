package me.dartcv.nuke.host.storage

import me.dartcv.nuke.host.storage.RecordBook.Outcome
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecordBookTest {
    @get:Rule val tmp = TemporaryFolder()
    private var time = 0L
    private val book by lazy { RecordBook(tmp.root) { ++time } }

    private fun shown() = book.all().map { "${it.time} ${it.title} ${it.outcome} ${it.detail}" }

    @Test fun newestFirstAndFinishedLater() {
        assertEquals(true, book.isEmpty)
        val a = book.add("a", Outcome.UNKNOWN)
        val b = book.add("b", Outcome.UNKNOWN, "x")
        book.finish(a, Outcome.DONE, "ok")
        assertEquals(listOf("2 b UNKNOWN x", "1 a DONE ok"), shown())
        assertEquals(2, setOf(a, b).size)
        book.clear()
        assertEquals(listOf(true, 0), listOf(book.isEmpty, book.all().size))
    }

    @Test fun theSameFailureIsThereOnce() {
        for ((title, outcome) in listOf("a" to Outcome.FAILED, "b" to Outcome.FAILED, "a" to Outcome.DONE, "a" to Outcome.DONE, "a" to Outcome.FAILED)) book.add(title, outcome, "no")
        assertEquals(listOf("5 a FAILED no", "4 a DONE no", "3 a DONE no", "2 b FAILED no"), shown())
        book.finish(book.add("b", Outcome.UNKNOWN), Outcome.FAILED, "no")
        assertEquals("6 b FAILED no", shown().first())
        assertEquals(4, book.all().size)
    }

    @Test fun thereAreNotTooMany() {
        repeat(205) { book.add("$it", Outcome.DONE, "x".repeat(400)) }
        assertEquals(listOf(200, "204", 300), listOf(book.all().size, book.all().first().title, book.all().first().detail.length))
    }

    @Test fun damagedRecordsAreNone() {
        for (text in listOf("{", """[{"id":1}]""", """[{"id":1,"time":1,"title":"a","outcome":"x","detail":""}]""")) {
            File(tmp.root, "records.json").writeText(text)
            assertEquals(emptyList<Any>(), book.all())
        }
        book.add("a", Outcome.DONE)
        assertEquals(1, book.all().size)
    }
}
