package me.dartcv.nuke.capability.model

/**
 * WeChat's conversation ids. That of a group ends with @chatroom, or with @im.chatroom when people of WeCom are in it. That of a
 * person is the wxid, which has any form in old accounts and ends with @openim for people of WeCom.
 */
object Conversations {
    /** WeChat's own accounts, put together from the lists by which its pages leave them out. */
    private val SYSTEM = setOf(
        "appbrand_notify_message", "appbrandcustomerservicemsg", "blogapp", "cardpackage", "conversationboxservice", "facebookapp",
        "feedsapp", "filehelper", "floatbottle", "fmessage", "helper_entry", "lbsapp", "linkedinplugin", "masssendapp", "medianote",
        "meishiapp", "message_fold", "newsapp", "notifymessage", "officialaccounts", "opencustomerservicemsg", "pc_share", "qmessage",
        "qqfriend", "qqmail", "qqsync", "readerapp", "schedule_message", "service_officialaccounts", "shakeapp", "tmessage", "topstoryapp",
        "voiceinputapp", "voicevoipapp", "voipapp", "weibo", "weixin",
    )

    fun isGroup(id: String): Boolean = id.endsWith("@chatroom") || id.endsWith("@im.chatroom")

    /** Accounts of companies and media. With an @ it would be a mini program. */
    fun isOfficial(id: String): Boolean = id.startsWith("gh_") && '@' !in id

    /** Null for a conversation that is neither with a person nor with a group: those of official accounts and of WeChat itself. */
    fun peerOf(id: String): Peer? = when {
        isGroup(id) -> Peer(PeerType.GROUP, id)
        isPerson(id) -> Peer(PeerType.FRIEND, id)
        else -> null
    }

    /** Other ids with an @ are those of customer services, mini programs and people of other networks. */
    private fun isPerson(id: String): Boolean =
        if ('@' in id) id.endsWith("@openim") else id.isNotEmpty() && !isOfficial(id) && id !in SYSTEM
}
