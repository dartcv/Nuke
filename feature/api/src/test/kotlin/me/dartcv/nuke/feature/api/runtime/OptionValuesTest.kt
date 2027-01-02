package me.dartcv.nuke.feature.api.runtime

import me.dartcv.nuke.feature.api.PeerNumbersOption
import me.dartcv.nuke.feature.api.Option
import me.dartcv.nuke.feature.api.OptionKind
import me.dartcv.nuke.feature.api.OptionSpec
import me.dartcv.nuke.feature.api.PeerGroup
import me.dartcv.nuke.feature.api.PeerPicture
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.feature.api.colorOption
import me.dartcv.nuke.feature.api.enumOption
import me.dartcv.nuke.feature.api.enumSetOption
import me.dartcv.nuke.feature.api.fileOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.peerGroupsOption
import me.dartcv.nuke.feature.api.peerListOption
import me.dartcv.nuke.feature.api.peerNumbersOption
import me.dartcv.nuke.feature.api.peerPicturesOption
import me.dartcv.nuke.feature.api.secretOption
import me.dartcv.nuke.feature.api.stringListOption
import me.dartcv.nuke.feature.api.stringOption
import me.dartcv.nuke.feature.api.timeOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

class OptionValuesTest {
    private enum class Mode { ALL, SOME }

    private val bool = boolOption()
    private val int = intOption(3, 1..10)
    private val text = stringOption("x", maxLength = 3)
    private val mode = enumOption(Mode.SOME)
    private val list = stringListOption(maxItems = 2)
    private val modes = enumSetOption(Mode.SOME)
    private val peers = peerListOption(maxItems = 2)
    private val friends = peerListOption(groups = false)

    @Test fun parsesEachKind() {
        assertEquals(true, OptionValues.parse(bool, true))
        assertEquals(5, OptionValues.parse(int, 5L))
        assertEquals("abc", OptionValues.parse(text, "abc"))
        assertEquals(Mode.ALL, OptionValues.parse(mode, "ALL"))
        assertEquals(listOf("a"), OptionValues.parse(list, listOf("a")))
        assertEquals(setOf(Mode.ALL, Mode.SOME), OptionValues.parse(modes, listOf("SOME", "ALL")))
        assertEquals(emptySet<Mode>(), OptionValues.parse(modes, emptyList<String>()))
        assertEquals(listOf("7@chatroom", "wxid_b"), OptionValues.parse(peers, listOf("7@chatroom", "wxid_b")))
        assertEquals("each only once", listOf("wxid_b"), OptionValues.parse(friends, listOf("wxid_b", "wxid_b")))
    }

    @Test fun rejectsBadValues() {
        val bad: List<Pair<Option<*>, Any?>> = listOf(
            bool to "true", bool to null, int to 11, int to 1.5, int to Long.MAX_VALUE, int to (1L shl 32) + 5,
            text to "abcd", mode to "NONE", list to listOf("a", "b", "c"), list to listOf("a", 1), list to "a",
            modes to listOf("NONE"), modes to listOf(1), modes to "ALL",
            peers to listOf("1", "2", "3"), peers to listOf(""), peers to listOf("1".repeat(129)), peers to listOf(7), friends to listOf("7@chatroom"), friends to listOf("7@im.chatroom"),
        )
        for ((option, value) in bad) {
            assertThrows("$option $value", IllegalArgumentException::class.java) { OptionValues.parse(option, value) }
        }
    }

    @Test fun readFallsBackToTheDefault() {
        assertEquals(3, OptionValues.read(int, emptyMap(), "n"))
        assertEquals(3, OptionValues.read(int, mapOf("n" to null), "n"))
        assertEquals(3, OptionValues.read(int, mapOf("n" to 99L), "n"))
        assertEquals(7, OptionValues.read(int, mapOf("n" to 7L), "n"))
    }

