package me.dartcv.nuke.feature.api.runtime

import me.dartcv.nuke.capability.model.Conversations
import me.dartcv.nuke.feature.api.ActionOption
import me.dartcv.nuke.feature.api.BoolOption
import me.dartcv.nuke.feature.api.ColorOption
import me.dartcv.nuke.feature.api.EnumOption
import me.dartcv.nuke.feature.api.EnumSetOption
import me.dartcv.nuke.feature.api.FileOption
import me.dartcv.nuke.feature.api.IntOption
import me.dartcv.nuke.feature.api.Option
import me.dartcv.nuke.feature.api.OptionSpec
import me.dartcv.nuke.feature.api.PeerGroup
import me.dartcv.nuke.feature.api.PeerGroupsOption
import me.dartcv.nuke.feature.api.PeerListOption
import me.dartcv.nuke.feature.api.PeerNumbersOption
import me.dartcv.nuke.feature.api.PeerPicture
import me.dartcv.nuke.feature.api.PeerPicturesOption
import me.dartcv.nuke.feature.api.SecretOption
import me.dartcv.nuke.feature.api.StringListOption
import me.dartcv.nuke.feature.api.StringOption
import me.dartcv.nuke.feature.api.TimeOption
import java.io.File

/** Converts option values between their Kotlin types and the JSON values kept in config.json. */
object OptionValues {
    /** The typed value of [json]; throws IllegalArgumentException when [option] does not allow it. */
    fun parse(option: Option<*>, json: Any?): Any? = when (option) {
        is BoolOption -> requireNotNull(json as? Boolean) { "Expected a boolean" }
        is IntOption -> number(json, option.range)
        is TimeOption -> number(json, 0 until TimeOption.DAY)
        is StringOption -> text(json, option.maxLength)
        is SecretOption -> text(json, option.maxLength)
        is EnumOption<*> -> requireNotNull(option.values.firstOrNull { it.name == json }) {
            "Expected one of ${option.values.joinToString { it.name }}"
        }
        is EnumSetOption<*> -> {
            val names = requireNotNull(json as? List<*>) { "Expected a list" }
            val unknown = names - option.values.map { it.name }.toSet()
            require(unknown.isEmpty()) { "Expected any of ${option.values.joinToString { it.name }}" }
            option.values.filterTo(LinkedHashSet()) { it.name in names }
        }
        is StringListOption -> strings(json, option.maxItems)
        is PeerListOption -> strings(json, option.maxItems).distinct().onEach { requirePeer(it, option.groups, option.official) }
        is PeerNumbersOption -> strings(json, option.maxItems).associate { entry ->
            val id = entry.substringBefore('=')
            if (id != PeerNumbersOption.EVERY) requirePeer(id, option.groups, option.official)
            id to requireNotNull(entry.substringAfter('=', "").toIntOrNull()?.takeIf { it in option.range }) { "Expected id=number with a number in ${option.range}" }
        }
        is PeerGroupsOption -> items(json, option.maxItems).map { group(it, option) }
            .also { groups -> require(groups.distinctBy { it.name }.size == groups.size) { "Expected a name of its own for each group" } }
        is PeerPicturesOption -> items(json, option.maxItems).map { picture(it, option) }
            .also { all -> require(all.distinctBy { it.peer }.size == all.size) { "Expected one picture for each conversation" } }
        is ColorOption -> {
            require(json is String && (json.isEmpty() || COLOR.matches(json))) { "Expected a colour as #AARRGGBB, or an empty string for none" }
            json.drop(1).toLongOrNull(16)?.toInt()
        }
        // Below the feature's folder; FeatureManager knows where that is.
        is FileOption -> {
            require(json is String && (json.isEmpty() || FILE.matches(json))) { "Expected the place of a file, or an empty string for none" }
            json.takeIf { it.isNotEmpty() }?.let(::File)
        }
        is ActionOption -> throw IllegalArgumentException("A button has no value")
    }

    private fun text(json: Any?, maxLength: Int): String =
        requireNotNull(json as? String) { "Expected a string" }.also { require(it.length <= maxLength) { "Longer than $maxLength characters" } }

    private fun number(json: Any?, range: IntRange): Int {
        require(json is Int || json is Long) { "Expected an integer" }
        val value = (json as Number).toLong()
        require(value in range.first.toLong()..range.last.toLong()) { "Expected a value in $range" }
        return value.toInt()
    }

    private fun group(json: Any?, option: PeerGroupsOption): PeerGroup {
        val fields = requireNotNull(json as? Map<*, *>) { "Expected groups with a name and peers" }
        val name = (fields["name"] as? String)?.trim().orEmpty()
        require(name.length in 1..PeerGroupsOption.MAX_NAME) { "Expected names of 1 to ${PeerGroupsOption.MAX_NAME} characters" }
        val peers = strings(fields["peers"], option.maxPeers).distinct().onEach { requirePeer(it, option.groups) }
        require(peers.isNotEmpty()) { "Expected conversations in every group" }
        val picture = fields["picture"] as? String ?: ""
        if (picture.isNotEmpty()) requirePicture(picture)
        return PeerGroup(name, peers, picture)
    }

