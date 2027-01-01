package me.dartcv.nuke.query.defs

import me.dartcv.nuke.query.MethodQuery
import me.dartcv.nuke.runtime.annotation.DependsOn
import me.dartcv.nuke.runtime.annotation.QueryGroup
import java.lang.reflect.Modifier

/**
 * The path of a raw request through WeChat's network (docs/08 section 4). WeChat sends such requests itself, for scripts of its own:
 * [RawSender] puts two messages made for this into a builder, builds the envelope and hands it over. All others are found from there.
 */
@QueryGroup("protocol")
object ProtocolQueries {
    /** WeChat's own sender of raw requests, by the line it logs. Only what it uses is of interest; it answers to a script. */
    object RawSender : MethodQuery(version = 1, {
        matcher { usingEqStrings("do cgi cmdId=", ", cgiUrl=") }
    })

    /** Makes a request of bytes; WeChat puts its BaseRequest in front of them. The name of that field is kept, for JSON. */
    @DependsOn(RawSender::class)
    object RawRequest : MethodQuery(version = 1, { context ->
        matcher {
            name = "<init>"
            paramTypes("byte[]")
            declaredClass { superClass { addFieldForName("BaseRequest") } }
            addCaller(context.descriptor(RawSender))
        }
    })

    /** Makes the message for the answer. It reads nothing of the bytes, not even the BaseResponse, and keeps them. */
    @DependsOn(RawSender::class)
    object RawResponse : MethodQuery(version = 1, { context ->
        matcher {
            name = "<init>"
            paramCount = 0
            declaredClass { superClass { addFieldForName("BaseResponse") } }
            addCaller(context.descriptor(RawSender))
        }
    })

    /** The bytes that a message was read from, for all of WeChat's messages. The method's name is kept, the class's is not. */
    object MessageBytes : MethodQuery(version = 1, {
        matcher {
            name = "initialProtobufBytes"
            returnType = "byte[]"
            paramCount = 0
        }
    })

    /** Builds the envelope of a request; its class is the builder. */
    @DependsOn(RawSender::class, Dispatch::class)
    object BuildEnvelope : MethodQuery(version = 1, { context ->
        matcher {
            returnType = context.parametersOf(Dispatch)[0]
            paramCount = 0
            addCaller(context.descriptor(RawSender))
        }
    })

    /**
     * Hands an envelope to WeChat's queue of requests: the envelope, the callback, where that runs, and whether WeChat's other process
     * may send it. Null when nothing was sent. Anchored on what it logs without an envelope.
     */
    object Dispatch : MethodQuery(version = 1, {
        matcher {
            modifiers(Modifier.PUBLIC or Modifier.STATIC)
            paramTypes(null, null, "java.util.concurrent.Executor", "boolean")
            usingEqStrings("MicroMsg.RunCgi", "ERROR: Param CommReqResp is null")
        }
    })
}