    @Test fun aChoiceThatIsGoneLeavesTheOthers() {
        assertEquals(setOf(Mode.SOME), OptionValues.read(modes, emptyMap(), "m"))
        assertEquals(emptySet<Mode>(), OptionValues.read(modes, mapOf("m" to emptyList<String>()), "m"))
        assertEquals(setOf(Mode.ALL), OptionValues.read(modes, mapOf("m" to listOf("GONE", "ALL")), "m"))
    }

    @Test fun jsonRoundTrips() {
        assertEquals("in the order of the enum", listOf("ALL", "SOME"), OptionValues.toJson(modes, setOf(Mode.SOME, Mode.ALL)))
        assertEquals("ALL", OptionValues.toJson(mode, Mode.ALL))
        assertEquals(listOf("a"), OptionValues.toJson(list, listOf("a")))
        assertEquals(7, OptionValues.toJson(int, 7))
    }

    @Test fun timesOfTheDay() {
        val time = timeOption(22, 30)
        assertEquals(1350, time.default)
        for (value in listOf(0, 1439)) assertEquals(value, OptionValues.parse(time, value))
        for (bad in listOf(-1, 1440, "22:30")) assertThrows("$bad", IllegalArgumentException::class.java) { OptionValues.parse(time, bad) }
        assertThrows(IllegalArgumentException::class.java) { timeOption(24) }
        assertEquals(mapOf("key" to "t", "kind" to "time", "default" to 1350), OptionValues.schema(OptionSpec("t", OptionKind.TIME, emptyList()), time))
    }

    @Test fun coloursAndNone() {
        val color = colorOption(0x80112233.toInt())
        for (value in listOf(0xFF07C160.toInt(), 0x00FFFFFF, 0, -1)) assertEquals(value, OptionValues.parse(color, OptionValues.toJson(color, value)))
        assertEquals("#FF07C160", OptionValues.toJson(color, OptionValues.parse(color, "#ff07c160")))
        assertEquals("none was chosen", null, OptionValues.read(color, mapOf("c" to ""), "c"))
        assertEquals("nothing was chosen yet", 0x80112233.toInt(), OptionValues.read(color, emptyMap(), "c"))
        assertEquals("", OptionValues.toJson(color, null))
        for (bad in listOf("#112233", "FF112233", "#GG112233", "#+1112233", 5, null)) {
            assertThrows("$bad", IllegalArgumentException::class.java) { OptionValues.parse(color, bad) }
        }
        assertEquals(mapOf("key" to "c", "kind" to "color", "default" to "#80112233"), OptionValues.schema(OptionSpec("c", OptionKind.COLOR, emptyList()), color))
    }

    @Test fun filesByTheirPlace() {
        val file = fileOption(side = 512)
        val place = "my_font-17/圆体 (1).ttf"
        assertEquals(File(place), OptionValues.parse(file, place))
        assertEquals(place, OptionValues.toJson(file, File("/data/features/a.b", place)))
        assertEquals(null, OptionValues.parse(file, ""))
        assertEquals("", OptionValues.toJson(file, null))
        for (bad in listOf("x", "font/x", "font-1/", "font-1/..", "font-1/../x", "../font-1/x", "/font-1/x", "font-1/a\nb", null)) {
            assertThrows("$bad", IllegalArgumentException::class.java) { OptionValues.parse(file, bad) }
        }
        val schema = OptionValues.schema(OptionSpec("f", OptionKind.FILE, emptyList()), file)
        assertEquals(listOf("file", "", "image/*", 8 shl 20, 512), listOf("kind", "default", "accept", "maxBytes", "side").map(schema::get))
    }

    @Test fun aButtonHasNoValue() {
        val button = actionOption()
        assertThrows(IllegalArgumentException::class.java) { OptionValues.parse(button, true) }
        assertEquals(mapOf("key" to "b", "kind" to "action", "default" to null), OptionValues.schema(OptionSpec("b", OptionKind.ACTION, emptyList()), button))
    }

