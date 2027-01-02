package me.dartcv.nuke.feature.contacts

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Drawable
import me.dartcv.nuke.feature.api.DialogButton
import me.dartcv.nuke.feature.api.DialogContent
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerChoice
import me.dartcv.nuke.feature.api.actionOption
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.fileOption
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.AvatarQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.File

/** Friends and groups get pictures that the user chose for them, on this phone alone. */
@Feature(id = "contacts.local_avatars", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [AvatarQueries.Draw::class, AvatarQueries.Put::class, AvatarQueries.DrawLoaded::class, AvatarQueries.LoadedId::class])
object LocalAvatars : FeatureEntry {
    /** What [give] hands out; those who have a picture keep theirs when it changes. */
    val picture = fileOption(side = 400)
    val give = actionOption()
    val takeBack = actionOption()

    private const val MOST = 500
    private const val KEPT = 100

    /** Main thread, for each picture once: small files only. Replaced in tests. */
    internal var round: (file: File, corner: Float) -> Bitmap? = ::rounded

    override fun FeatureScope.install() {
        // One file for each friend or group, named by the id.
        val files = File(folder, "avatars")
        var ids = emptySet<String>()
        // By id and corner; those that were not drawn for the longest time go first.
        val ready = object : LinkedHashMap<Pair<String, Float>, Bitmap?>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<Pair<String, Float>, Bitmap?>) = size > KEPT
        }
        val corner = cornerField(AvatarQueries.Draw)
        val idField = generateSequence<Class<*>>(corner.declaringClass) { it.superclass }.firstNotNullOf { type -> type.instanceFields { it == String::class.java }.singleOrNull() }
        val loadedCorner = cornerField(AvatarQueries.DrawLoaded)
        val loadedId = queries.field(AvatarQueries.LoadedId)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val drawAgain = drawAgain()

        fun changeFiles(change: () -> Unit) = background {
            change()
            val found = files.list().orEmpty().toSet()
            post {
                ids = found
                ready.clear()
                drawAgain()
            }
        }
        changeFiles { }

        fun chosen(id: Any?, part: Float): Bitmap? =
            if (id !is String || id !in ids) null else ready.getOrPut(id to part) { round(File(files, id), part) }

        before(AvatarQueries.Put) {
            args[1] = chosen(idField.get(receiver), corner.getFloat(receiver)) ?: return@before
        }
        // This one finds or loads its picture and draws it in the same call, so all of it is left out.
        before(AvatarQueries.DrawLoaded) {
            val picture = chosen(loadedId.get(receiver), loadedCorner.getFloat(receiver)) ?: return@before
            (args[0] as Canvas).drawBitmap(picture, null, (receiver as Drawable).bounds, paint)
            returnEarly(null)
        }
        onTap(give) {
            val source = config[picture]
            if (source == null) ui.toast(R.string.contact_picture_missing)
            else choose(R.string.option_contacts_local_avatars_give_title, emptyList()) { chosen ->
                changeFiles { for (id in chosen) source.copyTo(File(files, id), overwrite = true) }
            }
        }
        onTap(takeBack) {
            choose(R.string.option_contacts_local_avatars_take_back_title, ids.toList()) { chosen ->
                changeFiles { for (id in chosen) File(files, id).delete() }
            }
        }
    }

    private fun FeatureScope.choose(title: Int, chosen: List<String>, onChosen: (List<String>) -> Unit) {
        ui.dialog {
            DialogContent(
                title = Strings.get(title),
                peers = PeerChoice(limit = MOST, chosen = chosen.take(MOST), official = true),
                buttons = listOf(DialogButton(Strings.get(R.string.web_cancel)), DialogButton(Strings.get(R.string.web_confirm), isMain = true) { onChosen(peers) }),
            )
        }
    }

    /** The middle of the picture as a square with round corners; null when Android cannot read it. */
    private fun rounded(file: File, corner: Float): Bitmap? {
        val picture = BitmapFactory.decodeFile(file.path) ?: return null
        val side = minOf(picture.width, picture.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = BitmapShader(picture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setTranslate((side - picture.width) / 2f, (side - picture.height) / 2f) })
        }
        return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), corner * side, corner * side, paint)
        }
    }
}
