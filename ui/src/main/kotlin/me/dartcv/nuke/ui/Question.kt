package me.dartcv.nuke.ui

import me.dartcv.nuke.feature.api.DialogContent
import org.json.JSONArray
import org.json.JSONObject

/**
 * A dialog that the page shows, until its one end: an answer, the user closing it, or a [drop] when neither will come.
 * What [content] calls runs in [run]. Main thread, but for [toJson].
 */
class Question(private val content: DialogContent, private val run: (() -> Unit) -> Unit, private val onGone: () -> Unit) {
    /** Changes while the page may still be starting. */
    @Volatile
    var text: String = content.text
    @Volatile
    var progress: Float? = content.progress
    /** Whether what the user types is for nobody else's eyes. */
    val isSecret: Boolean get() = content.input?.isPin == true
    /** What the page works with until it is gone. */
    internal val tray: TrayCalls? = content.tray?.let(::TrayCalls)
    private var isDecided = false
    private var isGone = false

    fun answer(button: Int?, chosen: List<Int>, typed: String, picked: List<String>) = decide { content.answer(button, chosen, typed, picked) }

    /** The dialog is no longer there; that was the user, unless something else came first. */
    fun gone() {
        if (isGone) return
        isGone = true
        onGone()
        decide(content.onCancel)
    }

    /** Nothing of the content is called from now on. */
    fun drop() {
        isDecided = true
    }

    private fun decide(action: () -> Unit) {
        if (isDecided) return
        isDecided = true
        run(action)
    }

    internal fun toJson(): JSONObject = JSONObject().put("title", content.title).put("text", text).put("items", JSONArray(content.items)).put("limit", content.limit)
        .put("sections", JSONArray(content.sections.map { section -> JSONObject().put("title", section.title).put("rows", JSONArray(section.rows.map { JSONArray(listOf(it.label, it.value)) })) }))
        .put("note", content.note)
        .put("input", content.input?.let { JSONObject().put("hint", it.hint).put("text", it.text).put("maxLength", it.maxLength).put("lines", it.lines).put("mayBeEmpty", it.mayBeEmpty).put("pin", it.isPin) } ?: JSONObject.NULL)
        .put("peers", content.peers?.let { JSONObject().put("groups", it.groups).put("official", it.official).put("limit", it.limit).put("chosen", JSONArray(it.chosen)) } ?: JSONObject.NULL)
        .put("buttons", JSONArray(content.buttons.map { JSONObject().put("text", it.text).put("main", it.isMain) }))
        .put("progress", progress ?: JSONObject.NULL)
        .put("panel", content.panel?.let { JSONObject().put("icons", JSONArray(it.icons)) } ?: JSONObject.NULL)
        .put("tray", content.tray?.kind?.name ?: JSONObject.NULL)
}