    @Test fun schemaCarriesLimits() {
        assertEquals(
            mapOf("key" to "n", "kind" to "int", "default" to 3, "min" to 1, "max" to 10),
            OptionValues.schema(OptionSpec("n", OptionKind.INT, emptyList()), int),
        )
        assertEquals(3, OptionValues.schema(OptionSpec("t", OptionKind.STRING, emptyList()), text)["maxLength"])
        assertEquals("secret", OptionValues.schema(OptionSpec("k", OptionKind.SECRET, emptyList()), secretOption(3))["kind"])
        assertEquals("abc", OptionValues.parse(secretOption(3), "abc"))
        assertThrows(IllegalArgumentException::class.java) { OptionValues.parse(secretOption(3), "abcd") }
        val e = OptionValues.schema(OptionSpec("m", OptionKind.ENUM, listOf("ALL", "SOME")), mode)
        assertEquals("SOME", e["default"])
        assertEquals(listOf("ALL", "SOME"), e["values"])
        val l = OptionValues.schema(OptionSpec("l", OptionKind.STRING_LIST, emptyList()), list)
        assertEquals("string_list", l["kind"])
        assertEquals(2, l["maxItems"])
        val p = OptionValues.schema(OptionSpec("p", OptionKind.PEER_LIST, emptyList()), friends)
        assertEquals("peer_list", p["kind"])
        assertEquals(listOf(false, false), listOf(p["groups"], p["official"]))
        assertEquals(200, p["maxItems"])
        val s = OptionValues.schema(OptionSpec("s", OptionKind.ENUM_SET, listOf("ALL", "SOME")), modes)
        assertEquals("enum_set", s["kind"])
        assertEquals(listOf("SOME"), s["default"])
        assertEquals(listOf("ALL", "SOME"), s["values"])
    }

    @Test fun officialAccountsOnlyWhereTheOptionTakesThem() {
        val account = listOf("gh_0123456789ab")
        assertEquals(account, OptionValues.parse(peerListOption(official = true), account))
        assertThrows(IllegalArgumentException::class.java) { OptionValues.parse(peerListOption(), account) }
        val numbers = peerNumbersOption(0..9, official = true)
        assertEquals(mapOf(account[0] to 3), OptionValues.parse(numbers, listOf("gh_0123456789ab=3")))
        assertThrows(IllegalArgumentException::class.java) { OptionValues.parse(peerNumbersOption(0..9), listOf("gh_0123456789ab=3")) }
        assertEquals(true, OptionValues.schema(OptionSpec("n", OptionKind.PEER_NUMBERS, emptyList()), numbers)["official"])
    }

    @Test fun groupsOfFriends() {
        val groups = peerGroupsOption(maxItems = 2, maxPeers = 2)
        fun json(name: Any? = "Climbing", peers: Any? = listOf("wxid_c", "wxid_b"), picture: Any? = null) = mapOf("name" to name, "peers" to peers, "picture" to picture)
        val picture = "data:image/jpeg;base64,AA=="
        val expected = listOf(PeerGroup("Climbing", listOf("wxid_c", "wxid_b"), picture), PeerGroup("B", listOf("wxid_b")))
        val parsed = OptionValues.parse(groups, listOf(json(" Climbing ", picture = picture), json("B", listOf("wxid_b", "wxid_b"))))
        assertEquals(expected, parsed)
        assertEquals("what is stored can be read again", expected, OptionValues.parse(groups, OptionValues.toJson(groups, parsed)))
        assertEquals("names of friends stay out of logs", "[PeerGroup(2), PeerGroup(1)]", parsed.toString())
        val bad = listOf(
            json(name = null), json(name = " "), json(name = "x".repeat(31)), json(name = 5), json(peers = null), json(peers = emptyList<String>()), json(peers = listOf("7@chatroom")),
            json(peers = List(3) { "wxid_$it" }), json(picture = "https://a/b"), json(picture = "data:image/png," + "x".repeat(32 * 1024)), "Climbing", null,
        )
        for (group in bad) assertThrows("$group", IllegalArgumentException::class.java) { OptionValues.parse(groups, listOf(group)) }
        for (all in listOf(List(3) { json("$it") }, listOf(json("A"), json(" A")), json())) {
            assertThrows("$all", IllegalArgumentException::class.java) { OptionValues.parse(groups, all) }
        }
        val chats = peerGroupsOption(groups = true)
        assertEquals(listOf(PeerGroup("C", listOf("1@chatroom"))), OptionValues.parse(chats, listOf(json("C", listOf("1@chatroom")))))
        val schema = OptionValues.schema(OptionSpec("g", OptionKind.PEER_GROUPS, emptyList()), groups)
        assertEquals(listOf("peer_groups", emptyList<String>(), 2, 2), listOf("kind", "default", "maxItems", "maxPeers").map(schema::get))
    }

