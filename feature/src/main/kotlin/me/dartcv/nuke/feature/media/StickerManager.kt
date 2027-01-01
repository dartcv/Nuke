package me.dartcv.nuke.feature.media

import android.annotation.SuppressLint
import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.LinkedList
import me.dartcv.nuke.feature.api.FeatureEntry
import me.dartcv.nuke.feature.api.FeatureScope
import me.dartcv.nuke.feature.api.after
import me.dartcv.nuke.feature.common.tree
import me.dartcv.nuke.feature.common.saveFile
import me.dartcv.nuke.feature.common.mediaTypeOf
import me.dartcv.nuke.host.reflect.Members
import me.dartcv.nuke.i18n.R
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.query.defs.MessageFileQueries
import me.dartcv.nuke.query.defs.StickerManagerQueries
import me.dartcv.nuke.runtime.annotation.Category
import me.dartcv.nuke.runtime.annotation.Feature
import me.dartcv.nuke.runtime.annotation.Requires

/**
 * Adds buttons above the grid of self-added stickers to select all, none or the other way around, and to export the
 * selected ones as picture files. WeChat's own list and selection are used, so deletion and moving keep working.
 */
@Feature(id = "media.sticker_manager", category = Category.MEDIA, hotToggle = true)
@Requires(
    queries = [
        StickerManagerQueries.Page::class, StickerManagerQueries.InitView::class,
        MessageFileQueries.StickerBytes::class, MessageFileQueries.Stickers::class, MessageFileQueries.ToGif::class,
    ],
)
object StickerManager : FeatureEntry {
    private const val TAG = "nuke_sticker_manager_btns"

    override fun FeatureScope.install() {
        after(StickerManagerQueries.InitView) {
            val activity = receiver as? Activity ?: return@after
            runCatching { inject(activity) }
        }
    }

    private fun FeatureScope.inject(activity: Activity) {
        val recycler = activity.javaClass.declaredFields.firstOrNull { it.type.name == "androidx.recyclerview.widget.RecyclerView" }
            ?.apply { isAccessible = true }?.get(activity) as? ViewGroup ?: return
        val parent = recycler.parent as? ViewGroup ?: return
        val bottom = parent.tree().filterIsInstance<FrameLayout>().firstOrNull { bar ->
            bar !== parent && bar.tree().count { it is TextView } >= 2
        } ?: return
        if (bottom.findViewWithTag<View>(TAG) != null) return
        val texts = bottom.tree().filterIsInstance<TextView>().toList()
        if (texts.size < 2) return
        val moveTv = texts.first()
        val deleteTv = texts.last()
        val baseDeleteText = deleteTv.text.toString()
        val parentContainer = moveTv.parent as? ViewGroup ?: return
        val index = parentContainer.indexOfChild(moveTv)
        val originalLp = moveTv.layoutParams ?: return
        if (originalLp.width > 0) originalLp.width = ViewGroup.LayoutParams.WRAP_CONTENT
        parentContainer.removeViewAt(index)
        fun button(label: String): TextView = TextView(activity).apply {
            text = label
            textSize = moveTv.textSize * 0.8f / resources.displayMetrics.scaledDensity
            setTextColor(moveTv.currentTextColor)
            gravity = Gravity.CENTER_VERTICAL
            val pad = moveTv.paddingStart
            setPadding(pad, 0, pad, 0)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val selectAll = button(Strings.get(R.string.feature_media_sticker_manager_select_all))
        val selectNone = button(Strings.get(R.string.feature_media_sticker_manager_select_none))
        val invert = button(Strings.get(R.string.feature_media_sticker_manager_invert))
        val export = button(Strings.get(R.string.feature_media_sticker_manager_export))
        val wrapper = LinearLayout(activity).apply {
            tag = TAG
            orientation = LinearLayout.HORIZONTAL
            layoutParams = originalLp
        }
        moveTv.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT)
        wrapper.addView(moveTv)
        wrapper.addView(selectAll)
        wrapper.addView(selectNone)
        wrapper.addView(invert)
        wrapper.addView(export)
        parentContainer.addView(wrapper, index)
        val activityRef = WeakReference(activity)
        val recyclerRef = WeakReference(recycler)
        fun update(selection: ArrayList<Any>) {
            if (selection.isEmpty()) {
                deleteTv.text = baseDeleteText
                deleteTv.isEnabled = false
                moveTv.isEnabled = false
            } else {
                deleteTv.text = "$baseDeleteText (${selection.size})"
                deleteTv.isEnabled = true
                moveTv.isEnabled = true
            }
        }
        selectAll.setOnClickListener {
            val act = activityRef.get() ?: return@setOnClickListener
            val selection = selectionList(act)
            val adapter = adapterOf(recyclerRef.get()) ?: return@setOnClickListener
            selection.clear()
            selection.addAll(emojiItems(adapter))
            syncAdapter(adapter, selection)
            update(selection)
        }
        selectNone.setOnClickListener {
            val act = activityRef.get() ?: return@setOnClickListener
            val selection = selectionList(act)
            val adapter = adapterOf(recyclerRef.get()) ?: return@setOnClickListener
            selection.clear()
            syncAdapter(adapter, selection)
            update(selection)
        }
        invert.setOnClickListener {
            val act = activityRef.get() ?: return@setOnClickListener
            val selection = selectionList(act)
            val adapter = adapterOf(recyclerRef.get()) ?: return@setOnClickListener
            val selected = selection.mapNotNull(::md5Of).toHashSet()
            selection.clear()
            emojiItems(adapter).forEach { item -> if (md5Of(item)?.let { it !in selected } == true) selection.add(item) }
            syncAdapter(adapter, selection)
            update(selection)
        }
        export.setOnClickListener {
            val act = activityRef.get() ?: return@setOnClickListener
            val selected = selectionList(act).mapNotNull { info -> md5Of(info)?.let { it to info } }.toList()
            if (selected.isEmpty()) return@setOnClickListener
            background { exportStickers(act, selected) }
        }
    }

