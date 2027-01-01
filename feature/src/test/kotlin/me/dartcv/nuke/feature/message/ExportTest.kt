package me.dartcv.nuke.feature.message

import android.app.Activity
import android.content.Context
import me.dartcv.nuke.capability.client.CapError
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.model.Element
import me.dartcv.nuke.capability.model.Friend
import me.dartcv.nuke.capability.model.Group
import me.dartcv.nuke.capability.model.Peer
import me.dartcv.nuke.capability.model.PeerType
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spec.message.ListMessages
import me.dartcv.nuke.feature.FakeScope
import me.dartcv.nuke.feature.common.FakeFiles
import me.dartcv.nuke.query.defs.MessageQueries
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

class ExportTest {
    object Table {
        val messages = HashMap<Long, TableMessage>()
        @JvmStatic fun find(talker: String, id: Long): TableMessage? = messages[id]
    }

    private class Screen : Activity() {
        override fun getApplicationContext(): Context = this
    }

    private val club = Peer(PeerType.GROUP, "1@chatroom")
    private val saved = ByteArrayOutputStream()
    private var name = ""
    private var messages = listOf(
        ListMessages.Message("1", 10, false, "wxid_a", Element.Text("hello")),
        ListMessages.Message("2", 20, true, "wxid_me", Element.Other(3)),
        ListMessages.Message("3", 30, false, "wxid_b", Element.Other(3)),
        ListMessages.Message("4", 40, false, "wxid_c", Element.Other(49)),
        ListMessages.Message(null, 50, false, null, Element.Text("Somebody joined")),
    )
    private val scope = FakeScope(FakeFiles.queries + (MessageQueries.ByServerId to Table::class.java.getMethod("find", String::class.java, Long::class.java))).apply {
        showsDialogs = true
        front = Screen()
        answer = { capability, request ->
            when (capability) {
                ListFriends -> CapResult.Ok(ListFriends.Response(listOf(Friend(Peer(PeerType.FRIEND, "wxid_a"), "Ann", "ann", null), Friend(Peer(PeerType.FRIEND, "wxid_b"), "Bob", "bob", null)), 2))
                ListGroups -> CapResult.Ok(ListGroups.Response(listOf(Group(club, "a/b", null)), 1))
                ListGroupMembers -> CapResult.Ok(ListGroupMembers.Response(null, listOf(ListGroupMembers.Member("wxid_b", "Chief", false))))
                else -> (request as ListMessages.Request).let { CapResult.Ok(ListMessages.Response(messages.drop(it.offset).take(it.limit))) }
            }
        }
    }

    init {
        FakeFiles.all.clear()
        FakeFiles.all["PICTURE/x"] = byteArrayOf(-1, -40, -1, 1)
        Table.messages.clear()
        Table.messages[2] = TableMessage(3, field_talker = club.id, field_imgPath = "x")
        Table.messages[3] = TableMessage(3, field_talker = club.id, field_imgPath = "not loaded")
        Table.messages[4] = TableMessage(49, "wxid_c:\n<msg><appmsg><title>News</title><url>https://a.b</url></appmsg></msg>", field_talker = club.id)
    }

    private fun export(): Map<String, ByteArray> {
        saved.reset()
        with(Export) { scope.installWith { file, write -> file.also { name = it; write(saved) } } }
        scope.tap(Export.start)
        scope.dialogs.last().answer(1, emptyList(), picked = listOf(club.id))
        scope.runPosted()
        val zip = ZipInputStream(saved.toByteArray().inputStream())
        return generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes() }
    }

    @Test fun textForPeople() {
        val files = export()
        assertEquals(listOf("media/2.jpg", "messages.txt"), files.keys.toList())
        assertEquals(4, files["media/2.jpg"]?.size)
        val lines = files.getValue("messages.txt").decodeToString().lines().map { it.drop("2026-01-01 00:00:00 ".length) }
        assertEquals("Ann: hello", lines[0])
        assertTrue(lines[1].startsWith("wxid_me: [") && lines[1].endsWith("] media/2.jpg"))
        assertTrue("the name in the group comes first, and there is no file", lines[2].startsWith("Chief: [") && lines[2].endsWith("]"))
        assertTrue(lines[3].endsWith("] News https://a.b"))
        assertEquals("Somebody joined", lines[4])
        assertTrue("no path in the name", name.startsWith("a_b_"))
    }

    @Test fun jsonForPrograms() {
        scope.values[Export.format] = Export.Format.JSON
        scope.values[Export.media] = false
        // More than one page.
        messages = List(450) { ListMessages.Message("${it + 10}", it.toLong(), false, "wxid_a", Element.Text("\"$it\"\n")) }
        val files = export()
        val all = JSONArray(files.getValue("messages.json").decodeToString())
        assertEquals(450 to 1, all.length() to files.size)
        assertEquals("\"449\"\n", all.getJSONObject(449).getString("text"))
        messages = emptyList()
        assertEquals(0, JSONArray(export().getValue("messages.json").decodeToString()).length())
    }

    @Test fun tellsOfAFailure() {
        val answers = scope.answer
        scope.answer = { capability, request ->
            if (capability == ListMessages) CapResult.Err(CapError(ErrorCode.NOT_READY, "closed")) else answers(capability, request)
        }
        export()
        assertEquals("started and failed", 2, scope.toasts.size)
        assertEquals(emptyList<String>(), scope.folder.list().orEmpty().toList())
    }
}
