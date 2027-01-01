package me.dartcv.nuke.feature.automation

import me.dartcv.nuke.capability.Capability
import me.dartcv.nuke.capability.Contract
import me.dartcv.nuke.capability.Risk
import me.dartcv.nuke.capability.client.CapResult
import me.dartcv.nuke.capability.codec.DecodeException
import me.dartcv.nuke.capability.spec.contact.ListFriends
import me.dartcv.nuke.capability.spec.contact.SetRemark
import me.dartcv.nuke.capability.spec.conversation.ListConversations
import me.dartcv.nuke.capability.spec.conversation.MarkRead
import me.dartcv.nuke.capability.spec.conversation.MuteConversation
import me.dartcv.nuke.capability.spec.conversation.PinConversation
import me.dartcv.nuke.capability.spec.group.ListGroupMembers
import me.dartcv.nuke.capability.spec.group.ListGroups
import me.dartcv.nuke.capability.spec.message.AddNote
import me.dartcv.nuke.capability.spec.message.ListMessages
import me.dartcv.nuke.capability.spec.message.SendMessage
import me.dartcv.nuke.capability.spec.moments.CommentPost
import me.dartcv.nuke.capability.spec.moments.LikePost
import me.dartcv.nuke.capability.spec.moments.ListPosts
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.generated.capability.api.GeneratedContracts
import me.dartcv.nuke.i18n.Strings
import org.json.JSONObject

/**
 * The capabilities that a model or a script may use when the user ticks them: what reads, and what changes things that can be put
 * right again. [conversation] is the part of the input that names a conversation, for those that are about one.
 */
enum class Tool(val capability: Capability<*, *>, private val conversation: String? = null) {
    LIST_FRIENDS(ListFriends),
    LIST_GROUPS(ListGroups),
    GROUP_MEMBERS(ListGroupMembers, "group"),
    LIST_CONVERSATIONS(ListConversations),
    LIST_MESSAGES(ListMessages, "peer"),
    LIST_POSTS(ListPosts),
    SEND_MESSAGE(SendMessage, "peer"),
    ADD_NOTE(AddNote, "peer"),
    MARK_READ(MarkRead, "peer"),
    MUTE(MuteConversation, "peer"),
    PIN(PinConversation, "peer"),
    SET_REMARK(SetRemark, "peer"),
    LIKE_POST(LikePost),
    COMMENT_POST(CommentPost),
    ;

    internal val contract: Contract<*, *> by lazy { GeneratedContracts.capabilities.single { it.capability === capability } }

    /** For programs. */
    val id: String get() = name.lowercase()

    /** For people. */
    val title: String get() = Strings.byName("cap_${contract.id.replace('.', '_')}_title")
    val changes: Boolean get() = contract.risk != Risk.READ

    /** Throws a [DecodeException] when [input] is not what the capability takes; what its message says holds nothing of the input. */
    internal fun prepare(input: JSONObject): ToolCall {
        val call = ToolCall.of(this, contract, input, conversation?.let { if (input.isNull(it)) "" else input.optJSONObject(it)?.getString("id") ?: input.getString(it) })
        // All conversations at once are for the user alone.
        if (call.conversation?.isEmpty() == true) throw DecodeException("$.$conversation", "is missing")
        return call
    }
}

/** A capability with its input, which has the right form. [conversation] is the id of the one that it is about, if it is about one. */
internal class ToolCall private constructor(
    val tool: Tool,
    val input: JSONObject,
    val conversation: String?,
    private val run: (FeatureScope) -> CapResult<JSONObject>,
) {
    /** Waits. The feature names the capability in its @Requires or @Optional. */
    fun execute(scope: FeatureScope): CapResult<JSONObject> = run(scope)

    companion object {
        fun <Q : Any, R : Any> of(tool: Tool, contract: Contract<Q, R>, input: JSONObject, conversation: String?): ToolCall {
            val request = contract.request.decode(input, "$")
            return ToolCall(tool, input, conversation) { scope ->
                when (val result = scope.caps.newCall(contract.capability, request).execute()) {
                    is CapResult.Ok -> CapResult.Ok(contract.response.encode(result.value) as JSONObject)
                    is CapResult.Err -> result
                }
            }
        }
    }
}
