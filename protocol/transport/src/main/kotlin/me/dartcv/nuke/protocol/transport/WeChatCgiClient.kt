package me.dartcv.nuke.protocol.transport

import me.dartcv.nuke.host.reflect.HostProxy
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.protocol.codec.ProtoException
import me.dartcv.nuke.protocol.codec.ProtoMessage
import me.dartcv.nuke.query.QueryResults
import me.dartcv.nuke.query.defs.ProtocolQueries
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Sends a request the way WeChat's own sender of raw requests does: two raw messages in an envelope, handed to the queue of all of
 * WeChat's requests. Nothing is hooked, and WeChat's own requests do not pass here. Needs the queries in ProtocolQueries.
 */
class WeChatCgiClient(private val queries: QueryResults) : CgiClient {
    private val newRequest by lazy { queries.constructor(ProtocolQueries.RawRequest).apply { isAccessible = true } }
    private val newResponse by lazy { queries.constructor(ProtocolQueries.RawResponse).apply { isAccessible = true } }
    private val builder by lazy {
        EnvelopeBuilder(queries.method(ProtocolQueries.BuildEnvelope), newRequest.newInstance(ByteArray(0)), newResponse.newInstance())
    }

    override fun send(request: CgiRequest, callback: (CgiResult) -> Unit) {
        val answered = AtomicBoolean()
        val answer = { result: CgiResult -> if (answered.compareAndSet(false, true)) callback(result) }
        if (request.cgi in OWN_CLASSES) {
            return answer(CgiResult.Failed(CgiFailure.UNSUPPORTED, "Request ${request.cgi} belongs to WeChat's login, which cannot send a raw one"))
        }
        val response = newResponse.newInstance()
        val envelope = builder.build(request, newRequest.newInstance(request.body), response)
        val dispatch = queries.method(ProtocolQueries.Dispatch)
        val listener = HostProxy.create(dispatch.parameterTypes[1]) { _, arguments ->
            builder.takeNumberOut(envelope)
            null.also { answer(result(arguments, envelope, response)) }
        }
        // The callback runs where the answer arrives, before WeChat's queue goes on. That can be the main thread, so it does little.
        val scene = Members.invoke(dispatch, null, envelope, listener, Executor { it.run() }, false)
        if (scene == null) answer(CgiResult.Failed(CgiFailure.NOT_READY, "WeChat's network is not running yet"))
    }

    /** Runs inside WeChat, so nothing may be thrown. */
    private fun result(arguments: Array<Any?>, envelope: Any, response: Any): CgiResult = try {
        val (errType, errCode, errMsg, answered) = arguments
        when {
            answered !== envelope -> CgiResult.Failed(CgiFailure.MALFORMED, "The answer belongs to another request")
            errType == SERVER -> CgiResult.Rejected(errCode as Int, (errMsg as String?)?.ifEmpty { null })
            errType != 0 || errCode != 0 -> CgiResult.Failed(CgiFailure.NO_ANSWER, "WeChat's network gave up with error type $errType, code $errCode")
            else -> read(Members.invoke(queries.method(ProtocolQueries.MessageBytes), response) as ByteArray?)
        }
    } catch (e: Exception) {
        CgiResult.Failed(CgiFailure.MALFORMED, "The answer cannot be read: ${e.javaClass.name}")
    }

    /** WeChat reads the BaseResponse of its own messages and reports a refusal in it as an error. It does not look into raw ones. */
    private fun read(body: ByteArray?): CgiResult {
        if (body == null) return CgiResult.Failed(CgiFailure.NO_ANSWER, "WeChat ended the request without an answer")
        val base = try {
            ProtoMessage.parse(body).message(1)
        } catch (_: ProtoException) {
            return CgiResult.Failed(CgiFailure.MALFORMED, "The answer is no protobuf message")
        }
        val code = base?.long(1)?.toInt() ?: 0
        return CgiResult.Ok(if (code == 0) 0 else SERVER, code, base?.message(2)?.bytes(1)?.decodeToString()?.ifEmpty { null }, body)
    }

    private companion object {
        /** WeChat's kind of error for what its servers refused. */
        const val SERVER = 4

        /** Logging in, registering and the servers' key: WeChat casts these messages to its own classes, in the middle of its network. */
        val OWN_CLASSES = setOf(126, 252, 381, 701, 702, 763, 877, 3941)
    }
}

/**
 * WeChat's builder of envelopes. The names of its fields change with every version, and nothing else tells them apart. So the first
 * envelope, which is never sent, gets another number in each of them, and its getters, whose names stay, say what is where.
 */
private class EnvelopeBuilder(private val build: Method, trialRequest: Any, trialResponse: Any) {
    private val create = build.declaringClass.getDeclaredConstructor().apply { isAccessible = true }
    private val uri: Field
    private val request: Field
    private val response: Field
    private val cgi: Field
    private val cmdId: Field
    private val respCmdId: Field

    /** Where the envelope itself has the request's number. */
    private val number: Field

    init {
        val fields = build.declaringClass.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }.onEach { it.isAccessible = true }
        val messages = fields.filter { it.type != Any::class.java && it.type.isInstance(trialRequest) && it.type.isInstance(trialResponse) }
        val numbers = fields.filter { it.type == Int::class.javaPrimitiveType }
        check(messages.size == 2) { "WeChat's envelope has ${messages.size} messages" }
        uri = fields.single { it.type == String::class.java }

        val trial = create.newInstance()
        uri.set(trial, "/")
        messages[0].set(trial, trialRequest)
        messages[1].set(trial, trialResponse)
        numbers.forEachIndexed { i, field -> field.setInt(trial, i + 1) }
        val envelope = checkNotNull(Members.invoke(build, trial))
        val sent = checkNotNull(Members.call(envelope, "getReqObjImp"))
        val expected = checkNotNull(Members.call(envelope, "getRespObj"))
        fun numberIn(owner: Any, getter: String) = numbers[Members.call(owner, getter) as Int - 1]
        cgi = numberIn(envelope, "getType")
        number = envelope.javaClass.declaredFields.single {
            it.type == Int::class.javaPrimitiveType && it.apply { isAccessible = true }.getInt(envelope) == cgi.getInt(trial)
        }
        cmdId = numberIn(sent, "getCmdId")
        respCmdId = numberIn(expected, "getCmdId")
        val inOrder = sent.javaClass.declaredFields.any { it.apply { isAccessible = true }.get(sent) === trialRequest }
        request = messages[if (inOrder) 0 else 1]
        response = messages[if (inOrder) 1 else 0]
    }

    fun build(from: CgiRequest, message: Any, answer: Any): Any {
        val builder = create.newInstance()
        uri.set(builder, from.uri)
        request.set(builder, message)
        response.set(builder, answer)
        cgi.setInt(builder, from.cgi)
        cmdId.setInt(builder, from.cmdId)
        respCmdId.setInt(builder, from.respCmdId)
        return checkNotNull(Members.invoke(build, builder))
    }

    /**
     * When a request is over, WeChat's queue tells all listeners for its number. Those wait for a request of their own: some cast
     * whatever comes to its class, which would crash WeChat, others would take this answer for theirs. No request has the number 0.
     */
    fun takeNumberOut(envelope: Any) = number.setInt(envelope, 0)
}
