package me.dartcv.nuke.feature.media

import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.StickerQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import me.dartcv.nuke.runtime.hook.Outcome

/** Asks for the face before the dice or rock, paper, scissors from the panel of stickers go out. */
@Feature(id = "media.choose_game_result", category = Category.MEDIA, hotToggle = true)
@Requires(queries = [StickerQueries.Tap::class, StickerQueries.Throw::class, StickerQueries.Md5::class, StickerQueries.Name::class])
object ChooseGameResult : FeatureEntry {
    private const val DICE = "08f223fa83f1ca34e143d1e580252c7c"
    private const val HANDS = "9bd1281af3a31710a45b84d736363691"

    /** Of six faces, one that does not come in so many throws is not there. */
    private const val THROWS = 200

    override fun FeatureScope.install() {
        // The beginning of the name of the face to throw next; empty for chance. Main thread.
        var wanted: String? = null
        val tap = queries.method(StickerQueries.Tap)
        before(StickerQueries.Tap) {
            if (wanted != null) return@before
            val faces = facesOf(args[3] ?: return@before) ?: return@before
            val (listener, given) = receiver to List(tap.parameterCount) { args[it] }
            val dialog = ui.dialog {
                DialogContent(
                    title = Strings.get(R.string.dialog_game_title),
                    items = faces.map { it.second } + Strings.get(R.string.dialog_game_chance),
                    buttons = listOf(DialogButton(Strings.get(R.string.web_cancel))),
                    onItem = { chosen ->
                        wanted = faces.getOrNull(chosen)?.first ?: ""
                        try {
                            Members.invoke(tap, listener, *given.toTypedArray())
                        } finally {
                            wanted = null
                        }
                    },
                )
            }
            if (dialog != null) returnEarly(null)
        }
        after(StickerQueries.Throw) {
            val face = wanted?.takeIf { it.isNotEmpty() } ?: return@after
            // Chance decides once more until it is right, without coming here again.
            wanted = ""
            val name = queries.method(StickerQueries.Name)
            val throwAgain = queries.method(StickerQueries.Throw)
            generateSequence { Members.invoke(throwAgain, receiver, args[0]) }.take(THROWS)
                .firstOrNull { (Members.invoke(name, it) as String?).orEmpty().startsWith(face) }
                ?.let { outcome = Outcome.Returned(it) }
        }
    }

    /** The names of its files and what to call them, when [place] of the panel has a game. */
    private fun FeatureScope.facesOf(place: Any): List<Pair<String, String>>? {
        val md5 = queries.method(StickerQueries.Md5)
        val sticker = place.javaClass.instanceFields { it == md5.declaringClass }.singleOrNull()?.get(place) ?: return null
        return when (Members.invoke(md5, sticker)) {
            DICE -> (1..6).map { "dice_$it" to it.toString() }
            HANDS -> listOf(
                "jsb_s" to Strings.get(R.string.dialog_game_rock), "jsb_b" to Strings.get(R.string.dialog_game_paper),
                "jsb_j" to Strings.get(R.string.dialog_game_scissors),
            )
            else -> null
        }
    }
}
