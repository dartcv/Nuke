package me.dartcv.nuke.capability.model

import me.dartcv.nuke.capability.Doc
import me.dartcv.nuke.capability.Model
import me.dartcv.nuke.capability.Pattern
import me.dartcv.nuke.capability.Size
import me.dartcv.nuke.capability.Variant

@Model
data class Peer(
    @Doc("Conversation type.") val type: PeerType,
    @Doc("WeChat's conversation id, as the lists of friends and groups give it: the friend's wxid, or the group's id with @chatroom.")
    @Size(min = 1, max = 128) val id: String,
)

enum class PeerType { FRIEND, GROUP }

/** What a message has in it; a message of WeChat has one thing. What names a file can only be sent: who receives it gets [Other]. */
@Model
sealed interface Element {
    /** The size is WeChat's limit for what the user types. Of Latin letters alone it takes twice as many. */
    @Variant("text")
    data class Text(@Size(min = 1, max = 8_192) val text: String) : Element

    /** So that a receiver knows there was something. */
    @Variant("other")
    data class Other(@Doc("WeChat's number of the kind, such as 3 for a picture. Received only.") val kind: Int) : Element

    @Variant("picture")
    data class Picture(
        @Doc(FILE) @Size(1, 1_024) val file: String,
        @Doc("Send the picture as it is, not a smaller copy.") val original: Boolean = false,
    ) : Element

    @Variant("video")
    data class Video(@Doc(FILE) @Size(1, 1_024) val file: String) : Element

    @Variant("voice")
    data class Voice(
        @Doc("$FILE Any sound that Android plays, or a SILK file. WeChat's voices end after 60 seconds; the rest is left out.")
        @Size(1, 1_024) val file: String,
    ) : Element

    @Variant("sticker")
    data class Sticker(@Doc("$FILE A GIF, PNG or JPEG.") @Size(1, 1_024) val file: String) : Element

    @Variant("file")
    data class Document(
        @Doc(FILE) @Size(1, 1_024) val file: String,
        @Doc("The name that the others see; null for the file's own.") @Size(1, 255) val name: String? = null,
    ) : Element

    /** From no app and no account: it names none, and there is no way to say one. */
    @Variant("link")
    data class Link(
        @Size(1, 200) val title: String,
        @Doc("Opened by a tap; http or https.") @Pattern("^https?://\\S+$") @Size(1, 2_048) val url: String,
        @Doc("A few lines below the title.") @Size(0, 500) val text: String = "",
        @Doc("$FILE A small picture beside the text; null for none.") @Size(1, 1_024) val picture: String? = null,
    ) : Element

    private companion object {
        /** An MCP client may be led astray by a message that it read, so it gets at nothing that the user did not put there for it. */
        const val FILE = "Sent only. The name of a file that the user has put into Android/data/com.tencent.mm/files/nuke/send on the phone; others are refused."
    }
}