    private fun picture(json: Any?, option: PeerPicturesOption): PeerPicture {
        val fields = requireNotNull(json as? Map<*, *>) { "Expected conversations with a picture" }
        val peer = requireNotNull(fields["peer"] as? String) { "Expected conversations with a picture" }
        requirePeer(peer, option.groups, option.official)
        return PeerPicture(peer, (fields["picture"] as? String).orEmpty().also(::requirePicture))
    }

    private fun requirePicture(url: String) =
        require(url.startsWith("data:image/") && url.length <= PeerGroupsOption.MAX_PICTURE) { "Expected a small picture as a data URL" }

    private fun requirePeer(id: String, groups: Boolean, official: Boolean = false) {
        require(id.length in 1..MAX_PEER_ID && id.isNotBlank()) { "Expected conversation ids" }
        require(groups || !Conversations.isGroup(id)) { "Expected conversations with friends only" }
        require(official || !Conversations.isOfficial(id)) { "Expected no official accounts" }
    }

    private fun strings(json: Any?, limit: Int): List<String> = items(json, limit).map { requireNotNull(it as? String) { "Expected a list of strings" } }

    private fun items(json: Any?, limit: Int): List<Any?> {
        val items = requireNotNull(json as? List<*>) { "Expected a list" }
        require(items.size <= limit) { "More than $limit items" }
        return items
    }

    /** The stored value of [option], or its default when none is stored or the stored one is no longer valid. */
    fun <T> read(option: Option<T>, stored: Map<String, Any?>, key: String): T {
        val json = stored[key].let { value ->
            // A choice that a later version dropped must not undo the others.
            if (option is EnumSetOption<*> && value is List<*>) value.filter { name -> option.values.any { it.name == name } } else value
        } ?: return option.default
        return try {
            @Suppress("UNCHECKED_CAST") // parse returns the option's own value type.
            parse(option, json) as T
        } catch (_: IllegalArgumentException) {
            option.default
        }
    }

    /** Null for a button only, which has no value. */
    fun toJson(option: Option<*>, value: Any?): Any? = when (option) {
        is ActionOption -> null
        is ColorOption -> if (value == null) "" else "#%08X".format(value)
        is FileOption -> (value as File?)?.run { "${parentFile!!.name}/$name" } ?: ""
        is EnumOption<*> -> (value as Enum<*>).name
        is EnumSetOption<*> -> option.values.filter { it in value as Set<*> }.map { it.name }
        is PeerNumbersOption -> (value as Map<*, *>).map { (id, number) -> "$id=$number" }
        is PeerGroupsOption -> (value as List<*>).map { it as PeerGroup; mapOf("name" to it.name, "peers" to it.peers, "picture" to it.picture) }
        is PeerPicturesOption -> (value as List<*>).map { it as PeerPicture; mapOf("peer" to it.peer, "picture" to it.picture) }
        else -> checkNotNull(value)
    }

    /** What the settings page needs to render [option]. */
    fun schema(spec: OptionSpec, option: Option<*>): Map<String, Any?> = buildMap {
        put("key", spec.key)
        put("kind", spec.kind.name.lowercase())
        put("default", toJson(option, option.default))
        when (option) {
            is BoolOption, is TimeOption, is ColorOption, is ActionOption -> Unit
            is IntOption -> {
                put("min", option.range.first)
                put("max", option.range.last)
            }
            is StringOption -> put("maxLength", option.maxLength)
            is SecretOption -> put("maxLength", option.maxLength)
            is EnumOption<*>, is EnumSetOption<*> -> put("values", spec.values)
            is StringListOption -> put("maxItems", option.maxItems)
            is PeerListOption -> {
                put("groups", option.groups)
                put("official", option.official)
                put("maxItems", option.maxItems)
            }
            is PeerPicturesOption -> {
                put("groups", option.groups)
                put("official", option.official)
                put("maxItems", option.maxItems)
            }
            is PeerNumbersOption -> {
                put("groups", option.groups)
                put("official", option.official)
                put("maxItems", option.maxItems)
                put("min", option.range.first)
                put("max", option.range.last)
            }
            is PeerGroupsOption -> {
                put("groups", option.groups)
                put("maxItems", option.maxItems)
                put("maxPeers", option.maxPeers)
            }
            is FileOption -> {
                put("accept", option.accept)
                put("maxBytes", option.maxBytes)
                put("side", option.side)
            }
        }
    }

    private const val MAX_PEER_ID = 128
    private val COLOR = Regex("#[0-9a-fA-F]{8}")

    /** The key of the option with a number, and the user's name for the file. */
    private val FILE = Regex("""[a-z][a-z0-9_]*-\d+/(?!\.\.?$)[^/\p{Cntrl}]+""")
}
