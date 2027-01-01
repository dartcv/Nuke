package me.dartcv.nuke.assembly

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Contract
import me.dartcv.nuke.capability.Event
import me.dartcv.nuke.capability.EventContract
import me.dartcv.nuke.capability.HandlerThread
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.codec.Codecs
import me.dartcv.nuke.capability.impl.HandlerDescriptor
import me.dartcv.nuke.capability.impl.Needs
import me.dartcv.nuke.feature.api.FeatureDescriptor
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.Option
import me.dartcv.nuke.feature.api.OptionKind
import me.dartcv.nuke.feature.api.OptionSpec
import me.dartcv.nuke.feature.api.PeerGroup
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.fileOption
import me.dartcv.nuke.feature.api.intOption
import me.dartcv.nuke.feature.api.peerGroupsOption
import me.dartcv.nuke.feature.api.secretOption
import me.dartcv.nuke.feature.api.runtime.FeatureManager
import me.dartcv.nuke.feature.api.runtime.NoContracts
import me.dartcv.nuke.feature.api.runtime.NoSurroundings
import me.dartcv.nuke.feature.api.runtime.OptionValues
import me.dartcv.nuke.feature.api.runtime.Surroundings
import me.dartcv.nuke.host.service.HostServices
import me.dartcv.nuke.host.storage.AtomicFile
import me.dartcv.nuke.host.storage.BootGuard
import me.dartcv.nuke.host.storage.ConfigCodec
import me.dartcv.nuke.host.storage.ConfigStore
import me.dartcv.nuke.host.storage.FailureStore
import me.dartcv.nuke.host.storage.RecordBook
import me.dartcv.nuke.mcp.McpPolicy
import me.dartcv.nuke.mcp.McpStore
import me.dartcv.nuke.mcp.Scope
import me.dartcv.nuke.mcp.TokenSpec
import me.dartcv.nuke.query.ClassQuery
import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.query.QueryEntry
import me.dartcv.nuke.query.QueryNode
import me.dartcv.nuke.query.QuerySession
import me.dartcv.nuke.query.QueryStatus
import me.dartcv.nuke.query.cache.QueryCache
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.ProcessKind
import me.dartcv.nuke.runtime.annotation.Stage
import me.dartcv.nuke.runtime.config.FeatureSettings
import me.dartcv.nuke.runtime.config.ModuleConfig
import me.dartcv.nuke.runtime.diagnostics.FailureContext
import me.dartcv.nuke.runtime.diagnostics.FailurePhase
import me.dartcv.nuke.runtime.diagnostics.FailureRecorder
import me.dartcv.nuke.runtime.diagnostics.OwnerType
import me.dartcv.nuke.runtime.hook.HookService
import me.dartcv.nuke.runtime.loader.LoaderKind
import me.dartcv.nuke.ui.bridge.BridgeError
import java.io.File
import java.lang.reflect.Proxy
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ManagementEndpointsTest {
    @get:Rule val tmp = TemporaryFolder()

    private class Entry : FeatureEntry {
        val count = intOption(3, 1..10)
        val groups = peerGroupsOption()
        val button = actionOption()
        val font = fileOption("*/*", maxBytes = 4)
        val key = secretOption(20)
        override fun FeatureScope.install() = onTap(button) { check(config[count] != 10) { "boom" } }
    }

    private fun descriptor(id: String, requires: List<String> = emptyList(), on: Boolean = false) = FeatureDescriptor(
        id, Category.OTHER, Stage.EARLY, listOf(ProcessKind.MAIN), true, listOf(OptionSpec("count", OptionKind.INT, emptyList()), OptionSpec("groups", OptionKind.PEER_GROUPS, emptyList()), OptionSpec("button", OptionKind.ACTION, emptyList()), OptionSpec("font", OptionKind.FILE, emptyList()), OptionSpec("key", OptionKind.SECRET, emptyList())),
        { Entry() }, { (it as Entry).run { listOf<Option<*>>(count, groups, button, font, key) } }, requires, defaultEnabled = on,
    )

    private object Found : ClassQuery(1, {})
    private object Lost : ClassQuery(1, {})
    private object Below : MethodQuery(1, {})
    private object Unscanned : ClassQuery(1, {})

    private val queries by lazy {
        QuerySession(
            listOf(
                QueryNode("q.Found", Found, emptyList()), QueryNode("q.Lost", Lost, emptyList()),
                QueryNode("q.Below", Below, listOf("q.Lost")), QueryNode("q.Unscanned", Unscanned, emptyList()),
            ),
            javaClass.classLoader!!, { QueryCache(AtomicFile(File(tmp.root, "query.json"))) }, { "id" },
        ).apply {
            store.publish(
                mapOf(
                    "q.Found" to QueryEntry(1, QueryStatus.OK, listOf("Ljava/lang/String;")), "q.Lost" to QueryEntry(1, QueryStatus.AMBIGUOUS, count = 3),
                    "q.Below" to QueryEntry(1, QueryStatus.DEPENDENCY_FAILED, cause = "q.Lost"),
                ),
            )
        }
    }
    private var rescans = 0
    private var time = 0L
    private val files by lazy { OptionFiles(File(tmp.root, "features")) { ++time } }
    private val saved = mutableListOf<Map<String, Any?>>()
    private lateinit var config: ConfigStore
    private lateinit var failures: FailureStore
    private lateinit var boot: BootGuard
    private lateinit var recorder: FailureRecorder
    private lateinit var features: FeatureManager
    private lateinit var endpoints: ManagementEndpoints

    private object Send : Capability<String, String>
    private object Read : Capability<String, String>
    private object Got : Event<String>

    private fun contract(c: Capability<String, String>, id: String, risk: Risk) =
        Contract(c, id, risk, Audience.PUBLIC, "S.", 1000, Codecs.STRING, Codecs.STRING, "{}", "{}")

    private fun handler(id: String) = HandlerDescriptor(id, HandlerThread.WORKER, Stage.EARLY, Needs(emptyList(), emptyList(), emptyList(), emptyList())) { error("unused") }

    private val capabilities by lazy {
        CapabilityHost(
            listOf(contract(Read, "a.read", Risk.READ), contract(Send, "a.send", Risk.WRITE)),
            listOf(EventContract(Got, "a.got", Risk.READ, "S.", Codecs.STRING, "{}")),
            listOf(handler("a.read"), handler("a.send")), emptyList(), false, queries.store,
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(HostServices::class.java)) { _, _, _ -> null } as HostServices,
            { error("unused") }, CapabilityThreads({ false }, { it() }), McpPolicy({ null }, { false }), { _, _, _, _ -> }, {},
        )
    }

    private val mcpStore = McpStore({ null }, {}, { 0 })
    private val mcp by lazy { McpHost(mcpStore, capabilities, false, "1", { null }, { "5" }, { emptyList() }) }

    private val settings by lazy { UiSettings(config, File(tmp.root, "background")) {} }

    private val surroundings = object : Surroundings by NoSurroundings {
        override fun folder(id: String) = File(tmp.root, "features/$id")
    }

    private fun records(id: String) = RecordBook(File(tmp.root, "features/$id")) { 5 }

    @Test fun clearingTheDataRevokesTokens() {
        val made = mcpStore.create(TokenSpec("a"))
        call("module.data.clear")
        assertEquals(null, mcpStore.authenticate(made.secret))
    }

    @Test fun tokensGoEvenIfTheRestFails() {
        val made = mcpStore.create(TokenSpec("a"))
        // A folder in place of the file cannot be replaced.
        File(tmp.root, "config.json").apply { delete() }.resolve("x").mkdirs()
        assertThrows(BridgeError::class.java) { call("module.data.clear") }
        assertEquals(null, mcpStore.authenticate(made.secret))
        assertEquals(0, call("module.diagnostics.report").getJSONObject("mcp").getInt("tokens"))
    }

    @Test fun toolsHaveSchemasAndSummaries() {
        val exported = endpoints.endpoints.filterValues { it.audience != Audience.UI_ONLY }
        assertFalse(exported.keys.any { it.startsWith("module.mcp.") || it == "module.data.clear" })
        for ((id, e) in exported) assertTrue(id, e.summary.isNotEmpty() && JSONObject(e.input).getString("type") == "object")
    }

    private fun available() = call("module.capabilities.list").getJSONArray("capabilities")
        .let { a -> (0 until a.length()).map(a::getJSONObject).filter { it.getBoolean("available") }.map { it.getString("id") } }

    @Test fun capabilitiesAreListedWithTheirState() {
        capabilities.lock(setOf("a.send"))
        val all = call("module.capabilities.list").getJSONArray("capabilities")
        assertEquals(listOf("a.got", "a.read", "a.send"), (0 until all.length()).map { all.getJSONObject(it).getString("id") })
        assertEquals(listOf("a.read"), available())
        val send = all.getJSONObject(2)
        assertEquals(listOf("CAPABILITY", "WRITE", false), listOf("kind", "risk", "pending").map(send::get))
        assertEquals("FAILURE", send.getJSONArray("reasons").getJSONObject(0).getString("kind"))
        assertEquals("EVENT", all.getJSONObject(0).getString("kind"))
        val report = call("module.diagnostics.report").getJSONArray("capabilities")
        assertEquals(listOf("a.got", "a.send"), (0 until report.length()).map { report.getJSONObject(it).getString("id") })
    }

    @Test fun clearingRecordsUnlocksCapabilities() {
        capabilities.lock(setOf("a.send", "a.read"))
        call("module.failures.clear", "ownerType" to "CAPABILITY", "ownerId" to "a.send")
        assertEquals(listOf("a.send"), available())
        call("module.failures.clear", "ownerType" to "FEATURE", "ownerId" to "a.read")
        assertEquals(listOf("a.send"), available())
        call("module.failures.clear")
        assertEquals(listOf("a.read", "a.send"), available())
        capabilities.lock(setOf("a.read"))
        call("module.data.clear")
        assertEquals(listOf("a.read", "a.send"), available())
    }

    @Before fun setUp() {
        config = ConfigStore(AtomicFile(File(tmp.root, "config.json")), writable = true)
        failures = FailureStore(AtomicFile(File(tmp.root, "failures.json")))
        boot = BootGuard(AtomicFile(File(tmp.root, "boot.json")))
        recorder = FailureRecorder(FailureContext("9.2", "pending", LoaderKind.XPOSED82, "b1", "host"), executor = Runnable::run)
        recorder.attach(failures::append)
        val hooks = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(HookService::class.java)) { _, _, _ -> null } as HookService
        features = FeatureManager(
            listOf(descriptor("misc.x"), descriptor("system.y")), ProcessKind.MAIN, false, { hooks }, { config.current },
            queries.store, NoContracts, surroundings, { _, _, _ -> },
        )
        features.install(Stage.EARLY)
        config.addListener { features.configChanged() }
        endpoints = ManagementEndpoints(
            features, config, failures, recorder, boot, safeMode = false, info = mapOf("buildId" to "b1", "loader" to "XPOSED82"),
            onMain = { it() }, queries = queries, capabilities = capabilities, mcp = mcp,
            account = { mapOf("uid" to "10001", "nick" to null, "avatar" to null) }, peers = { listOf(mapOf("id" to "7", "name" to "Family", "kind" to "group")) },
            pictures = { ids -> ids.associateWith { "data:$it" } }, records = ::records, files = files, rescan = { rescans++ }, settings = settings,
            facts = { mapOf("phone" to mapOf("brand" to "OnePlus")) }, log = { "a log line" }, saveReport = { saved += it; "Download/Nuke/x.zip" },
            others = mapOf("x.y" to Endpoint(false, Audience.UI_ONLY, "", "{}") { mapOf("z" to 1) }),
        )
    }

    private fun call(id: String, vararg input: Pair<String, Any?>): JSONObject =
        endpoints.call(id, JSONObject().also { o -> input.forEach { (k, v) -> o.put(k, v ?: JSONObject.NULL) } })

    private fun code(id: String, vararg input: Pair<String, Any?>): String =
        assertThrows(BridgeError::class.java) { call(id, *input) }.code

    @Test fun listHidesSystemFeatures() {
        val f = call("module.features.list").getJSONArray("features")
        assertEquals(1, f.length())
        val x = f.getJSONObject(0)
        assertEquals("misc.x", x.getString("id"))
        assertEquals("other", x.getString("category"))
        assertEquals("DISABLED", x.getString("status"))
        val option = x.getJSONArray("options").getJSONObject(0)
        assertEquals(3, option.getInt("value"))
        assertEquals(10, option.getInt("max"))
    }

    @Test fun whatAFeatureDidIsShownAndCleared() {
        fun hasRecords() = call("module.features.list").getJSONArray("features").getJSONObject(0).getBoolean("hasRecords")
        assertFalse(hasRecords())
        records("misc.x").add("Alice", RecordBook.Outcome.DONE, "hello")
        assertTrue(hasRecords())
        assertEquals("""[{"id":1,"time":5,"title":"Alice","outcome":"DONE","detail":"hello"}]""", call("module.features.records", "id" to "misc.x").getJSONArray("records").toString().let(::sorted))
        assertEquals("NOT_FOUND", code("module.features.records", "id" to "misc.none"))
        call("module.data.clear")
        assertFalse(hasRecords())
    }

    /** The order of the keys is not fixed. */
    private fun sorted(array: String): String = JSONArray(array).getJSONObject(0).let { o ->
        listOf("id", "time", "title", "outcome", "detail").joinToString(",", "[{", "}]") { "\"$it\":" + if (o.get(it) is String) "\"${o.get(it)}\"" else o.get(it) }
    }

    @Test fun thePageMayCallCapabilities() {
        // The capability itself refuses an input that is no string.
        assertEquals("INVALID_ARGUMENT", code("a.read"))
        assertEquals("NOT_FOUND", code("a.none"))
    }

    @Test fun setFeaturePersists() {
        val r = call("module.features.set", "id" to "misc.x", "enabled" to true)
        assertTrue(r.getBoolean("installed"))
        val stored = ConfigCodec.decode(File(tmp.root, "config.json").readText())
        assertEquals(true, stored.features.getValue("misc.x").enabled)
        call("module.options.set", "id" to "misc.x", "key" to "count", "value" to 7)
        assertEquals(FeatureSettings(true, mapOf("count" to 7L)), ConfigCodec.decode(File(tmp.root, "config.json").readText()).features["misc.x"])
    }

    @Test fun aButtonRunsWhatTheFeatureSaid() {
        assertTrue(call("module.features.list").getJSONArray("features").getJSONObject(0).getJSONArray("options").getJSONObject(2).isNull("value"))
        assertEquals("UNAVAILABLE", code("module.features.run", "id" to "misc.x", "key" to "button"))
        call("module.features.set", "id" to "misc.x", "enabled" to true)
        call("module.features.run", "id" to "misc.x", "key" to "button")
        call("module.options.set", "id" to "misc.x", "key" to "count", "value" to 10)
        assertEquals("INTERNAL", code("module.features.run", "id" to "misc.x", "key" to "button"))
        assertEquals("NOT_FOUND", code("module.features.run", "id" to "misc.x", "key" to "none"))
        assertEquals("INVALID_ARGUMENT", code("module.features.run", "id" to "misc.x", "key" to "count"))
        assertEquals("FORBIDDEN", code("module.features.run", "id" to "system.y", "key" to "button"))
        assertEquals("INVALID_ARGUMENT", code("module.options.set", "id" to "misc.x", "key" to "button", "value" to 1))
        assertEquals(Audience.UI_ONLY, endpoints.endpoints.getValue("module.features.run").audience)
    }

    private fun choose(text: String, name: String) = "module.options.set_file" to arrayOf<Pair<String, Any?>>(
        "id" to "misc.x", "key" to "font", "file" to tmp.newFile().apply { writeText(text) }.path, "name" to name,
    )

    private fun kept() = File(tmp.root, "features/misc.x").walkTopDown().filter { it.isFile }.map { "${it.parentFile!!.name}/${it.name}=${it.readText()}" }.toList()

    private fun JSONObject.font() = getJSONArray("options").getJSONObject(3).getString("value")

    @Test fun aFileIsKeptUntilTheNextOne() {
        var (id, input) = choose("one", "圆体.ttf")
        assertEquals("font-1/圆体.ttf", call(id, *input).font())
        choose("two", "b.ttf").let { input = it.second }
        assertEquals("font-2/b.ttf", call(id, *input).font())
        assertEquals(listOf("font-2/b.ttf=two"), kept())
        assertEquals("INVALID_ARGUMENT", choose("three", "c.ttf").let { code(it.first, *it.second) })
        assertEquals("INVALID_ARGUMENT", code("module.options.set", "id" to "misc.x", "key" to "font", "value" to "font-2/b.ttf"))
        assertEquals("INVALID_ARGUMENT", code(id, "id" to "misc.x", "key" to "count", "file" to null))
        assertEquals("INVALID_ARGUMENT", code(id, "id" to "misc.x", "key" to "font"))
        assertEquals(listOf("font-2/b.ttf=two"), kept())
        assertEquals("", call(id, "id" to "misc.x", "key" to "font", "file" to null).font())
        assertEquals(emptyList<String>(), kept())
        assertEquals(Audience.UI_ONLY, endpoints.endpoints.getValue(id).audience)
    }

    @Test fun filesStayOnTheDevice() {
        choose("one", "a.ttf").let { call(it.first, *it.second) }
        val text = call("module.config.export").getString("text")
        assertFalse(text, "a.ttf" in text)
        call("module.config.import", "text" to """{"version":1,"generation":1,"features":{"misc.x":{"options":{"count":4,"font":"font-9/z.ttf"}}}}""")
        val x = call("module.features.list").getJSONArray("features").getJSONObject(0)
        assertEquals(listOf<Any>(4, "font-1/a.ttf"), listOf(x.getJSONArray("options").getJSONObject(0).getInt("value"), x.font()))
        call("module.config.import", "text" to """{"version":1,"generation":1}""")
        assertEquals("font-1/a.ttf", call("module.features.list").getJSONArray("features").getJSONObject(0).font())
        call("module.data.clear")
        assertEquals(emptyList<String>(), kept())
    }

    @Test fun nobodyIsToldASecret() {
        fun set(value: String) = call("module.options.set", "id" to "misc.x", "key" to "key", "value" to value).getJSONArray("options").getJSONObject(4).getString("value")
        fun stored() = config.current.features.getValue("misc.x").options["key"]
        assertEquals("", call("module.features.list").getJSONArray("features").getJSONObject(0).getJSONArray("options").getJSONObject(4).getString("value"))
        val shown = set("sk-1234")
        assertFalse(shown, shown.isEmpty() || "sk" in shown)
        assertEquals(shown, set(shown))
        assertEquals("sk-1234", stored())
        val text = call("module.config.export").getString("text")
        assertFalse(text, "sk-1234" in text)
        call("module.config.import", "text" to """{"version":1,"generation":1,"features":{"misc.x":{"options":{"count":4,"key":"other"}}}}""")
        assertEquals("sk-1234", stored())
        assertEquals("", set(""))
    }

    @Test fun aFileThatIsGoneIsNone() {
        choose("one", "a.ttf").let { call(it.first, *it.second) }
        File(tmp.root, "features/misc.x").deleteRecursively()
        assertEquals("", call("module.features.list").getJSONArray("features").getJSONObject(0).font())
    }

    @Test fun groupsAreStoredAsTheyWereSent() {
        val sent = JSONArray("""[{"name":"Climbing","peers":["wxid_c","wxid_b"],"picture":"data:image/png,x"}]""")
        val shown = call("module.options.set", "id" to "misc.x", "key" to "groups", "value" to sent).getJSONArray("options").getJSONObject(1).getJSONArray("value").getJSONObject(0)
        assertEquals(listOf("Climbing", "[\"wxid_c\",\"wxid_b\"]", "data:image/png,x"), listOf("name", "peers", "picture").map { shown.get(it).toString() })
        val stored = ConfigCodec.decode(File(tmp.root, "config.json").readText()).features.getValue("misc.x").options
        assertEquals(listOf(PeerGroup("Climbing", listOf("wxid_c", "wxid_b"), "data:image/png,x")), OptionValues.parse(peerGroupsOption(), stored["groups"]))
        assertEquals("INVALID_ARGUMENT", code("module.options.set", "id" to "misc.x", "key" to "groups", "value" to JSONArray("""[{"name":"Climbing"}]""")))
    }

    @Test fun anOptionLeavesTheDefaultSwitchAlone() {
        features = FeatureManager(
            listOf(descriptor("misc.on", on = true)), ProcessKind.MAIN, false, { error("unused") }, { config.current }, queries.store, NoContracts, NoSurroundings, { _, _, _ -> },
        )
        endpoints = ManagementEndpoints(features, config, failures, recorder, boot, false, emptyMap(), { it() }, queries, capabilities, mcp, { emptyMap() }, { emptyList() }, { emptyMap() }, ::records, files, {}, settings, ::emptyMap, { "" }, { "" }, emptyMap())
        assertTrue(call("module.options.set", "id" to "misc.on", "key" to "count", "value" to 7).getBoolean("enabled"))
        assertEquals("[\"misc.on\"]", call("module.diagnostics.report").getJSONArray("enabledFeatures").toString())
        val stored = ConfigCodec.decode(File(tmp.root, "config.json").readText())
        assertEquals(FeatureSettings(null, mapOf("count" to 7L)), stored.features["misc.on"])
        assertFalse(call("module.features.set", "id" to "misc.on", "enabled" to false).getBoolean("enabled"))
    }

    @Test fun systemFeatureCannotBeSet() {
        assertEquals("FORBIDDEN", code("module.features.set", "id" to "system.y", "enabled" to false))
    }

    @Test fun unknownIdsAreNotFound() {
        assertEquals("NOT_FOUND", code("module.features.set", "id" to "misc.z", "enabled" to true))
        assertEquals("NOT_FOUND", code("module.options.set", "id" to "misc.x", "key" to "nope", "value" to 1))
        assertEquals("NOT_FOUND", code("module.nope"))
    }

    @Test fun badInputIsInvalidArgument() {
        assertEquals("INVALID_ARGUMENT", code("module.features.set", "id" to "misc.x"))
        assertEquals("INVALID_ARGUMENT", code("module.features.set", "id" to "misc.x", "enabled" to "true"))
        assertEquals("INVALID_ARGUMENT", code("module.options.set", "id" to "misc.x", "key" to "count", "value" to 11))
        assertEquals("INVALID_ARGUMENT", code("module.settings.set", "language" to "fr"))
        assertEquals("INVALID_ARGUMENT", code("module.failures.clear", "ownerType" to "NOPE"))
        assertFalse(File(tmp.root, "config.json").exists())
    }

    @Test fun theAccountIsForThePageOnly() {
        assertEquals("10001", call("module.account.get").getString("uid"))
        assertEquals(Audience.UI_ONLY, endpoints.endpoints.getValue("module.account.get").audience)
    }

    @Test fun picturesAreForThePageOnly() {
        assertEquals("data:7", call("module.peers.pictures", "ids" to JSONArray(listOf("7"))).getJSONObject("pictures").getString("7"))
        for (bad in listOf("7", JSONArray(listOf(7)))) assertEquals("INVALID_ARGUMENT", code("module.peers.pictures", "ids" to bad))
        assertEquals(Audience.UI_ONLY, endpoints.endpoints.getValue("module.peers.pictures").audience)
    }

    @Test fun exportOmitsMcpKeys() {
        config.update { it.copy(global = mapOf("mcp.tokens" to listOf("t"), "ui.language" to "zh-Hant")) }
        val text = call("module.config.export").getString("text")
        assertFalse(text.contains("mcp"))
        assertEquals("zh-Hant", ConfigCodec.decode(text).global["ui.language"])
    }

    @Test fun importIsAllOrNothing() {
        val good = FeatureSettings(true, mapOf("count" to 5L))
        val bad = ModuleConfig(9, mapOf("ui.language" to "zh-Hans"), mapOf("misc.x" to FeatureSettings(true, mapOf("count" to 99L)), "misc.a" to good))
        val before = config.current
        assertEquals("INVALID_ARGUMENT", code("module.config.import", "text" to ConfigCodec.encode(bad)))
        assertEquals("INVALID_ARGUMENT", code("module.config.import", "text" to "{"))
        assertEquals("INVALID_ARGUMENT", code("module.config.import", "text" to ConfigCodec.encode(ModuleConfig(1, mapOf("ui.language" to 5L), emptyMap()))))
        assertEquals(before, config.current)
    }

    @Test fun importKeepsUnknownFeaturesAndLocalMcp() {
        config.update { it.copy(global = mapOf("mcp.port" to 1L)) }
        val imported = ModuleConfig(1, mapOf("mcp.port" to 2L, "ui.language" to "zh-Hant"), mapOf("new.feature" to FeatureSettings(true, mapOf("k" to 1L))))
        call("module.config.import", "text" to ConfigCodec.encode(imported))
        assertEquals(mapOf("mcp.port" to 1L, "ui.language" to "zh-Hant"), config.current.global)
        assertEquals(imported.features, config.current.features)
        assertEquals(2L, config.current.generation)
    }

    @Test fun clearUnlocksTheFeature() {
        call("module.features.set", "id" to "misc.x", "enabled" to true)
        fun fail() {
            recorder.record(OwnerType.FEATURE, "misc.x", FailurePhase.INSTALL, RuntimeException("boom"))
            features.callbackFailed("misc.x")
        }
        fail()
        assertEquals("boom", call("module.diagnostics.get").getJSONArray("failures").getJSONObject(0).getString("message"))
        call("module.failures.clear", "ownerType" to "FEATURE", "ownerId" to "misc.x")
        assertTrue(features.state("misc.x").installed)
        assertEquals(0, failures.all().size)
        fail()
        assertEquals(1, failures.all().size)
        call("module.failures.clear")
        assertTrue(features.state("misc.x").installed)
    }

    @Test fun clearingTheDataForgetsEverything() {
        call("module.features.set", "id" to "misc.x", "enabled" to true)
        call("module.settings.set", "language" to "zh-Hant")
        recorder.record(OwnerType.SYSTEM, "s", FailurePhase.STARTUP, RuntimeException())
        boot.setSafeMode(true)
        val old = File(tmp.root, "config.json.corrupt-1").apply { writeText("x") }
        val background = File(tmp.root, "background").apply { writeText("x") }
        call("module.data.clear")
        assertEquals(emptyMap<String, Any?>(), config.current.global)
        assertFalse(features.state("misc.x").installed)
        assertEquals(0, failures.all().size)
        assertFalse(boot.peek().safeMode)
        assertFalse(old.exists() || background.exists())
        assertEquals(1, rescans)
    }

    @Test fun safeModeTakesEffectAfterRestart() {
        assertTrue(call("module.safe_mode.set", "on" to true).getBoolean("restartRequired"))
        assertTrue(boot.peek().safeMode)
        val d = call("module.diagnostics.get")
        assertFalse(d.getBoolean("safeMode"))
        assertTrue(d.getBoolean("safeModeNextStart"))
        assertFalse(call("module.safe_mode.set", "on" to false).getBoolean("restartRequired"))
    }

    @Test fun queriesAreCountedAndExplained() {
        val r = call("module.queries.get")
        assertEquals(listOf(4, 1, 1), listOf("total", "ok", "pending").map(r::getInt))
        val failed = r.getJSONArray("failed")
        assertEquals(listOf("q.Lost", "q.Below"), (0 until failed.length()).map { failed.getJSONObject(it).getString("id") })
        val chain = failed.getJSONObject(1).getJSONArray("reasons")
        assertEquals("q.Lost", chain.getJSONObject(1).getString("subjectId"))
        assertEquals("AMBIGUOUS: 3 matches", chain.getJSONObject(1).getString("detail"))
        assertEquals("IDLE", r.getJSONObject("scan").getString("state"))
        call("module.queries.rescan")
        assertEquals(1, rescans)
    }

    @Test fun aLockedFeatureTellsWhy() {
        features = FeatureManager(
            listOf(descriptor("misc.x", listOf("q.Below"))), ProcessKind.MAIN, false, { error("unused") }, { config.current }, queries.store, NoContracts, NoSurroundings, { _, _, _ -> },
        )
        endpoints = ManagementEndpoints(features, config, failures, recorder, boot, false, emptyMap(), { it() }, queries, capabilities, mcp, { emptyMap() }, { emptyList() }, { emptyMap() }, ::records, files, {}, settings, ::emptyMap, { "" }, { "" }, emptyMap())
        val x = call("module.features.list").getJSONArray("features").getJSONObject(0)
        assertEquals("LOCKED_QUERY", x.getString("status"))
        assertEquals(2, x.getJSONArray("reasons").length())
    }

    @Test fun reportListsFailedQueries() {
        val q = call("module.diagnostics.report").getJSONObject("queries")
        assertEquals("[{\"id\":\"q.Lost\",\"status\":\"AMBIGUOUS\"},{\"id\":\"q.Below\",\"status\":\"DEPENDENCY_FAILED\"}]", q.getJSONArray("failed").toString())
    }

    @Test fun reportHasNoPaths() {
        val error = UnsatisfiedLinkError("dlopen failed: \"/data/app/~~x1==/com.a-y==/lib/arm64/libdexkit.so\" not found")
        assertThrows(UnsatisfiedLinkError::class.java) { queries.scan { throw error } }
        recorder.record(OwnerType.SYSTEM, "system.queries", FailurePhase.QUERY, error)
        val report = call("module.diagnostics.report")
        assertFalse(report.toString(), report.toString().contains("com.a-y") || report.toString().contains("data/app"))
        assertTrue(report.toString().contains("dlopen failed"))
        assertEquals("java.lang.UnsatisfiedLinkError", report.getJSONObject("queries").getJSONObject("scan").getString("error"))
        assertTrue("the page itself shows all", call("module.queries.get").getJSONObject("scan").getString("error").contains("/data/app"))
    }

    @Test fun reportTellsWhyAFeatureIsLocked() {
        features = FeatureManager(
            listOf(descriptor("misc.x", listOf("q.Below"))), ProcessKind.MAIN, false, { error("unused") }, { config.current }, queries.store, NoContracts, NoSurroundings, { _, _, _ -> },
        )
        endpoints = ManagementEndpoints(features, config, failures, recorder, boot, false, emptyMap(), { it() }, queries, capabilities, mcp, { emptyMap() }, { emptyList() }, { emptyMap() }, ::records, files, {}, settings, ::emptyMap, { "" }, { "" }, emptyMap())
        assertEquals("[\"q.Below\",\"q.Lost\"]", call("module.diagnostics.report").getJSONArray("features").getJSONObject(0).getJSONArray("reasons").toString())
    }

    @Test fun reportHasNoOptionValues() {
        config.update { it.copy(features = mapOf("misc.x" to FeatureSettings(true, mapOf("secret_key" to "secret-value")), "misc.off" to FeatureSettings())) }
        val r = call("module.diagnostics.report")
        assertFalse(r.toString().contains("secret"))
        assertEquals("[\"misc.x\"]", r.getJSONArray("enabledFeatures").toString())
        assertEquals("b1", r.getJSONObject("info").getString("buildId"))
    }

    @Test fun reportMasksNumbersAndDropsMessages() {
        val cause = IllegalStateException("hello from\n123456789")
        recorder.record(OwnerType.FEATURE, "misc.x", FailurePhase.INSTALL, RuntimeException("no contact 123456789", cause))
        recorder.record(OwnerType.SYSTEM, "s", FailurePhase.STARTUP, RuntimeException("disk 123456789 full"))
        val text = call("module.diagnostics.report").toString()
        assertFalse(text, text.contains("3456") || text.contains("contact") || text.contains("hello"))
        assertTrue(text, text.contains("Caused by: java.lang.IllegalStateException") && text.contains("disk 12*****89 full"))
        assertTrue(call("module.diagnostics.get").toString().contains("no contact 123456789"))
    }

    @Test fun theSavedReportIsTheOneToRead() {
        assertThrows(BridgeError::class.java) { call("a.read") }
        assertEquals("Download/Nuke/x.zip", call("module.diagnostics.export").getString("place"))
        val report = JSONObject(saved.single())
        assertEquals("OnePlus", report.getJSONObject("phone").getString("brand"))
        assertEquals("a.read", report.getJSONArray("calls").getJSONObject(0).getString("id"))
        assertEquals(plain(call("module.diagnostics.report")), plain(report))
        assertEquals("a log line", call("module.diagnostics.log").getString("text"))
    }

    @Test fun mcpClientsMayExportAndReadTheLog() {
        fun tools(vararg scopes: Scope) = ModuleTools(endpoints.endpoints).tools(mcpStore.create(TokenSpec("a", scopes.toSet())).token).map { it.name }.filter { it.startsWith("module_diagnostics_") }
        assertEquals(listOf("module_diagnostics_get", "module_diagnostics_report", "module_diagnostics_log"), tools(Scope.ADMIN, Scope.READ))
        assertEquals(listOf("module_diagnostics_export"), tools(Scope.ADMIN, Scope.WRITE))
        assertEquals(emptyList<String>(), tools(Scope.READ, Scope.WRITE))
    }

    @Test fun everyListedEndpointHasAnEffect() {
        val list = endpoints.list()
        val effects = (0 until list.length()).associate { list.getJSONObject(it).getString("id") to list.getJSONObject(it).getString("effect") }
        assertEquals("READ", effects["module.features.list"])
        assertEquals("WRITE", effects["module.config.import"])
        assertEquals("READ", effects["module.account.get"])
        assertEquals("READ", effects["module.peers.list"])
        assertEquals("READ", effects["x.y"])
        assertEquals("READ", effects["module.peers.pictures"])
        assertEquals(34, effects.size)
    }
}

private fun McpStore.create(spec: TokenSpec) = create(spec, "5")
