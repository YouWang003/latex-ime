package com.latexime.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Handler
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import java.io.ByteArrayInputStream
import java.io.IOException
import org.json.JSONObject

/**
 * 预览与导出 WebView 共用的无状态配置、离线资源拦截与生命周期辅助工具。
 */
internal object KatexWebViewHelper {

    const val HOST = "latexime.local"
    const val PREVIEW_ENTRY = "https://$HOST/preview.html"
    const val EXPORT_ENTRY = "https://$HOST/preview.html?export=1"
    const val EXPORT_INK_COLOR = "#1B1C1E"
    const val LIGHT_CARET_COLOR = "#2F6FED"

    private const val READY_POLL_MS = 60L
    private const val MAX_READY_POLLS = 10

    @SuppressLint("SetJavaScriptEnabled")
    fun configureWebView(
        wv: WebView,
        useSoftwareLayer: Boolean,
        backgroundColor: Int = Color.TRANSPARENT
    ) {
        wv.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            loadWithOverviewMode = false
            useWideViewPort = false
            mediaPlaybackRequiresUserGesture = true
            // 锁定系统字体缩放与布局算法，彻底避免 Chromium Font Boosting 造成括号或符号大小失真
            textZoom = 100
            layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            wv.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        wv.setBackgroundColor(backgroundColor)
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        wv.overScrollMode = View.OVER_SCROLL_NEVER
        // 预览与导出统一固定使用软件层：避开 IME Surface 重建与 Chromium 硬件 Functor 失步黑洞
        wv.setLayerType(
            if (useSoftwareLayer) View.LAYER_TYPE_SOFTWARE else View.LAYER_TYPE_NONE,
            null
        )
    }

    /** 虚拟域名 -> assets/katex/ 的资源映射。 */
    fun intercept(context: Context, host: String?, path: String?): WebResourceResponse? {
        if (host == null || !host.equals(HOST, ignoreCase = true)) return null
        val rel = (path ?: return notFound()).trimStart('/')
        if (rel.isEmpty() || rel.contains("..")) return notFound()
        val assetPath = "katex/$rel"
        return try {
            val stream = context.assets.open(assetPath)
            val mime = mimeOf(rel)
            val encoding = if (isTextual(mime)) "utf-8" else null
            WebResourceResponse(mime, encoding, stream)
        } catch (_: IOException) {
            notFound()
        }
    }

    fun applyThemeColors(
        wv: WebView,
        inkColor: String,
        cursorColor: String,
        isDark: Boolean,
        bgColor: String = ""
    ) {
        eval(
            wv,
            "(function(){try{window.setTheme && window.setTheme(" +
                "${JSONObject.quote(inkColor)}, ${JSONObject.quote(cursorColor)}, $isDark, ${JSONObject.quote(bgColor)});}catch(e){}})()"
        )
    }

    fun applyDisplayMode(wv: WebView, enabled: Boolean) {
        eval(
            wv,
            "(function(){try{window.setDisplayMode && window.setDisplayMode($enabled);}catch(e){}})()"
        )
    }

    fun eval(wv: WebView, js: String) {
        try {
            wv.evaluateJavascript(js, null)
        } catch (_: Throwable) {
            // WebView 已 detach，忽略
        }
    }

    fun verifyWebViewReady(
        wv: WebView,
        handler: Handler,
        isDestroyed: () -> Boolean,
        attempt: Int = 0,
        onVerified: () -> Unit
    ) {
        if (isDestroyed()) return
        try {
            wv.evaluateJavascript(
                "(function(){return !!(window.__isReady && window.__isReady());})()"
            ) { raw ->
                if (isDestroyed()) return@evaluateJavascript
                val ok = raw?.trim() == "true"
                if (ok || attempt >= MAX_READY_POLLS) {
                    onVerified()
                } else {
                    handler.postDelayed(
                        { verifyWebViewReady(wv, handler, isDestroyed, attempt + 1, onVerified) },
                        READY_POLL_MS
                    )
                }
            }
        } catch (_: Throwable) {
            if (attempt < MAX_READY_POLLS) {
                handler.postDelayed(
                    { verifyWebViewReady(wv, handler, isDestroyed, attempt + 1, onVerified) },
                    READY_POLL_MS
                )
            } else {
                onVerified()
            }
        }
    }

    fun destroyWebView(wv: WebView) {
        try {
            (wv.parent as? ViewGroup)?.removeView(wv)
        } catch (_: Throwable) {
            // 忽略视图树状态
        }
        try {
            wv.stopLoading()
            wv.loadUrl("about:blank")
            wv.destroy()
        } catch (_: Throwable) {
            // 已销毁
        }
    }

    private fun notFound(): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            "utf-8",
            ByteArrayInputStream("not found".toByteArray())
        )

    private fun mimeOf(name: String): String = when {
        name.endsWith(".html") -> "text/html"
        name.endsWith(".css") -> "text/css"
        name.endsWith(".js") -> "application/javascript"
        name.endsWith(".woff2") -> "font/woff2"
        name.endsWith(".woff") -> "font/woff"
        name.endsWith(".ttf") -> "font/ttf"
        else -> "application/octet-stream"
    }

    private fun isTextual(mime: String): Boolean =
        mime.startsWith("text/") || mime.contains("javascript")
}
