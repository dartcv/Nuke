package me.dartcv.nuke.capability.spec.protocol

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.CapabilitySpec
import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Risk
import org.json.JSONObject

@CapabilitySpec(id = "protocol.proto_encode", risk = Risk.READ, summary = "Encode a JSON object with field numbers as keys to protobuf.")
object ProtoEncode : Capability<ProtoEncode.Request, ProtoEncode.Response> {
    @Model
    data class Request(@Doc(ProtoText.MESSAGE) val message: JSONObject)

    @Model
    data class Response(val bytes: ByteArray)
}