    private fun FeatureScope.exportStickers(activity: Activity, selected: List<Pair<String, Any>>) {
        val reader = runCatching { Members.invoke(queries.method(MessageFileQueries.Stickers), null) }.getOrNull()
        val bytesOf = queries.method(MessageFileQueries.StickerBytes)
        val toGif = queries.method(MessageFileQueries.ToGif)
        val base = System.currentTimeMillis().toString()
        var saved = 0
        selected.forEachIndexed { index, (_, info) ->
            val bytes = runCatching {
                val encrypted = Members.invoke(bytesOf, reader, info) as? ByteArray ?: return@runCatching null
                if (encrypted.size >= 4 && encrypted.decodeToString(0, 4, throwOnInvalidSequence = false) == "wxgf") {
                    Members.invoke(toGif, null, encrypted) as? ByteArray
                } else encrypted
            }.getOrNull() ?: return@forEachIndexed
            val type = mediaTypeOf(bytes) ?: me.dartcv.nuke.feature.common.MediaType("image/gif", "gif")
            val result = runCatching {
                activity.saveFile("sticker_${base}_${index + 1}.${type.extension}", type.mime) { out -> out.write(bytes) }
            }.getOrNull()
            if (result != null) saved++
        }
        post { ui.toast(Strings.get(R.string.feature_media_sticker_manager_exported, saved)) }
    }

    private fun adapterOf(recycler: ViewGroup?): Any? {
        val recyclerAny = recycler as? Any ?: return null
        return runCatching { Members.call(recyclerAny, "getAdapter") }.getOrNull()
    }

    @Suppress("UNCHECKED_CAST")
    private fun selectionList(activity: Activity): ArrayList<Any> {
        val field = activity.javaClass.declaredFields.firstOrNull { ArrayList::class.java.isAssignableFrom(it.type) } ?: error("No selection list")
        field.isAccessible = true
        return field.get(activity) as ArrayList<Any>
    }

    private fun emojiItems(adapter: Any): List<Any> {
        val itemsField = findField(adapter.javaClass) { ArrayList::class.java.isAssignableFrom(it.type) } ?: return emptyList()
        itemsField.isAccessible = true
        val items = itemsField.get(adapter) as? List<*> ?: return emptyList()
        val emojiType = runCatching { Class.forName("com.tencent.mm.api.IEmojiInfo", false, adapter.javaClass.classLoader) }.getOrNull()
        return items.mapNotNull { item ->
            if (item == null) return@mapNotNull null
            val field = item.javaClass.declaredFields.firstOrNull { f ->
                emojiType?.let { it.isAssignableFrom(f.type) } == true || f.type.name.contains("EmojiInfo")
            } ?: return@mapNotNull null
            field.isAccessible = true
            runCatching { field.get(item) }.getOrNull()
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun syncAdapter(adapter: Any, selection: ArrayList<Any>) {
        val listField = findField(adapter.javaClass) { LinkedList::class.java.isAssignableFrom(it.type) } ?: return
        listField.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val list = listField.get(adapter) as? LinkedList<Any> ?: return
        list.clear()
        selection.forEach { info -> md5Of(info)?.let(list::add) }
        runCatching { Members.call(adapter, "notifyDataSetChanged") }
    }

    private fun md5Of(info: Any): String? = runCatching { Members.call(info, "getMd5") as? String }.getOrNull()?.takeIf { it.isNotEmpty() }

    private fun findField(type: Class<*>, accept: (Field) -> Boolean): Field? {
        var current: Class<*>? = type
        while (current != null && current != Any::class.java) {
            current.declaredFields.firstOrNull { !Modifier.isStatic(it.modifiers) && accept(it) }?.let { return it }
            current = current.superclass
        }
        return null
    }
}
