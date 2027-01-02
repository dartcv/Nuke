package me.dartcv.nuke.feature.api

import me.dartcv.nuke.capability.model.Conversations

/**
 * What a dialog in WeChat shows; the module's page draws it (docs/10 section 11). All texts are ready to be read. They may
 * come from a chat, so none of this goes into a log.
 */
class DialogContent(
    val title: String,
    val text: String = "",
    /** To choose from: one by a tap, which is the answer, or with a [limit] up to so many, which the buttons get. */
    val items: List<String> = emptyList(),
    val limit: Int = 0,
    /** Values to search and copy; [note] stands below them. */
    val sections: List<DetailSection> = emptyList(),
    val note: String = "",
    /** A field for text, and conversations to choose from. The buttons get both as [DialogAnswer]. */
    val input: TextInput? = null,
    val peers: PeerChoice? = null,
    /** From left to right. While something that is asked for is missing, the main one cannot be tapped. */
    val buttons: List<DialogButton>,
    val onItem: (Int) -> Unit = {},
    /** The user closed it, or tapped a button without an action. */
    val onCancel: () -> Unit = {},
    /** A bar from 0 to 1 under the text while work is under way; null hides it. */
    val progress: Float? = null,
    /** Shows the items as a panel at the left edge, and not as a dialog. */
    val panel: PanelContent? = null,
    /** Shows these files at the lower edge, and nothing else of the above. Nothing that the user does with them is an answer. */
    val tray: FileTray? = null,
) {
    init {
        require(panel == null || panel.icons.size == items.size) { "Each item of a panel has a picture" }
    }

    /** What the page tells: the place of a button, or null for a tap on the one item in [chosen] or, in a panel, on the one in [picked]; and the text and the conversations. */
    fun answer(button: Int?, chosen: List<Int>, typed: String = "", picked: List<String> = emptyList()) {
        require(chosen.size <= maxOf(1, limit) && chosen.all { it in items.indices }) { "The dialog has no such items" }
        require(typed.length <= (input?.maxLength ?: 0)) { "The text is too long" }
        // A button beside the main one may be tapped with half of it there.
        val isWhole = typed.length == input?.maxLength || button?.let { buttons[it].isMain } != true
        require(input?.isPin != true || isWhole && typed.all { it in '0'..'9' }) { "The text is no PIN" }
        if (panel != null && button == null && picked.isNotEmpty()) {
            require(picked.size == 1 && Conversations.peerOf(picked[0]) != null) { "A panel opens one conversation" }
            return panel.onChat(picked[0])
        }
        require(picked.size <= (peers?.limit ?: 0) && picked.all { peers?.takes(it) == true }) { "The dialog has no such conversations" }
        if (button == null) return onItem(chosen.single())
        val onTap = buttons[button].onTap ?: return onCancel()
        DialogAnswer(typed, picked).onTap(chosen)
    }
}

/**
 * Shows [text] at first, and [hint] while it is empty. More than one of [lines] also takes line breaks. With [isPin] it takes exactly
 * [maxLength] digits, hides them until the user wants to see them, and keeps the dialog out of screenshots and from password managers.
 */
class TextInput(
    val hint: String = "", val text: String = "", val maxLength: Int = 200, val lines: Int = 1, val mayBeEmpty: Boolean = false, val isPin: Boolean = false,
) {
    init {
        require(maxLength > 0 && text.length <= maxLength && lines > 0) { "The text does not fit" }
    }
}

/**
 * Friends, with [groups] the user's groups and with [official] official accounts, at least one and at most [limit]; those in
 * [chosen], by their ids, are chosen at first.
 */
class PeerChoice(val groups: Boolean = true, val limit: Int = 1, val chosen: List<String> = emptyList(), val official: Boolean = false) {
    init {
        require(chosen.size <= limit && limit > 0) { "More than $limit conversations" }
    }

    internal fun takes(id: String) = (groups || !Conversations.isGroup(id)) && (official || !Conversations.isOfficial(id))
}

/**
 * The time of day, the items with [icons], which are names that the page has pictures for, and the conversations with unread
 * messages. The page finds those itself; [onChat] gets the id of the one that the user taps.
 */
class PanelContent(val icons: List<String>, val onChat: (id: String) -> Unit)

/** What was [typed], and the ids of the conversations that were chosen, in the order of choosing. */
class DialogAnswer(val typed: String, val peers: List<String>)

/** [onTap] gets the places of the chosen items; what else the user gave is its receiver. Without it the button only closes the dialog. */
class DialogButton(val text: String, val isMain: Boolean = false, val onTap: (DialogAnswer.(chosen: List<Int>) -> Unit)? = null)

data class DetailRow(val label: String, val value: String)
data class DetailSection(val title: String, val rows: List<DetailRow>)

/** A dialog on the screen. Main thread. */
interface OpenDialog {
    fun setText(text: String)

    /** Moves the progress bar, 0 to 1. */
    fun setProgress(progress: Float)

    /** Any thread. Has the page ask its [FileTray] again. */
    fun refresh()

    /** Takes it away without an answer; nothing of its content is called. */
    fun close()
}