    @Test fun picturesForConversations() {
        val pictures = peerPicturesOption(maxItems = 2, groups = false)
        val cat = "data:image/webp;base64,AA=="
        fun json(peer: Any? = "wxid_b", picture: Any? = cat) = mapOf("peer" to peer, "picture" to picture)
        val parsed = OptionValues.parse(pictures, listOf(json(), json("wxid_c")))
        assertEquals(listOf(PeerPicture("wxid_b", cat), PeerPicture("wxid_c", cat)), parsed)
        assertEquals("what is stored can be read again", parsed, OptionValues.parse(pictures, OptionValues.toJson(pictures, parsed)))
        assertEquals("ids stay out of logs", "[PeerPicture, PeerPicture]", parsed.toString())
        val bad = listOf(
            json(peer = null), json(peer = " "), json(peer = "7@chatroom"), json(peer = "gh_0123456789ab"),
            json(picture = null), json(picture = ""), json(picture = "https://a/b"), json(picture = "data:image/png," + "x".repeat(32 * 1024)), "wxid_b", null,
        )
        for (one in bad) assertThrows("$one", IllegalArgumentException::class.java) { OptionValues.parse(pictures, listOf(one)) }
        for (all in listOf(List(3) { json("wxid_$it") }, listOf(json(), json()), json())) {
            assertThrows("$all", IllegalArgumentException::class.java) { OptionValues.parse(pictures, all) }
        }
        val all = listOf(json("7@chatroom"), json("gh_0123456789ab"))
        assertEquals(listOf("7@chatroom", "gh_0123456789ab"), (OptionValues.parse(peerPicturesOption(official = true), all) as List<*>).map { (it as PeerPicture).peer })
        val schema = OptionValues.schema(OptionSpec("p", OptionKind.PEER_PICTURES, emptyList()), pictures)
        assertEquals(listOf("peer_pictures", emptyList<String>(), 2, false, false), listOf("kind", "default", "maxItems", "groups", "official").map(schema::get))
    }

    @Test fun numbersOfConversations() {
        val days = PeerNumbersOption(0..99, groups = false, maxItems = 3)
        assertEquals(mapOf("*" to 5, "wxid_b" to 0), OptionValues.parse(days, listOf("*=5", "wxid_b=0")))
        assertEquals(listOf("*=5", "wxid_b=0"), OptionValues.toJson(days, mapOf("*" to 5, "wxid_b" to 0)))
        for (wrong in listOf(listOf("*"), listOf("*=100"), listOf("*=-1"), listOf("=5"), listOf("7@chatroom=5"), listOf("*=x"), List(4) { "wxid_$it=1" }, mapOf("*" to 5))) {
            assertThrows("$wrong", IllegalArgumentException::class.java) { OptionValues.parse(days, wrong) }
        }
        val schema = OptionValues.schema(OptionSpec("d", OptionKind.PEER_NUMBERS, emptyList()), days)
        assertEquals(listOf("peer_numbers", emptyList<String>(), 0, 99, 3, false), listOf("kind", "default", "min", "max", "maxItems", "groups").map(schema::get))
    }
}
