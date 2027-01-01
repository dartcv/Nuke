package me.dartcv.nuke.ksp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HandlerProcessorTest {
    @get:Rule val tmp = TemporaryFolder()

    private val contracts = """
        package fixture.h
        import me.dartcv.nuke.capability.*
        import me.dartcv.nuke.capability.spi.*
        import me.dartcv.nuke.feature.api.*
        import me.dartcv.nuke.query.*
        import me.dartcv.nuke.runtime.annotation.*
        import me.dartcv.nuke.runtime.hook.HookService
        @Model data class Q(val a: Int)
        @CapabilitySpec(id = "a.one", risk = Risk.READ, summary = "S.") object One : Capability<Q, Unit>
        @CapabilitySpec(id = "a.two", risk = Risk.READ, summary = "S.") object Two : Capability<Unit, Q>
        @CapabilitySpec(id = "module.x", risk = Risk.READ, summary = "S.", audience = Audience.ADMIN) object Admin : Capability<Unit, Unit>
        @EventSpec(id = "a.happened", risk = Risk.READ, summary = "S.") object Happened : Event<Q>
        @QueryGroup("m") object G { object A : ClassQuery(1, {}); object B : ClassQuery(1, {}) }
        abstract class OneBase : Handler<Q, Unit> { override fun handle(ctx: HandlerContext, request: Q, reply: Reply<Unit>) {} }
        abstract class TwoBase : Handler<Unit, Q> { override fun handle(ctx: HandlerContext, request: Unit, reply: Reply<Q>) {} }
        abstract class Source : Bootstrappable { override fun bootstrap() {} }
        abstract class Entry : FeatureEntry { override fun FeatureScope.install() {} }
    """.trimIndent() + "\n"

    private fun run(body: String, mode: String = "module") = KspHarness(tmp.root).run(
        mapOf(Fixtures.FEATURE_API, Fixtures.QUERY_API, "H.kt" to contracts + body.trimIndent()), mapOf("nuke.module" to "impl", "nuke.mode" to mode),
    )

    private fun fails(message: String, body: String, mode: String = "module") {
        val r = run(body, mode)
        assertFalse("expected: $message", r.ok)
        assertEquals(listOf(message), r.errors)
        assertTrue(r.files.isEmpty())
    }

    @Test fun listsHandlersAndSources() {
        val r = run(
            """
            @CapabilityHandler(Two::class, thread = HandlerThread.MAIN, stage = Stage.CRITICAL) @Requires(queries = [G.A::class], capabilities = [One::class])
            @Optional(queries = [G.B::class], events = [Happened::class])
            internal class H2(private val q: QueryResults, h: HookService) : TwoBase()
            @CapabilityHandler(One::class) class H1 : OneBase()
            @EventSource(Happened::class) @Requires(queries = [G.A::class]) class S(sink: EventSink<Q>, h: HookService) : Source()
            """,
        )
        assertTrue(r.errors.toString(), r.ok)
        val text = r.files.getValue("kotlin/me/dartcv/nuke/generated/impl/GeneratedHandlers.kt")
        val one = "HandlerDescriptor(\"a.one\", HandlerThread.WORKER, Stage.EARLY, Needs(emptyList(), emptyList(), emptyList(), emptyList())) { fixture.h.H1() },"
        val two = "HandlerDescriptor(\"a.two\", HandlerThread.MAIN, Stage.CRITICAL, Needs(listOf(\"m.A\"), listOf(\"m.B\"), listOf(\"a.one\"), listOf(\"a.happened\"))) " +
            "{ fixture.h.H2(it.queries, it.hooks) },"
        val source = "EventSourceDescriptor(\"a.happened\", Stage.EARLY, Needs(listOf(\"m.A\"), emptyList(), emptyList(), emptyList())) " +
            "{ fixture.h.S(it.sink(fixture.h.Happened), it.hooks) },"
        for (line in listOf(one, two, source)) assertTrue(text, text.contains(line))
        assertTrue(text, text.indexOf(one) < text.indexOf(two))
        val index = r.files.getValue("kotlin/me/dartcv/nuke/generated/index/ImplIndex.kt")
        assertTrue(index, index.contains("handlerRegistry = \"me.dartcv.nuke.generated.impl.GeneratedHandlers\""))
        assertTrue(index, index.contains("handlers = [\"a.one\", \"a.two\"]") && index.contains("sources = [\"a.happened\"]"))
        assertTrue(index, index.contains("uses = [\"@a.happened>m.A\", \"@a.two>m.A\", \"@a.two>@a.one\", \"@a.two?m.B\", \"@a.two?@a.happened\"]"))
    }

    @Test fun aGenericBaseClassIsFollowed() {
        val base = "abstract class Mid<X : Any, Y : Any> : Handler<Y, X> { override fun handle(ctx: HandlerContext, request: Y, reply: Reply<X>) {} }\n"
        val r = run(base + "@CapabilityHandler(One::class) class H : Mid<Unit, Q>()")
        assertTrue(r.errors.toString(), r.ok)
        fails("fixture.h.H: must implement Handler with the types of fixture.h.One", base + "@CapabilityHandler(One::class) class H : Mid<Q, Unit>()")
    }

    @Test fun featuresNameContracts() {
        val r = run(
            """
            @Feature(id = "chat.x", category = Category.CHAT) @Requires(capabilities = [One::class], events = [Happened::class]) @Optional(capabilities = [Two::class])
            class X : Entry()
            """,
        )
        assertTrue(r.errors.toString(), r.ok)
        val text = r.files.getValue("kotlin/me/dartcv/nuke/generated/impl/GeneratedFeatures.kt")
        assertTrue(text, text.contains("requiredContracts = listOf(\"a.one\", \"a.happened\"),") && text.contains("optionalContracts = listOf(\"a.two\"),"))
        val index = r.files.getValue("kotlin/me/dartcv/nuke/generated/index/ImplIndex.kt")
        assertTrue(index, index.contains("\"chat.x>@a.one\", \"chat.x>@a.happened\", \"chat.x?@a.two\""))
    }

    @Test fun rejectsWrongHandlers() {
        fails("fixture.h.H: must be a class with a visible constructor that is not private, abstract, inner or generic", "@CapabilityHandler(One::class) object H : OneBase()")
        fails("fixture.h.H: must be a class with a visible constructor that is not private, abstract, inner or generic", "@CapabilityHandler(One::class) class H private constructor() : OneBase()")
        fails("fixture.h.H: must implement Handler with the types of fixture.h.One", "@CapabilityHandler(One::class) class H : TwoBase()")
        fails("fixture.h.S: must implement Bootstrappable", "@EventSource(Happened::class) class S")
        fails("fixture.h.H: cannot inject String", "@CapabilityHandler(One::class) class H(a: String) : OneBase()")
        fails("fixture.h.H: cannot inject EventSink", "@CapabilityHandler(One::class) class H(a: EventSink<Q>) : OneBase()")
        fails("fixture.h.S: cannot inject EventSink<Unit>, its event carries Q", "@EventSource(Happened::class) class S(a: EventSink<Unit>) : Source()")
        fails("Contract a.one has more than one handler or source: fixture.h.H, fixture.h.I", "@CapabilityHandler(One::class) class H : OneBase()\n@CapabilityHandler(One::class) class I : OneBase()")
        fails("fixture.h.H: fixture.h.Bare is not a @CapabilitySpec object", "object Bare : Capability<Q, Unit>\n@CapabilityHandler(Bare::class) class H : OneBase()")
    }

    @Test fun rejectsWrongDependencies() {
        val feature = "@Feature(id = \"chat.x\", category = Category.CHAT)"
        fails("fixture.h.X: fixture.h.Admin is not for features", "$feature @Requires(capabilities = [Admin::class]) class X : Entry()")
        fails("fixture.h.X: fixture.h.G is not a @EventSpec object", "$feature @Requires(events = [G::class]) class X : Entry()")
        fails("fixture.h.X lists a.one as both required and optional", "$feature @Requires(capabilities = [One::class]) @Optional(capabilities = [One::class]) class X : Entry()")
        fails("fixture.h.X is a system feature and never locked; use @Optional",
            "@Feature(id = \"system.x\", category = Category.CHAT) @Requires(capabilities = [One::class]) class X : Entry()")
        fails("@Requires is only supported on a @Feature, @CapabilityHandler or @EventSource class", "@Requires(capabilities = [One::class]) class X")
    }

    @Test fun theCatalogChecksTheWholeGraph() {
        val handlers = "@CapabilityHandler(Two::class) class H2 : TwoBase()\n@CapabilityHandler(Admin::class) class H3 : Handler<Unit, Unit> { override fun handle(ctx: HandlerContext, request: Unit, reply: Reply<Unit>) {} }\n"
        val r = run(handlers + "@CapabilityHandler(One::class) @Requires(queries = [G.A::class, G.B::class]) class H1 : OneBase()\n" +
            "@Feature(id = \"chat.x\", category = Category.CHAT) @Requires(capabilities = [One::class]) class X : Entry()", "aggregate")
        assertTrue(r.errors.toString(), r.ok)
        assertTrue(r.warnings.toString(), "Contract a.happened has no handler or source" in r.warnings)
        assertTrue(r.warnings.none { it.contains("a.one") || it.contains("m.A") })
        val catalog = r.files.getValue("kotlin/me/dartcv/nuke/generated/impl/ModuleCatalog.kt")
        assertTrue(catalog, catalog.contains("val handlers: List<HandlerDescriptor>") && catalog.contains("GeneratedHandlers.handlers,"))
        val json = r.files.getValue("resources/catalog.json")
        assertTrue("a feature is locked through a capability", json.contains("{\"id\":\"m.A\",\"module\":\"impl\",\"dependsOn\":[],\"locks\":[\"chat.x\"]}"))
        fails("Capability dependency cycle: a.one -> a.two -> a.one", "@CapabilityHandler(One::class) @Requires(capabilities = [Two::class]) class H1 : OneBase()\n" +
            "@CapabilityHandler(Two::class) @Optional(capabilities = [One::class]) class H2 : TwoBase()", "aggregate")
    }
}
