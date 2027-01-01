package me.dartcv.nuke.feature.look

import android.annotation.TargetApi
import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.content.res.loader.ResourcesLoader
import android.content.res.loader.ResourcesProvider
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.TypedValue
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.before
import me.dartcv.nuke.feature.api.boolOption
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import java.io.File

/**
 * WeChat in the colours that Android takes from the wallpaper. A table with changed values lies over WeChat's own colour
 * resources, by the way that Android has for that; pictures and colours in WeChat's code stay as they are.
 */
@Feature(id = "look.monet", category = Category.LOOK)
@TargetApi(Build.VERSION_CODES.S)
object Monet : FeatureEntry {
    val greys = boolOption(default = true)

    override fun FeatureScope.install() {
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) { "Android has colours of the wallpaper since version 12" }
        // Main thread. Made with the first page, as there is no Context before.
        var coat: Coat? = null
        before(Instrumentation::class.java.getMethod("callActivityOnCreate", Activity::class.java, Bundle::class.java)) {
            val page = args[0] as? Activity ?: return@before
            val app = page.applicationContext
            val made = coat ?: Coat(tableOf(app, folder, config[greys])).also { coat = it }
            for (context in listOf(app, page.baseContext, page)) made.putOn(context.resources)
        }
    }

    /** The file is made anew for another version of WeChat, wallpaper or choice. */
    private fun tableOf(app: Context, folder: File, greys: Boolean): File {
        val accent = shades(app, android.R.color.system_accent1_0)
        val neutral = shades(app, android.R.color.system_neutral1_0)
        val name = "colors-${listOf(FORMAT, File(app.applicationInfo.sourceDir).lastModified(), greys, accent, neutral).hashCode()}.arsc"
        val file = File(folder, name)
        if (file.isFile) return file
        folder.listFiles { old -> old.name.startsWith("colors-") }?.forEach(File::delete)
        val temp = File(folder, "colors-new")
        val (day, night) = listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES).map { app.inMode(it) }
        temp.writeBytes(read(day, night, Tint(accent, neutral), greys).encode())
        check(temp.renameTo(file)) { "The colours cannot be kept" }
        return file
    }

    /** Android numbers them one after the other, from white to black. */
    private fun shades(app: Context, first: Int): List<Int> = List(SHADES) { app.getColor(first + it) }

    /** The changed colours of an app whose resources are [day], and [night] in the dark. */
    internal fun read(day: Resources, night: Resources, tint: Tint, greys: Boolean): ColorTable {
        val type = (1..0xff).first { day.nameOfType(it) == "color" }
        val value = TypedValue()
        val entries = HashMap<Int, ColorEntry>()
        var missing = 0
        for (entry in 0..0xffff) {
            val id = APP or (type shl 16) or entry
            try {
                val byDay = day.color(id, value)
                val byNight = night.color(id, value)
                missing = 0
                // The others are lists of colours, which refer to these.
                if (byDay == null || byNight == null) continue
                val newDay = tint.of(byDay, greys) ?: byDay
                val newNight = tint.of(byNight, greys) ?: byNight
                if (newDay != byDay || newNight != byNight) entries[entry] = ColorEntry(day.getResourceEntryName(id), newDay, newNight)
            } catch (_: Resources.NotFoundException) {
                if (++missing == GAP) break
            }
        }
        check(entries.isNotEmpty()) { "WeChat has no colours to change" }
        return ColorTable(day.getResourcePackageName(APP or (type shl 16) or entries.keys.first()), APP ushr 24, type, entries)
    }

    private fun Context.inMode(night: Int): Resources {
        val configuration = Configuration(resources.configuration)
        configuration.uiMode = configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or night
        return createConfigurationContext(configuration).resources
    }

    /** From its first resource: WeChat does not use all numbers, and not the first of its colours. */
    private fun Resources.nameOfType(type: Int): String? = (0 until GAP).firstNotNullOfOrNull { entry ->
        try {
            getResourceTypeName(APP or (type shl 16) or entry)
        } catch (_: Resources.NotFoundException) {
            null
        }
    }

    private fun Resources.color(id: Int, value: TypedValue): Int? {
        getValue(id, value, true)
        return value.data.takeIf { value.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT }
    }

    /** Goes up with every change of what the file holds. */
    private const val FORMAT = 1
    private const val APP = 0x7f000000
    private const val SHADES = 13

    /** So many numbers without a resource mean that there are no more. */
    private const val GAP = 64
}

/** Lays the colours in [table] over resources. Main thread. */
@TargetApi(Build.VERSION_CODES.R)
private class Coat(table: File) {
    private val loader = ResourcesLoader().apply {
        ParcelFileDescriptor.open(table, ParcelFileDescriptor.MODE_READ_ONLY).use { addProvider(ResourcesProvider.loadFromTable(it, null)) }
    }

    /** WeChat puts resources of its own around those of Android; each of the two answers some of the questions. */
    fun putOn(resources: Resources) {
        var next: Resources? = resources
        while (next != null) {
            // Does nothing where it is already.
            next.addLoaders(loader)
            next = inside(next)
        }
    }

    private fun inside(resources: Resources): Resources? {
        if (resources.javaClass == Resources::class.java) return null
        val field = resources.javaClass.declaredFields.firstOrNull { it.type == Resources::class.java } ?: return null
        field.isAccessible = true
        return (field.get(resources) as? Resources)?.takeIf { it !== resources }
    }
}
