package me.dartcv.nuke.feature.contacts

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Drawable
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.PeerGroupsOption
import me.dartcv.nuke.feature.api.PeerPicture
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.peerPicturesOption
import me.dartcv.nuke.feature.common.instanceFields
import me.dartcv.nuke.query.defs.AvatarQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

/** Friends and groups get pictures that the user chose for them, on this phone alone. */
@Feature(id = "contacts.local_avatars", category = Category.CONTACTS, hotToggle = true)
@Requires(queries = [AvatarQueries.Draw::class, AvatarQueries.Put::class, AvatarQueries.DrawLoaded::class, AvatarQueries.LoadedId::class])
object LocalAvatars : FeatureEntry {
    val pictures = peerPicturesOption(official = true)

    private const val KEPT = 100

    /** Main thread, for each picture once: small ones only. Replaced in tests. */
    internal var round: (picture: String, corner: Float) -> Bitmap? = { picture, corner -> decode(picture)?.let { rounded(it, corner) } }

    /** What is stored for a file of the user's. Replaced in tests. */
    internal var encode: (file: File) -> String? = ::encoded

    override fun FeatureScope.install() {
        var chosen = emptyMap<String, String>()
        // By id and corner; those that were not drawn for the longest time go first.
        val ready = object : LinkedHashMap<Pair<String, Float>, Bitmap?>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<Pair<String, Float>, Bitmap?>) = size > KEPT
        }
        val corner = cornerField(AvatarQueries.Draw)
        val idField = generateSequence<Class<*>>(corner.declaringClass) { it.superclass }.firstNotNullOf { type -> type.instanceFields { it == String::class.java }.singleOrNull() }
        val loadedCorner = cornerField(AvatarQueries.DrawLoaded)
        val loadedId = queries.field(AvatarQueries.LoadedId)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun read() = config[pictures].associate { it.peer to it.picture }
        chosen = read()
        val drawAgain = drawAgain()
        config.onChange {
            val now = read()
            if (now != chosen) {
                chosen = now
                ready.clear()
                drawAgain()
                background { dropTaken() }
            }
        }

        fun pictureOf(id: Any?, part: Float): Bitmap? {
            val picture = chosen[id as? String ?: return null] ?: return null
            return ready.getOrPut(id to part) { round(picture, part) }
        }

        before(AvatarQueries.Put) {
            args[1] = pictureOf(idField.get(receiver), corner.getFloat(receiver)) ?: return@before
        }
        // This one finds or loads its picture and draws it in the same call, so all of it is left out.
        before(AvatarQueries.DrawLoaded) {
            val picture = pictureOf(loadedId.get(receiver), loadedCorner.getFloat(receiver)) ?: return@before
            (args[0] as Canvas).drawBitmap(picture, null, (receiver as Drawable).bounds, paint)
            returnEarly(null)
        }
        background { takeFiles() }
    }

    /**
     * Version 2.0.0 kept the pictures as files named by the ids, and the one to hand out next as another. Files that cannot be
     * read, or that are too many, stay where they are.
     */
    private fun FeatureScope.takeFiles() {
        folder.listFiles { file -> file.name.startsWith("picture-") }?.forEach { it.deleteRecursively() }
        dropTaken()
        val now = config[pictures]
        val found = files().asSequence().mapNotNull { file -> encode(file)?.let { PeerPicture(file.name, it) } }.take(pictures.maxItems - now.size).toList()
        if (found.isNotEmpty()) config[pictures] = now + found
    }

    /** Only once the configuration has them: it is written later, and WeChat may be gone before. */
    private fun FeatureScope.dropTaken() {
        val stored = config[pictures].map { it.peer }.toSet()
        files().filter { it.name in stored }.forEach { it.delete() }
    }

    private fun FeatureScope.files(): List<File> = File(folder, "avatars").listFiles().orEmpty().asList()

    private fun decode(picture: String): Bitmap? = try {
        Base64.getDecoder().decode(picture.substringAfter(',')).let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    } catch (_: IllegalArgumentException) {
        null // Something else than the page wrote it.
    }

    private fun encoded(file: File): String? {
        val square = rounded(BitmapFactory.decodeFile(file.path) ?: return null, 0f)
        val small = if (square.width > SIDE) Bitmap.createScaledBitmap(square, SIDE, SIDE, true) else square
        return QUALITIES.firstNotNullOfOrNull { quality ->
            val bytes = ByteArrayOutputStream()
            @Suppress("DEPRECATION") // Those that took its place came with Android 11.
            small.compress(Bitmap.CompressFormat.WEBP, quality, bytes)
            "data:image/webp;base64,${Base64.getEncoder().encodeToString(bytes.toByteArray())}".takeIf { it.length <= PeerGroupsOption.MAX_PICTURE }
        }
    }

    /** As the page makes them, in ui/web/src/components/pictures.ts. */
    private const val SIDE = 256
    private val QUALITIES = listOf(85, 60, 30)

    /** The middle of the picture as a square with round corners. */
    private fun rounded(picture: Bitmap, corner: Float): Bitmap {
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
