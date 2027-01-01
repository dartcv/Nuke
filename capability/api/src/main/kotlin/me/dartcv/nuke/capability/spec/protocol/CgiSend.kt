package me.dartcv.nuke.capability.spec.protocol

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Pattern
import me.dartcv.nuke.capability.Range
import me.dartcv.nuke.capability.Risk

@CapabilitySpec(
    id = "protocol.cgi_send", risk = Risk.DESTRUCTIVE, timeoutMs = 30_000,
    summary = "Send a request to WeChat's servers as the current account. After a TIMEOUT the servers may have acted.",
)
object CgiSend : Capability<CgiSend.Request, CgiSend.Response> {
    @Model
    data class Request(
        @Doc("Path of the request, such as /cgi-bin/micromsg-bin/getprofile.") @Pattern("^/[!-~]{1,255}$(?!\\n)") val uri: String,
        @Doc("The number that WeChat gives this kind of request.") @Range(min = 1) val cgi: Int,
        @Doc("The protobuf message without field 1, where WeChat itself puts its BaseRequest; up to 4 MiB.") val body: ByteArray,
        @Doc("The request's number on WeChat's long connection; 0 sends it over HTTP only.") @Range(min = 0) val cmdId: Int = 0,
        @Doc("The answer's number on WeChat's long connection; 0 if it has none.") @Range(min = 0) val respCmdId: Int = 0,
    )

    @Model
    data class Response(
        @Doc("WeChat's kind of error: 0 after a success, 4 when the answer is a refusal.") val errType: Int,
        @Doc("The servers' code, 0 after a success.") val errCode: Int,
        @Doc("The servers' words about a refusal.") val errMsg: String?,
        @Doc("The protobuf message of the answer; field 1 is its BaseResponse.") val body: ByteArray,
    )
}
