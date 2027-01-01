package me.dartcv.nuke.host.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class HostDatabaseTest {
    private val database = FakeKernel.database()
    private fun names() = database.select("select name from t where a = ? and b = ?", "1", "2") { it.getString(0) }

    @Test fun readsEveryRowAndClosesTheCursor() {
        var asked: List<Any>? = null
        var closed = 0
        FakeKernel.answer { sql, arguments, type ->
            asked = listOf(sql, arguments.toList(), type)
            rows(listOf("x"), listOf(null), columns = 1) { closed++ }
        }
        assertEquals(listOf("x", null), names())
        assertEquals(listOf("select name from t where a = ? and b = ?", listOf("1", "2"), 0), asked)
        assertEquals(1, closed)
    }

    @Test fun noRowsAreNoError() {
        FakeKernel.answer { _, _, _ -> rows(columns = 1) }
        assertEquals(emptyList<String>(), names())
    }

    @Test fun anErrorThatWeChatHidesIsNoEmptyList() {
        var closed = 0
        FakeKernel.answer { _, _, _ -> rows(columns = 0) { closed++ } }
        assertThrows(IllegalStateException::class.java) { names() }
        assertEquals(1, closed)
        FakeKernel.answer { _, _, _ -> null }
        assertThrows(IllegalStateException::class.java) { names() }
    }

    @Test fun nullWhileTheAccountHasNoDatabase() {
        FakeKernel.storages = { null }
        assertNull(names())
        FakeKernel.storages = { FakeKernel.Storages(null) }
        assertNull(names())
    }
}
