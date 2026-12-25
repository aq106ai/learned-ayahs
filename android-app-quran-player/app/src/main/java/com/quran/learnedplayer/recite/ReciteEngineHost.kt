package com.quran.learnedplayer.recite

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebMessagePortCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File

/**
 * The hidden WebView that runs the web app's listening engine and judge (assets/recite/, packaged
 * from web-app/ by Gradle). It loads one local page, can reach no network, and is talked to over
 * one message port. Main thread only.
 */
class ReciteEngineHost(
    context: Context,
    private val modelsDir: File,
    private val onMessage: (JSONObject) -> Unit,
) {
    private val app = context.applicationContext
    private var port: WebMessagePortCompat? = null
    private var closed = false

    private val loader = WebViewAssetLoader.Builder()
        .setDomain(WebViewAssetLoader.DEFAULT_DOMAIN)
        .addPathHandler("/recite/") { path -> respond(path) { app.assets.open("recite/$path") to null } }
        .addPathHandler("/recite-models/") { path ->
            respond(path) {
                val file = File(modelsDir, path)
                require(file.canonicalPath.startsWith(modelsDir.canonicalPath + File.separator))
                file.inputStream() to file.length()
            }
        }
        .build()

    @SuppressLint("SetJavaScriptEnabled")
    private val web = WebView(app).apply {
        settings.javaScriptEnabled = true // our own page only: see shouldInterceptRequest
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.blockNetworkLoads = true
        // The page is never on screen; by default its process could then be the first to be killed.
        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
                loader.shouldInterceptRequest(request.url) ?: refused()

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun onPageFinished(view: WebView, url: String) = connect()

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (!closed) onMessage(JSONObject().put("type", "failed").put("code", "gone"))
                close()
                return true
            }
        }
    }

    fun open() = web.loadUrl("$ORIGIN/recite/bridge.html")

    @SuppressLint("RequiresFeature") // missing() is checked before this is created
    private fun connect() {
        if (closed || port != null) return
        val (ours, theirs) = WebViewCompat.createWebMessageChannel(web)
        port = ours
        ours.setWebMessageCallback(object : WebMessagePortCompat.WebMessageCallbackCompat() {
            override fun onMessage(port: WebMessagePortCompat, message: WebMessageCompat?) {
                val text = message?.takeIf { it.type == WebMessageCompat.TYPE_STRING }?.data ?: return
                if (!closed) onMessage(JSONObject(text))
            }
        })
        WebViewCompat.postWebMessage(web, WebMessageCompat("port", arrayOf(theirs)), Uri.parse(ORIGIN))
    }

    @SuppressLint("RequiresFeature")
    fun send(message: JSONObject) {
        if (!closed) port?.postMessage(WebMessageCompat(message.toString()))
    }

    /** Sixteen-bit little-endian samples at 16 kHz, for the turn last started. */
    @SuppressLint("RequiresFeature")
    fun sendAudio(pcm: ByteArray) {
        if (!closed) port?.postMessage(WebMessageCompat(pcm))
    }

    @SuppressLint("RequiresFeature")
    fun close() {
        if (closed) return
        closed = true
        port?.close()
        web.destroy()
    }

    private fun respond(path: String, open: () -> Pair<java.io.InputStream, Long?>): WebResourceResponse = try {
        val (stream, length) = open()
        val headers = if (length == null) emptyMap() else mapOf("Content-Length" to length.toString())
        WebResourceResponse(mimeOf(path), null, 200, "OK", headers, stream)
    } catch (_: Exception) {
        refused()
    }

    private fun refused() =
        WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    companion object {
        const val ORIGIN = "https://${WebViewAssetLoader.DEFAULT_DOMAIN}"
        const val MODELS = "$ORIGIN/recite-models/"

        /** The first WebView with everything the engine and the judge use. */
        private const val OLDEST = 97

        /** What this phone's WebView is too old for, or null. */
        fun missing(context: Context): String? {
            val version = runCatching { WebViewCompat.getCurrentWebViewPackage(context)?.versionName }.getOrNull() ?: return "webview"
            if ((version.substringBefore('.').toIntOrNull() ?: OLDEST) < OLDEST) return version
            return listOf(
                WebViewFeature.CREATE_WEB_MESSAGE_CHANNEL,
                WebViewFeature.POST_WEB_MESSAGE,
                WebViewFeature.WEB_MESSAGE_PORT_POST_MESSAGE,
                WebViewFeature.WEB_MESSAGE_PORT_SET_MESSAGE_CALLBACK,
                WebViewFeature.WEB_MESSAGE_PORT_CLOSE,
                WebViewFeature.WEB_MESSAGE_ARRAY_BUFFER,
            ).firstOrNull { !WebViewFeature.isFeatureSupported(it) }
        }

        private fun mimeOf(path: String) = when (path.substringAfterLast('.')) {
            "html" -> "text/html"
            "js" -> "text/javascript"
            "json" -> "application/json"
            "wasm" -> "application/wasm"
            else -> "application/octet-stream"
        }
    }
}
