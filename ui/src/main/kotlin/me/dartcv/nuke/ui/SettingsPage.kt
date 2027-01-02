package me.dartcv.nuke.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.AssetManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import me.dartcv.nuke.i18n.Strings
import me.dartcv.nuke.runtime.log.Log
import me.dartcv.nuke.ui.bridge.BridgeBackend
import me.dartcv.nuke.ui.bridge.BridgeError
import me.dartcv.nuke.ui.bridge.BridgeSession
import me.dartcv.nuke.ui.bridge.UiHost
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.Executors

/**
 * The WebView with the settings page and its bridge (docs/10 sections 7 and 8), shown by [PageDialog] inside the
 * host and by the module's own Activity. Main thread only; the owner calls [close] and must handle [onClose].
 */
@SuppressLint("SetJavaScriptEnabled")
class SettingsPage(
    private val activity: Activity,
    private val backend: BridgeBackend,
    assets: AssetManager,
    /** Whether the user wants it dark; null leaves it to the system. */
    private val night: () -> Boolean?,
    debuggable: Boolean,
    /** "host", "welcome" or "standalone", docs/10 sections 2, 9 and 11. */
    private val mode: String,
    private val window: Window,
    /** Null where nothing of the page takes a picture. */
    private val pictures: PicturePicker?,
    /** Starts the host again; null where there is none. */
    private val restart: ((Activity) -> Unit)?,
    /** What the page shows in place of the settings, over a window that is seen through. */
    private val question: Question?,
    /** The page, or its failure, asks to be closed. */
    private val onClose: () -> Unit,
) : AutoCloseable {
    private val html = assets.open(PAGE).use { it.readBytes().toString(Charsets.UTF_8) }
    private val workers = List(2) { n -> Executors.newSingleThreadExecutor { Thread(it, "nuke-bridge-$n").apply { isDaemon = true } } }
    private val web = PageView(activity)
    private val session = BridgeSession(backend, workers[0], workers[1], ::evaluate, Host())
    private val overlay = question != null || mode == "welcome"
    private var dark = isDark
    private val removeListener = backend.addListener { method, _ -> if (method == "config.changed") activity.runOnUiThread(::updateTheme) }

    @Volatile
    private var insets = JSONObject()

    /** Set once the page runs; until then back closes at once, so a broken page cannot trap the user. */
    @Volatile
    private var pageReady = false
    private var released = false

    val view: View get() = web
    val isReady: Boolean get() = pageReady

    init {
        web.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setGeolocationEnabled(false)
        }
        if (debuggable) WebView.setWebContentsDebuggingEnabled(true)
        web.webViewClient = LocalOnlyClient()
        web.addJavascriptInterface(PageBridge(session), BRIDGE_NAME)
        web.setOnApplyWindowInsetsListener { _, i -> i.also(::updateInsets) }
        layOutEdgeToEdge(window)
        if (overlay) web.setBackgroundColor(Color.TRANSPARENT)
        if (question?.isSecret == true) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            web.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        // The style has to know before the page is first drawn.
        val document = if (!overlay) html else html.replaceFirst("<html", "<html data-dialog")
        web.loadDataWithBaseURL(BASE_URL, document, "text/html", "utf-8", null)
    }

    fun textChanged() = session.notify("ui.dialogText", JSONObject().put("text", question?.text))

    fun progressChanged() = session.notify("ui.dialogProgress", JSONObject().put("progress", question?.progress ?: JSONObject.NULL))

    fun trayChanged() = session.notify("ui.trayChanged")

    fun back() {
        if (pageReady) session.notify("ui.back") else onClose()
    }

    override fun close() {
        if (released) return
        released = true
        removeListener()
        session.close()
        workers.forEach { it.shutdown() }
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
    }

    private fun evaluate(script: String) {
        activity.runOnUiThread { if (!released) web.evaluateJavascript(script, null) }
    }

    private val isDark: Boolean
        get() = night() ?: (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)

    private val theme: String get() = if (isDark) "dark" else "light"

    private fun layOutEdgeToEdge(window: Window) {
        if (overlay) {
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            // At once, so that a tap is seen to work while the page still starts.
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(if (question?.tray != null) TRAY_DIM else DIM)
        } else {
            // The page's own --background, so that it does not flash when it appears.
            window.setBackgroundDrawable(ColorDrawable(if (isDark) Color.rgb(10, 10, 10) else Color.rgb(244, 244, 246)))
        }
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        @Suppress("DEPRECATION") // Ignored from API 35 on, where the bars are transparent anyway.
        window.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION") // The page pads itself by the keyboard inset where the system reports one.
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION") // The default from API 35 on.
            window.setDecorFitsSystemWindows(false)
        }
        styleBars(window)
    }

    private fun updateTheme() {
        if (released || dark == isDark) return
        dark = isDark
        styleBars(window)
        session.notify("ui.themeChanged", JSONObject().put("theme", theme))
    }

    private fun styleBars(window: Window) {
        // What is dimmed is dark.
        val isDark = isDark || overlay
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.decorView.windowInsetsController?.setSystemBarsAppearance(if (isDark) 0 else light, light)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                if (isDark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }

    /** Insets in CSS pixels. */
    private fun updateInsets(i: WindowInsets) {
        val sides = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                .let { listOf(it.top, it.right, it.bottom, it.left) }
        } else {
            @Suppress("DEPRECATION")
            listOf(i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom, i.systemWindowInsetLeft)
        }
        val density = activity.resources.displayMetrics.density.toDouble()
        val next = JSONObject()
        listOf("top", "right", "bottom", "left").zip(sides).forEach { (side, px) -> next.put(side, px / density) }
        if (next.toString() == insets.toString()) return
        insets = next
        session.notify("ui.insetsChanged", next)
    }

    private inner class Host : UiHost {
        override fun close() = activity.runOnUiThread { if (!released) onClose() }

        /** Android leaves it out if the user turned touch feedback off for the whole system. */
        override fun haptic(toggle: Boolean) = activity.runOnUiThread {
            val kind = when {
                !toggle -> HapticFeedbackConstants.CONTEXT_CLICK
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> HapticFeedbackConstants.TOGGLE_ON
                else -> HapticFeedbackConstants.VIRTUAL_KEY
            }
            if (!released) web.performHapticFeedback(kind)
        }

        override fun toast(key: String) {
            val text = Strings.byName(key)
            activity.runOnUiThread { Toast.makeText(activity, text, Toast.LENGTH_SHORT).show() }
        }

        override fun pickPicture(side: Int) = activity.runOnUiThread {
            if (!released) pictures?.pick(activity, side) { data, error -> session.notify("ui.picturePicked", JSONObject().put("data", data).put("error", error)) }
        }

        override fun pickFile(id: String, key: String, type: String, maxBytes: Int, side: Int) = activity.runOnUiThread {
            val keep = { file: File, name: String ->
                backend.call("module.options.set_file", JSONObject().put("id", id).put("key", key).put("file", file.path).put("name", name))
                Unit
            }
            if (!released) pictures?.pickFile(activity, type, maxBytes.toLong(), side, keep) { error -> session.notify("ui.filePicked", JSONObject().put("error", error)) }
        }

        override fun restart() = activity.runOnUiThread { if (!released) restart?.invoke(activity) }

        override fun answer(button: Int?, chosen: List<Int>, typed: String, picked: List<String>) =
            activity.runOnUiThread { if (!released) question?.answer(button, chosen, typed, picked) }

        override fun tray(action: String, params: JSONObject): Any =
            (question?.tray ?: throw BridgeError("UNAVAILABLE", "The page shows no files")).call(action, params)

        override fun environment(): JSONObject {
            pageReady = true
            val environment = JSONObject().put("mode", mode).put("theme", theme).put("insets", insets)
            return if (question == null) environment else environment.put("mode", "dialog").put("dialog", question.toJson())
        }
    }

    private inner class PageView(context: Context) : WebView(context) {
        override fun onConfigurationChanged(newConfig: Configuration?) {
            super.onConfigurationChanged(newConfig)
            updateTheme()
        }
    }

    /** The page is one local document: no navigation and no request leaves it. */
    private inner class LocalOnlyClient : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            if (isLocal(request.url.scheme)) null
            else WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))

        /** Without this override a crashed renderer takes the host down. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            Log.w("settings_renderer_gone crashed=${detail.didCrash()}")
            question?.drop()
            onClose()
            return true
        }
    }

    internal companion object {
        private const val PAGE = "webui/index.html"
        private const val BASE_URL = "https://nuke.invalid/"
        private const val BRIDGE_NAME = "NukeBridge"

        /** As the page dims itself below its own dialogs. */
        private const val DIM = .6f

        /** The chat above the files stays readable. */
        private const val TRAY_DIM = .28f

        /** loadDataWithBaseURL loads the page itself through a data: URL, which is intercepted like any request. */
        fun isLocal(scheme: String?): Boolean = scheme == "data"
    }
}

/** The only object the page can reach. */
internal class PageBridge(private val session: BridgeSession) {
    @JavascriptInterface
    fun postMessage(json: String) = session.receive(json)
}
