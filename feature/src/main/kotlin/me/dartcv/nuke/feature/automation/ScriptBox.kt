package me.dartcv.nuke.feature.automation

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import org.json.JSONObject
import java.io.ByteArrayInputStream

/** Runs scripts; what they say comes to who made this. Main thread. */
internal interface ScriptBox {
    /** Anew, if it runs already. */
    fun start(id: Long, code: String)
    fun stop(id: Long)

    /** Gives [message] to a script that runs. */
    fun tell(id: Long, message: JSONObject)
    fun close()
}

/**
 * Runs each script in a worker of its own within a WebView that nobody sees. A worker has no document, and the policy of the page that
 * starts it, which it inherits, allows no connection of any kind; so a script has only what [PRELUDE] gives it. What it says goes to
 * [onSaid] with its id, which the page adds and the script cannot change, on any thread. [onGone] hears when Android ended the
 * process that runs them all.
 */
@SuppressLint("SetJavaScriptEnabled")
internal class WebScriptBox(context: Context, private val onSaid: (id: Long, json: String) -> Unit, private val onGone: () -> Unit) : ScriptBox {
    private var isReady = false
    private val early = ArrayList<String>()

    private val web = WebView(context).apply {
        settings.apply {
            javaScriptEnabled = true
            blockNetworkLoads = true
            blockNetworkImage = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            setGeolocationEnabled(false)
        }
        webViewClient = Alone()
        addJavascriptInterface(Ear(), "ear")
        // Without an address the page belongs to nobody, so that it has no cookies and no storage either.
        loadDataWithBaseURL(null, PAGE, "text/html", "utf-8", null)
    }

    override fun start(id: Long, code: String) = run("start($id,${JSONObject.quote(PRELUDE + code)})")
    override fun stop(id: Long) = run("stop($id)")
    override fun tell(id: Long, message: JSONObject) = run("tell($id,$message)")

    override fun close() {
        web.removeJavascriptInterface("ear")
        web.destroy()
    }

    private fun run(script: String) {
        if (isReady) web.evaluateJavascript(script, null) else early += script
    }

    private inner class Ear {
        /** On a thread of the WebView's. */
        @JavascriptInterface
        fun hear(id: String, json: String) {
            onSaid(id.toLongOrNull() ?: return, json)
        }
    }

    private inner class Alone : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) {
            isReady = true
            early.forEach { view.evaluateJavascript(it, null) }
            early.clear()
        }

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            if (request.url.scheme in listOf("data", "blob", "about")) null
            else WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))

        /** Without this override a script that takes all the memory takes WeChat down. */
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onGone()
            return true
        }
    }

    internal companion object {
        private const val PAGE = """<!doctype html><meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; worker-src blob:"><script>
const workers = new Map();
function stop(id) { const w = workers.get(id); if (w) { w.terminate(); workers.delete(id); } }
function start(id, code) {
  stop(id);
  const url = URL.createObjectURL(new Blob([code], { type: "text/javascript" }));
  const w = new Worker(url);
  setTimeout(() => URL.revokeObjectURL(url), 30000);
  w.onmessage = (e) => { if (workers.get(id) === w) ear.hear(String(id), JSON.stringify(e.data)); };
  w.onerror = (e) => { e.preventDefault(); ear.hear(String(id), JSON.stringify({ kind: "log", text: e.message + " (line " + e.lineno + ")" })); };
  workers.set(id, w);
}
function tell(id, data) { const w = workers.get(id); if (w) w.postMessage(data); }
</script>"""

        /** What a script finds (docs/07). On one line, so that the numbers of its own lines stay right. */
        const val PRELUDE = "const nuke=(()=>{const say=self.postMessage.bind(self),open=new Map(),ears=[];let last=0;" +
            "const text=(x)=>typeof x===\"string\"?x:x instanceof Error?String(x):JSON.stringify(x);" +
            "const log=(...all)=>say({kind:\"log\",text:all.map(text).join(\" \")});" +
            "const call=(tool,input={})=>new Promise((yes,no)=>{open.set(++last,{yes,no});say({kind:\"call\",call:last,tool:String(tool),input})});" +
            "self.onmessage=(e)=>{const m=e.data;if(m.kind===\"message\"){for(const f of ears)Promise.resolve(m.message).then(f).catch(log);return}" +
            "const w=open.get(m.call);open.delete(m.call);if(w)m.error?w.no(new Error(m.error)):w.yes(m.result)};" +
            "self.addEventListener(\"unhandledrejection\",(e)=>{e.preventDefault();log(e.reason)});" +
            "return Object.freeze({log,call,onMessage:(f)=>{ears.push(f)},send:(peer,text)=>call(\"send_message\",{peer,content:{type:\"text\",text:String(text)}})})})();"
    }
}
