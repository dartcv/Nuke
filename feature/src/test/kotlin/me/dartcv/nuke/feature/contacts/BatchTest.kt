package me.dartcv.nuke.feature.contacts

import android.app.Activity
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.spec.account.GetAccount
import me.dartcv.nuke.capability.spec.contact.DeleteFriend
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.query.defs.ContactQueries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchTest {
    private val scope = FakeScope(mapOf(ContactQueries.LabelPage to Activity::class.java))
    private var user = "me"
    private val done = ArrayList<String>()
    private var refuses: (String) -> Boolean = { false }

    init {
        scope.front = ContactPagesTest.Screen()
        scope.showsDialogs = true
        scope.answer = { capability, request ->
            val id = when (request) {
                is SendMessage.Request -> request.peer.id + ": " + (request.content as Element.Text).text
                is DeleteFriend.Request -> request.peer.id
                else -> ""
            }
            if (capability !== GetAccount) done += id
            when {
                capability === GetAccount -> CapResult.Ok(GetAccount.Response(user, null))
                refuses(id) -> CapResult.Err(CapError(ErrorCode.HOST_REJECTED, "no"))
                capability === SendMessage -> CapResult.Ok(SendMessage.Response(null))
                else -> CapResult.Ok(Unit)
            }
        }
        scope.install(Batch)
    }

    private fun runAll() {
        while (scope.posted.isNotEmpty()) scope.runPosted()
    }

    /** The main button of the last dialog. */
    private fun confirm(typed: String = "", picked: List<String> = emptyList()) =
        scope.dialogs.last().run { answer(buttons.lastIndex, emptyList(), typed, picked) }

    private fun outcomes() = RecordBook(scope.folder).all().map { it.outcome }

    @Test fun `sends a text to everybody after a question`() {
        scope.tap(Batch.send)
        confirm("hi", listOf("a", "1@chatroom"))
        runAll()
        assertEquals("asks first", emptyList<String>(), done)
        confirm()
        runAll()
        assertEquals(listOf("a: hi", "1@chatroom: hi"), done)
        assertEquals(listOf(RecordBook.Outcome.DONE), outcomes())
        assertTrue(scope.failures.isEmpty())
    }

    @Test fun `stops at the first refusal and offers the others`() {
        refuses = { it == "b" }
        scope.tap(Batch.delete)
        confirm(picked = listOf("a", "b", "c", "d"))
        confirm()
        runAll()
        assertEquals(listOf("a", "b"), done)
        assertEquals(listOf(RecordBook.Outcome.FAILED), outcomes())
        confirm()
        assertEquals(listOf("c", "d"), scope.dialogs.last().peers!!.chosen)
    }

    @Test fun `stops when the user says so or another account comes`() {
        scope.tap(Batch.delete)
        confirm(picked = listOf("a", "b", "c"))
        val question = scope.dialogs.last()
        confirm()
        repeat(3) { scope.runPosted() }
        // The one button that stops it.
        confirm()
        runAll()
        assertEquals(listOf("a"), done)
        question.answer(1, emptyList())
        scope.runPosted()
        user = "other"
        runAll()
        assertEquals(listOf("a"), done)
    }

    @Test fun `hands friends to WeChat's page for a label`() {
        scope.tap(Batch.label)
        confirm(picked = listOf("a", "b"))
        assertEquals(1, (scope.front as ContactPagesTest.Screen).opened)
        assertEquals(emptyList<String>(), done)
    }
}
