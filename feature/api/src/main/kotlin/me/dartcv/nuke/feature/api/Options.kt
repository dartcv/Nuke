package me.dartcv.nuke.feature.api

import java.io.File

/**
 * A feature option (docs/07 section 6): a property of the feature whose name gives the option key. Defaults and limits
 * are used at run time only; the KSP processor reads the property's name and type.
 */
sealed class Option<T>(val default: T)

class BoolOption(default: Boolean) : Option<Boolean>(default)

class IntOption(default: Int, val range: IntRange) : Option<Int>(default) {
    init {
        require(default in range) { "Default $default is outside $range" }
    }
}

class StringOption(default: String, val maxLength: Int) : Option<String>(default) {
    init {
        require(maxLength > 0) { "maxLength must be positive" }
        require(default.length <= maxLength) { "Default is longer than $maxLength" }
    }
}

/** A text that only this phone may know, such as the key of an account. The page and MCP clients see whether there is one, and no export has it. */
class SecretOption(val maxLength: Int) : Option<String>("") {
    init {
        require(maxLength > 0) { "maxLength must be positive" }
    }
}

class EnumOption<E : Enum<E>>(default: E, val values: List<E>) : Option<E>(default)

/** Any number of [values], none included. */
class EnumSetOption<E : Enum<E>>(default: Set<E>, val values: List<E>) : Option<Set<E>>(default)

class StringListOption(val maxItems: Int) : Option<List<String>>(emptyList()) {
    init {
        require(maxItems > 0) { "maxItems must be positive" }
    }
}

/**
 * Conversations by their ids ([me.dartcv.nuke.capability.model.Peer.id]): those with friends, with [groups] also groups, and with
 * [official] also official accounts, which most capabilities do not know.
 */
class PeerListOption(val groups: Boolean, val maxItems: Int, val official: Boolean = false) : Option<List<String>>(emptyList()) {
    init {
        require(maxItems > 0) { "maxItems must be positive" }
    }
}

/** A number for some conversations as in [PeerListOption], by their ids; [EVERY] stands for all those without one of their own. */
class PeerNumbersOption(val range: IntRange, val groups: Boolean, val maxItems: Int, val official: Boolean = false) : Option<Map<String, Int>>(emptyMap()) {
    init {
        require(maxItems > 0) { "maxItems must be positive" }
        require(range.first >= 0 && !range.isEmpty()) { "The range must not be empty or negative" }
    }

    companion object {
        const val EVERY = "*"
    }
}

/** A time of day on the phone's clock, in minutes since midnight. */
class TimeOption(default: Int) : Option<Int>(default) {
    init {
        require(default in 0 until DAY) { "Not a time of day" }
    }

    companion object {
        const val DAY = 24 * 60
    }
}

/** A colour as Android's Color has it, with its opacity; null when the user chose none. */
class ColorOption(default: Int?) : Option<Int?>(default)

/**
 * A file that the user chose, kept in the feature's folder under the user's name for it; null for none. Every choice has a path of its own, so the
 * path tells whether something changed. [accept] is the MIME type to choose from. Android knows none for some files, such as fonts;
 * those need the type for everything. With a [side], which is only for pictures, larger ones are made that many pixels wide and high at most.
 */
class FileOption(val accept: String, val maxBytes: Int, val side: Int) : Option<File?>(null) {
    init {
        require('/' in accept && maxBytes > 0 && side >= 0) { "Not a file that can be chosen" }
    }
}

/** A button without a value; [FeatureScope.onTap] says what it does. It works while the feature runs. */
class ActionOption : Option<Unit>(Unit)

/** Some friends, and groups where the option takes them, under a name, by the ids of the conversations with them. [picture] is a data URL, or empty. */
data class PeerGroup(val name: String, val peers: List<String>, val picture: String = "") {
    override fun toString() = "PeerGroup(${peers.size})"
}

/** Sets of friends, and with [groups] of group chats too, each with a name of its own. */
class PeerGroupsOption(val maxItems: Int, val maxPeers: Int, val groups: Boolean) : Option<List<PeerGroup>>(emptyList()) {
    init {
        require(maxItems > 0 && maxPeers > 0) { "The limits must be positive" }
    }

    companion object {
        const val MAX_NAME = 30

        /** The page makes them small; as text, this is about 24 KB. */
        const val MAX_PICTURE = 32 * 1024
    }
}

/** A picture for a conversation, by its id. [picture] is a data URL of at most [PeerGroupsOption.MAX_PICTURE]. */
data class PeerPicture(val peer: String, val picture: String) {
    override fun toString() = "PeerPicture"
}

/** Pictures for conversations as in [PeerListOption], one for each. The page makes them small. */
class PeerPicturesOption(val maxItems: Int, val groups: Boolean, val official: Boolean) : Option<List<PeerPicture>>(emptyList()) {
    init {
        require(maxItems > 0) { "maxItems must be positive" }
    }
}

fun boolOption(default: Boolean = false): BoolOption = BoolOption(default)

fun intOption(default: Int, range: IntRange): IntOption = IntOption(default, range)

fun stringOption(default: String = "", maxLength: Int = 200): StringOption = StringOption(default, maxLength)

fun secretOption(maxLength: Int = 500): SecretOption = SecretOption(maxLength)

inline fun <reified E : Enum<E>> enumOption(default: E): EnumOption<E> = EnumOption(default, enumValues<E>().toList())

inline fun <reified E : Enum<E>> enumSetOption(vararg default: E): EnumSetOption<E> = EnumSetOption(default.toSet(), enumValues<E>().toList())

fun stringListOption(maxItems: Int = 100): StringListOption = StringListOption(maxItems)

fun timeOption(hour: Int, minute: Int = 0): TimeOption = TimeOption(hour * 60 + minute)

fun colorOption(default: Int? = null): ColorOption = ColorOption(default)

fun fileOption(accept: String = "image/*", maxBytes: Int = 8 shl 20, side: Int = 0): FileOption = FileOption(accept, maxBytes, side)

fun actionOption(): ActionOption = ActionOption()

fun peerListOption(groups: Boolean = true, maxItems: Int = 200, official: Boolean = false): PeerListOption = PeerListOption(groups, maxItems, official)

fun peerGroupsOption(maxItems: Int = 20, maxPeers: Int = 100, groups: Boolean = false): PeerGroupsOption = PeerGroupsOption(maxItems, maxPeers, groups)

fun peerPicturesOption(maxItems: Int = 50, groups: Boolean = true, official: Boolean = false): PeerPicturesOption = PeerPicturesOption(maxItems, groups, official)

fun peerNumbersOption(range: IntRange, groups: Boolean = true, maxItems: Int = 1000, official: Boolean = false): PeerNumbersOption =
    PeerNumbersOption(range, groups, maxItems, official)
