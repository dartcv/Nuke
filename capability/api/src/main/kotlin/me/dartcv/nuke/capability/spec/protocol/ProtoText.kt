package me.dartcv.nuke.capability.spec.protocol

internal object ProtoText {
    const val MESSAGE = "Field numbers are the keys. Integers and booleans are varints, strings are text, objects are nested messages, arrays repeat a field. " +
        "Other values: {\"\$hex\":\"..\"}, {\"\$base64\":\"..\"}, {\"\$fixed32\":1}, {\"\$fixed64\":\"1\"}, {\"\$varint\":\"1\"}, {\"\$group\":{..}}."
}
