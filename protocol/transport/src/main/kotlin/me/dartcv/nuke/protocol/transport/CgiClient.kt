package me.dartcv.nuke.protocol.transport

/**
 * A request to WeChat's servers. WeChat puts its BaseRequest with the account in front of [body] as field 1. [cmdId] and
 * [respCmdId] are the numbers of request and answer on the long connection; without them the request goes over HTTP.
 */
class CgiRequest(val uri: String, val cgi: Int, val body: ByteArray, val cmdId: Int = 0, val respCmdId: Int = 0)

sealed interface CgiResult {
    /**
     * The servers answered with [body]. The others are what WeChat reports about its own requests, whose BaseResponse it reads:
     * 0 and 0 after a success, else 4, the servers' code and their words.
     */
    class Ok(val errType: Int, val errCode: Int, val errMsg: String?, val body: ByteArray) : CgiResult

    /** The servers refused the request with a code and sent no message. */
    class Rejected(val errCode: Int, val errMsg: String?) : CgiResult

    class Failed(val reason: CgiFailure, val message: String) : CgiResult
}

enum class CgiFailure {
    /** WeChat's network is not running yet. Nothing was sent. */
    NOT_READY,

    /** WeChat has classes of its own for this request and cannot send a raw one. Nothing was sent. */
    UNSUPPORTED,

    /** WeChat gave up, or there was no answer; whether the servers acted is not known. */
    NO_ANSWER,

    /** The answer belongs to another request or cannot be read. */
    MALFORMED,
}

/** Sends requests through WeChat's own network (docs/08 section 4). */
fun interface CgiClient {
    /** [callback] is called at most once, on any thread; there is no timeout here, and nothing is ever sent again. */
    fun send(request: CgiRequest, callback: (CgiResult) -> Unit)
}
