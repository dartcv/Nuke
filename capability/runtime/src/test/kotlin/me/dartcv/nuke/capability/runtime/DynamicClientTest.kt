package me.dartcv.nuke.capability.runtime

import me.dartcv.nuke.capability.Audience
import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Contract
import me.dartcv.nuke.capability.HandlerThread
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.client.Caller
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.client.ErrorCode
import me.dartcv.nuke.capability.codec.Codec
import me.dartcv.nuke.capability.codec.Codecs
import me.dartcv.nuke.capability.codec.ObjectReader
import me.dartcv.nuke.capability.spi.Handler
import me.dartcv.nuke.capability.spi.HandlerContext
import me.dartcv.nuke.capability.spi.Reply
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicClientTest {
    private object Half : Capability<Double, Double>

    private val number = object : Codec<Double> {
        override fun encode(value: Double): Any = JSONObject().put("n", Codecs.DOUBLE.encode(value))
        override fun decode(json: Any?, path: String): Double = ObjectReader(json, path, setOf("n")).required("n", Codecs.DOUBLE)
    }
    private val secret = Echo("u.only", audience = Audience.UI_ONLY)
    private val threads = FakeThreads()
    private val observer = RecordingObserver()
    private val rt = CapabilityRuntime(
        listOf(Contract(Half, "math.half", Risk.READ, Audience.PUBLIC, "Halves.", 1_000, number, number, "{\"in\":1}", "{\"out\":1}")) +
            listOf(Echo("z.secret", audience = Audience.UI_ONLY).contract, Echo("a.admin", audience = Audience.ADMIN).contract, secret.contract),
        emptyList(),
        listOf(HandlerBinding("math.half", object : Handler<Double, Double> {
            override fun handle(ctx: HandlerContext, request: Double, reply: Reply<Double>) = reply.ok(if (request < 0) Double.NaN else request / 2)
        }, HandlerThread.WORKER, emptySet()), secret.binding),
        emptySet(), threads, observer, { emptyList() }, { null }, { _, c -> c.audience == Audience.PUBLIC },
        { caller, _, input -> caller.tokenId == "t" && input.getDouble("n") < 10 },
    )

    private fun call(input: String, id: String = "math.half", caller: Caller = Caller.WebUi): CapResult<JSONObject> {
        lateinit var result: CapResult<JSONObject>
        rt.dynamic.callJson(id, JSONObject(input), caller).enqueue { result = it }
        threads.runWorkers()
        return result
    }

    private fun error(result: CapResult<JSONObject>) = (result as CapResult.Err).error

    @Test fun answersInJson() {
        assertEquals("{\"n\":1.5}", (call("{\"n\":3}") as CapResult.Ok).value.toString())
        assertEquals("the same path as typed calls", listOf("math.half"), rt.audit.entries().map { it.capabilityId })
    }

    @Test fun wrongInputNamesTheField() {
        val error = error(call("{\"n\":\"3\"}"))
        assertEquals(ErrorCode.INVALID_ARGUMENT to "$.n: expected a number", error.code to error.message)
    }

    @Test fun anAnswerThatIsNotJsonIsADefect() {
        assertEquals(ErrorCode.INTERNAL, error(call("{\"n\":-1}")).code)
        assertEquals(listOf("failed math.half IllegalArgumentException false"), observer.log)
        assertEquals(ErrorCode.INTERNAL, rt.audit.entries().single().code)
    }

    @Test fun refusalsAreAudited() {
        call("{}", id = "u.only", caller = Caller.Mcp("t"))
        call("{\"n\":\"3\"}")
        assertEquals(listOf(ErrorCode.FORBIDDEN, ErrorCode.INVALID_ARGUMENT), rt.audit.entries().map { it.code })
    }

    @Test fun tokensReachOnlyTheirConversations() {
        assertTrue(call("{\"n\":3}", caller = Caller.Mcp("t")) is CapResult.Ok)
        assertEquals(ErrorCode.FORBIDDEN, error(call("{\"n\":30}", caller = Caller.Mcp("t"))).code)
        assertEquals("wrong input first", ErrorCode.INVALID_ARGUMENT, error(call("{}", caller = Caller.Mcp("t"))).code)
        assertTrue("only tokens are limited", call("{\"n\":30}") is CapResult.Ok)
        assertEquals(listOf(null, ErrorCode.FORBIDDEN, ErrorCode.INVALID_ARGUMENT, null), rt.audit.entries().map { it.code })
    }

    @Test fun nobodyCanPoseAsAFeature() {
        for (caller in listOf(Caller.Feature("chat.x"), Caller.Capability("a.b"))) {
            assertEquals(ErrorCode.FORBIDDEN, error(call("{\"wrong\":1}", caller = caller)).code)
        }
        assertEquals(ErrorCode.FORBIDDEN, error(call("{}", id = "u.only", caller = Caller.Mcp("t"))).code)
        assertEquals(ErrorCode.UNAVAILABLE, error(call("{}", id = "no.such")).code)
    }

    @Test fun describesWhatTheCallerMayUse() {
        val all = rt.dynamic.describe(Caller.WebUi)
        assertEquals(listOf("a.admin", "math.half", "u.only", "z.secret"), all.map { it.id })
        assertEquals(listOf(false, true, true, false), all.map { it.available })
        assertEquals(listOf("math.half"), rt.dynamic.describe(Caller.Mcp("t")).map { it.id })
        assertEquals("{\"in\":1}" to "{\"out\":1}", all[1].inputSchema to all[1].outputSchema)
        assertEquals(emptyList<Any>(), rt.dynamic.describe(Caller.Feature("chat.x")))
    }
}
