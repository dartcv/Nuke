package me.dartcv.nuke.ui

import me.dartcv.nuke.feature.api.DetailRow
import me.dartcv.nuke.feature.api.DetailSection
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.PanelContent
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.feature.api.TextInput
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionTest {
    private val events = ArrayList<String>()
    private val failures = ArrayList<Throwable>()

    private fun question(limit: Int = 0) = Question(
        DialogContent(
            "Title", "Text", listOf("a", "b", "c"), limit, listOf(DetailSection("S", listOf(DetailRow("L", "V")))), "Note",
            buttons = listOf(DialogButton("Cancel"), DialogButton("Take", isMain = true) { events += "take $it" }), onItem = { events += "item $it" }, onCancel = { events += "cancel" },
        ),
        { action -> runCatching(action).onFailure { failures += it } }, { events += "gone" },
    )

    private fun Question.answer(button: Int?, chosen: List<Int>) = answer(button, chosen, "", emptyList())

    private fun asking(input: TextInput?, peers: PeerChoice?) = Question(
        DialogContent("Send", input = input, peers = peers, buttons = listOf(DialogButton("Cancel"), DialogButton("Send", isMain = true) { events += "$typed to ${this.peers}" })),
        { action -> runCatching(action).onFailure { failures += it } }, {},
    )

    @Test fun aButtonGetsTheTextAndTheConversations() {
        asking(TextInput(maxLength = 5), PeerChoice(limit = 2)).answer(1, emptyList(), "hello", listOf("wxid_b", "7@chatroom"))
        asking(null, PeerChoice(official = true)).answer(1, emptyList(), "", listOf("gh_a"))
        assertEquals(listOf("hello to [wxid_b, 7@chatroom]", " to [gh_a]"), events)
    }

    @Test fun moreThanWasAskedForIsAFailure() {
        asking(TextInput(maxLength = 5), null).answer(1, emptyList(), "hello!", emptyList())
        asking(null, null).answer(1, emptyList(), "x", emptyList())
        asking(null, null).answer(1, emptyList(), "", listOf("wxid_a"))
        asking(null, PeerChoice(limit = 1)).answer(1, emptyList(), "", listOf("wxid_a", "wxid_b"))
        asking(null, PeerChoice(groups = false)).answer(1, emptyList(), "", listOf("7@chatroom"))
        asking(null, PeerChoice()).answer(1, emptyList(), "", listOf("gh_a"))
        assertEquals(6, failures.size)
        assertTrue(events.isEmpty())
    }

    @Test fun aPanelOpensAnItemOrAConversation() {
        fun panel() = Question(
            DialogContent("Panel", items = listOf("a", "b"), panel = PanelContent(listOf("scan", "pay")) { events += "chat $it" }, buttons = emptyList(), onItem = { events += "item $it" }),
            { action -> runCatching(action).onFailure { failures += it } }, {},
        )
        panel().answer(null, listOf(1))
        panel().answer(null, emptyList(), "", listOf("7@chatroom"))
        assertEquals(listOf("item 1", "chat 7@chatroom"), events)
        panel().answer(null, emptyList(), "", listOf("gh_a"))
        assertEquals(1, failures.size)
        assertEquals("""{"icons":["scan","pay"]}""", panel().toJson().getJSONObject("panel").toString())
        assertTrue(question().toJson().isNull("panel"))
    }

    @Test fun aPinIsExactlySoManyDigits() {
        val pin = TextInput(maxLength = 4, isPin = true)
        asking(pin, null).answer(1, emptyList(), "0123", emptyList())
        assertEquals(listOf("0123 to []"), events)
        for (wrong in listOf("", "012", "01234", "12a4", "١٢٣٤")) asking(pin, null).answer(1, emptyList(), wrong, emptyList())
        assertEquals(5, failures.size)
        // Giving up half way is no mistake.
        asking(pin, null).answer(0, emptyList(), "01", emptyList())
        assertEquals(5, failures.size)
        assertEquals(1, events.size)
    }

    @Test fun onlyAPinIsSecret() {
        assertEquals(listOf(true, false, false), listOf(TextInput(maxLength = 4, isPin = true), TextInput(), null).map { asking(it, null).isSecret })
    }

    @Test fun thePageHearsWhatToAskFor() {
        val json = asking(TextInput("Name", "Al", 5, lines = 3), PeerChoice(limit = 2, chosen = listOf("wxid_a"))).toJson()
        assertEquals(JSONObject("""{"hint":"Name","text":"Al","maxLength":5,"lines":3,"mayBeEmpty":false,"pin":false}""").toString(), json.getJSONObject("input").toString())
        assertEquals(JSONObject("""{"groups":true,"official":false,"limit":2,"chosen":["wxid_a"]}""").toString(), json.getJSONObject("peers").toString())
    }

    @Test fun anAnswerIsTheOneEnd() {
        question().apply { answer(null, listOf(2)); answer(1, emptyList()); gone(); gone() }
        assertEquals(listOf("item 2", "gone"), events)
    }

    @Test fun aButtonGetsWhatWasChosen() {
        question(limit = 2).apply { answer(1, listOf(2, 0)); gone() }
        assertEquals(listOf("take [2, 0]", "gone"), events)
    }

    @Test fun closingAndAButtonWithoutAnActionCancel() {
        question().gone()
        question().apply { answer(0, emptyList()); gone() }
        assertEquals(listOf("gone", "cancel", "cancel", "gone"), events)
    }

    @Test fun nothingIsCalledOnceItWasDropped() {
        question().apply { drop(); answer(null, listOf(0)); gone() }
        assertEquals(listOf("gone"), events)
    }

    @Test fun answersThatTheDialogDoesNotHaveAreFailures() {
        question().answer(null, listOf(3))
        question().answer(null, listOf(0, 1))
        question(limit = 1).answer(1, listOf(0, 1))
        question().answer(2, emptyList())
        assertEquals(4, failures.size)
        assertTrue(events.isEmpty())
    }

    @Test fun thePageGetsTheNewestTextAndProgress() {
        val json = question(limit = 2).apply { text = "Later"; progress = 0.5f }.toJson()
        val expected = """{"title":"Title","text":"Later","items":["a","b","c"],"limit":2,"sections":[{"title":"S","rows":[["L","V"]]}],"note":"Note","input":null,"peers":null,"buttons":[{"text":"Cancel","main":false},{"text":"Take","main":true}],"progress":0.5,"panel":null,"tray":null}"""
        assertEquals(JSONObject(expected).toString(), json.toString())
    }
}
