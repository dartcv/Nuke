package me.dartcv.nuke.capability.impl.message

/** WeChat's messages have their columns as private fields of a base class. */
@Suppress("unused", "PropertyName") // Read by name.
open class FakeColumns(
    private val field_talker: String?, private val field_content: String?, private val field_type: Int, private val field_msgSvrId: Long,
    private val field_status: Int, private val field_isSend: Int, private val field_createTime: Long,
)

class FakeMessage(
    talker: String? = "wxid_a", content: String? = "hello", type: Int = 1, serverId: Long = 9007199254740993, status: Int = 3, isSend: Int = 0,
    createTime: Long = 1_700_000_000_123,
) : FakeColumns(talker, content, type, serverId, status, isSend, createTime)
