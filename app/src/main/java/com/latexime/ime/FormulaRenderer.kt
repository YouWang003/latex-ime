package com.latexime.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.util.Locale
import org.json.JSONObject

/**
 * 顶部公式渲染器：本地离线 KaTeX + 预览/导出双 WebView 隔离调度。
 *
 * - 预览区固定使用软件合成层（`LAYER_TYPE_SOFTWARE`）+ 实心预览底色；
 * - 显式跟踪宿主展示态与 Chromium `AwContents` 窗口可见性（修复快速隐藏/取消动画后
 *   `dispatchWindowVisibilityChanged(GONE)` 漏配对导致 `document.hidden` 永久停帧）；
 * - 导图捕获委托给懒加载的 [FormulaExportCapturer]，保留透明背景以支持墨迹裁边。
 */
class FormulaRenderer(
    initialPreviewWebView: WebView,
    private val previewHost: ViewGroup
) {

    companion object {
        private const val BRIDGE_NAME = "LatexImeBridge"
        private const val MAX_RENDER_RETRIES = 3
        private const val MAX_CRASH_RECREATES = 3
        private const val RENDER_RETRY_MS = 120L

        private fun toRgbHex(colorInt: Int): String =
            String.format(Locale.US, "#%06X", 0xFFFFFF and colorInt)
    }

    inner class CursorBridge {
        @JavascriptInterface
        fun onCursorPicked(pos: Int) {
            handler.post {
                if (!destroyed && !exportCapturer.isBusy) {
                    onCursorPicked?.invoke(pos)
                }
            }
        }

        @JavascriptInterface
        fun onFrameRendered(seq: Long) {
            handler.post {
                if (!destroyed && seq == renderSeq && previewWebView.visibility == View.VISIBLE) {
                    previewWebView.invalidate()
                }
            }
        }
    }

    private val context: Context = initialPreviewWebView.context
    private val handler = Handler(Looper.getMainLooper())
    private val exportCapturer = FormulaExportCapturer(context, previewHost, handler)

    private var previewWebView: WebView = initialPreviewWebView
    private var previewReady = false
    private var hostShowing = false
    private var desiredTex: String = ""
    private var desiredCursor: Int = 0
    private var pendingTex: String? = null
    private var pendingCursor: Int = 0
    private var lastRenderedTex: String? = null
    private var lastRenderedCursor: Int = -1
    private var renderScheduled = false
    private var pendingRenderRunnable: Runnable? = null
    private var retryRunnable: Runnable? = null
    private var hostSyncRunnable: Runnable? = null
    private var renderSeq: Long = 0L
    private var retryCount: Int = 0
    private var renderCrashCount: Int = 0
    private var windowVisible: Boolean = initialPreviewWebView.windowVisibility == View.VISIBLE
    private var textColor = KatexWebViewHelper.EXPORT_INK_COLOR
    private var caretColor = KatexWebViewHelper.LIGHT_CARET_COLOR
    private var darkTheme = false
    private var englishUi = false
    private var bgColorInt: Int = Color.WHITE
    private var bgColorHex: String = "#FFFFFF"
    private var displayMode = true
    private var destroyed = false
    private var previewLayoutListener: View.OnLayoutChangeListener? = null

    /** 预览页面与 KaTeX 就绪后回调（用于隐藏占位提示）。 */
    var onReady: (() -> Unit)? = null

    /** 用户在预览区点击公式节点或空槽时回调源码光标下标。 */
    var onCursorPicked: ((Int) -> Unit)? = null

    fun attach() {
        bindPreviewWebView(previewWebView)
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun bindPreviewWebView(wv: WebView) {
        KatexWebViewHelper.configureWebView(
            wv = wv,
            useSoftwareLayer = true,
            backgroundColor = bgColorInt
        )
        wv.isFocusable = false
        wv.isFocusableInTouchMode = false
        wv.addJavascriptInterface(CursorBridge(), BRIDGE_NAME)

        val layoutListener = View.OnLayoutChangeListener { v, l, t, r, b, ol, ot, or, ob ->
            if (destroyed || v !== previewWebView) return@OnLayoutChangeListener
            val newW = r - l
            val newH = b - t
            val oldW = or - ol
            val oldH = ob - ot
            if (newW > 0 && newH > 0 && (oldW <= 0 || oldH <= 0 || newW != oldW || newH != oldH)) {
                val queued = pendingTex
                if (queued != null && previewReady) {
                    render(queued, pendingCursor, force = true)
                } else if (!lastRenderedTex.isNullOrEmpty() && previewReady) {
                    KatexWebViewHelper.eval(wv, "(function(){try{window.__refit && window.__refit();}catch(e){}})()")
                    wv.invalidate()
                }
            }
        }
        previewLayoutListener = layoutListener
        wv.addOnLayoutChangeListener(layoutListener)

        wv.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? =
                KatexWebViewHelper.intercept(context, request.url.host, request.url.path)

            @Deprecated("API < 21 兜底，minSdk 24 之后不会走到")
            override fun shouldInterceptRequest(
                view: WebView,
                url: String
            ): WebResourceResponse? = null

            override fun onPageFinished(view: WebView, url: String) {
                if (destroyed || view !== previewWebView || !url.startsWith("https://${KatexWebViewHelper.HOST}/")) {
                    return
                }
                KatexWebViewHelper.verifyWebViewReady(
                    wv = view,
                    handler = handler,
                    isDestroyed = { destroyed || view !== previewWebView }
                ) {
                    markPreviewReady(view)
                }
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail
            ): Boolean {
                handlePreviewRenderProcessGone(view)
                return true
            }
        }

        wv.loadUrl(KatexWebViewHelper.PREVIEW_ENTRY)
    }

    private fun handlePreviewRenderProcessGone(crashedView: WebView) {
        if (crashedView !== previewWebView) {
            KatexWebViewHelper.destroyWebView(crashedView)
            return
        }
        previewReady = false
        lastRenderedTex = null
        lastRenderedCursor = -1
        renderScheduled = false
        pendingRenderRunnable?.let { handler.removeCallbacks(it) }
        pendingRenderRunnable = null
        retryRunnable?.let { handler.removeCallbacks(it) }
        retryRunnable = null
        pendingTex = desiredTex.takeIf { it.isNotEmpty() }
        pendingCursor = desiredCursor

        previewLayoutListener?.let {
            crashedView.removeOnLayoutChangeListener(it)
            previewLayoutListener = null
        }
        try {
            crashedView.removeJavascriptInterface(BRIDGE_NAME)
        } catch (_: Throwable) {
            // 已失效
        }

        val insertIdx = previewHost.indexOfChild(crashedView).coerceAtLeast(0)
        val lp = crashedView.layoutParams ?: FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        KatexWebViewHelper.destroyWebView(crashedView)

        if (destroyed || renderCrashCount >= MAX_CRASH_RECREATES) return
        renderCrashCount++

        val fresh = WebView(context)
        fresh.id = crashedView.id
        fresh.visibility = View.VISIBLE
        previewHost.addView(fresh, insertIdx, lp)
        previewWebView = fresh
        bindPreviewWebView(fresh)
    }

    private fun markPreviewReady(wv: WebView) {
        if (destroyed || wv !== previewWebView) return
        previewReady = true
        renderCrashCount = 0
        KatexWebViewHelper.applyThemeColors(wv, textColor, caretColor, darkTheme, bgColorHex)
        KatexWebViewHelper.applyDisplayMode(wv, displayMode)
        KatexWebViewHelper.eval(
            wv,
            "(function(){try{window.setPaused && window.setPaused(${!windowVisible});}catch(e){}})()"
        )
        val targetTex = pendingTex ?: desiredTex.takeIf { it.isNotEmpty() }
        if (targetTex != null) {
            val c = if (pendingTex != null) pendingCursor else desiredCursor
            render(targetTex, c, force = true)
        } else {
            clearImmediate(force = true)
        }
        onReady?.invoke()
    }

    fun setTextColor(color: String) {
        setThemeColors(color, caretColor, darkTheme, bgColorInt)
    }

    /** 深浅主题下的预览前景色、光标颜色与实心预览底色。 */
    fun setThemeColors(
        inkColor: String,
        cursorColor: String,
        isDark: Boolean = darkTheme,
        backgroundColorInt: Int = bgColorInt
    ) {
        if (textColor == inkColor &&
            caretColor == cursorColor &&
            darkTheme == isDark &&
            bgColorInt == backgroundColorInt
        ) {
            return
        }
        textColor = inkColor
        caretColor = cursorColor
        darkTheme = isDark
        bgColorInt = backgroundColorInt
        bgColorHex = toRgbHex(backgroundColorInt)
        previewWebView.setBackgroundColor(backgroundColorInt)
        if (previewReady) {
            KatexWebViewHelper.applyThemeColors(previewWebView, inkColor, cursorColor, isDark, bgColorHex)
        }
    }

    /** 设置预览状态胶囊语言（仅影响待定提示文本，不触碰 WebView 渲染管线）。 */
    fun setEnglishUi(english: Boolean) {
        englishUi = english
    }

    /** 设置 KaTeX 是否以行间样式（displayMode）渲染。 */
    fun setDisplayMode(enabled: Boolean) {
        if (displayMode == enabled) return
        displayMode = enabled
        if (previewReady) {
            KatexWebViewHelper.applyDisplayMode(previewWebView, enabled)
        }
        exportCapturer.setDisplayMode(enabled)
    }

    /**
     * 补发 `dispatchWindowVisibilityChanged(VISIBLE)` 唤醒可能因隐藏动画被取消而卡在
     * `WebContents::WasHidden()`（`document.hidden === true`）状态的 Chromium WebView。
     */
    private fun ensureWebViewAwake() {
        if (destroyed || !previewWebView.isAttachedToWindow) return
        if (previewWebView.visibility != View.VISIBLE) {
            previewWebView.visibility = View.VISIBLE
        }
        if (!windowVisible && previewWebView.windowVisibility == View.VISIBLE) {
            windowVisible = true
            previewWebView.dispatchWindowVisibilityChanged(View.VISIBLE)
        }
    }

    /**
     * 键盘宿主展示时更新期望公式并确保 Chromium AwContents 从 hidden 态唤醒。
     */
    fun onHostShown(currentTex: String, currentCursor: Int) {
        if (destroyed) return
        hostShowing = true
        val safeCursor = currentCursor.coerceIn(0, currentTex.length)
        desiredTex = currentTex
        desiredCursor = safeCursor
        ensureWebViewAwake()
        if (previewReady) {
            KatexWebViewHelper.eval(
                previewWebView,
                "(function(){try{window.setPaused && window.setPaused(false);}catch(e){}})()"
            )
        }
        if (currentTex.isNotEmpty() || lastRenderedTex != "") {
            scheduleHostSync()
        }
    }

    /**
     * 键盘宿主收起时仅暂停光标闪烁 CSS 动画并取消待执行的同步调度。
     */
    fun onHostHidden() {
        if (destroyed) return
        hostShowing = false
        hostSyncRunnable?.let { handler.removeCallbacks(it) }
        hostSyncRunnable = null
        if (previewReady) {
            KatexWebViewHelper.eval(
                previewWebView,
                "(function(){try{window.setPaused && window.setPaused(true);}catch(e){}})()"
            )
        }
    }

    /**
     * 响应预览容器捕获到的窗口可见性变更（Surface 挂载/卸载后触发，作为 [windowVisible] 唯一真实源）。
     */
    fun onWindowVisibilityChanged(visibility: Int) {
        if (destroyed) return
        val nowVisible = visibility == View.VISIBLE
        val becameVisible = nowVisible && !windowVisible
        windowVisible = nowVisible
        if (!nowVisible) {
            hostSyncRunnable?.let { handler.removeCallbacks(it) }
            hostSyncRunnable = null
            if (previewReady) {
                KatexWebViewHelper.eval(
                    previewWebView,
                    "(function(){try{window.setPaused && window.setPaused(true);}catch(e){}})()"
                )
            }
            if (hostShowing && previewWebView.windowVisibility == View.VISIBLE) {
                handler.post {
                    if (!destroyed && hostShowing && previewWebView.windowVisibility == View.VISIBLE) {
                        ensureWebViewAwake()
                    }
                }
            }
            return
        }
        if (becameVisible) {
            if (previewReady) {
                KatexWebViewHelper.eval(
                    previewWebView,
                    "(function(){try{window.setPaused && window.setPaused(false);}catch(e){}})()"
                )
            }
            scheduleHostSync()
        }
    }

    /** 将同一消息循环内的多次宿主唤醒合并为单次预览同步。 */
    private fun scheduleHostSync() {
        hostSyncRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            hostSyncRunnable = null
            if (destroyed) return@Runnable
            ensureWebViewAwake()
            if (desiredTex.isNotEmpty()) {
                render(desiredTex, desiredCursor, force = true)
            } else if (lastRenderedTex != "") {
                clearImmediate(force = true)
            }
            previewWebView.invalidate()
        }
        hostSyncRunnable = r
        handler.post(r)
    }

    /**
     * 立即取消挂起的延迟渲染与重试，并清空预览内容。
     */
    fun clearImmediate(force: Boolean = false) {
        if (!force &&
            desiredTex.isEmpty() &&
            lastRenderedTex == "" &&
            pendingTex == null &&
            !renderScheduled &&
            retryRunnable == null
        ) {
            return
        }
        desiredTex = ""
        desiredCursor = 0
        val seq = ++renderSeq
        retryCount = 0
        pendingRenderRunnable?.let { handler.removeCallbacks(it) }
        pendingRenderRunnable = null
        retryRunnable?.let { handler.removeCallbacks(it) }
        retryRunnable = null
        renderScheduled = false
        pendingTex = null
        lastRenderedTex = ""
        lastRenderedCursor = 0
        if (previewReady) {
            dispatchClearJs(seq, attempt = 0)
        }
    }

    private fun dispatchClearJs(seq: Long, attempt: Int) {
        try {
            previewWebView.evaluateJavascript(
                "(function(){try{" +
                    "if(!window.render) return 'not_ready';" +
                    "var st = window.render('', '', '', $seq);" +
                    "return document.hidden ? ('hidden:' + st) : st;" +
                    "}catch(e){return 'err';}})()"
            ) { raw ->
                if (destroyed || seq != renderSeq || desiredTex.isNotEmpty()) return@evaluateJavascript
                val status = raw?.trim()?.trim('"')
                if (status != null && status.startsWith("hidden:")) {
                    windowVisible = false
                    ensureWebViewAwake()
                    previewWebView.invalidate()
                    return@evaluateJavascript
                }
                if (status == "not_ready" || status == "err") {
                    lastRenderedTex = null
                    scheduleClearRetry(seq, attempt, forceReload = (status == "not_ready"))
                    return@evaluateJavascript
                }
                previewWebView.invalidate()
                previewWebView.postInvalidateOnAnimation()
            }
        } catch (_: Throwable) {
            lastRenderedTex = null
            scheduleClearRetry(seq, attempt, forceReload = false)
        }
    }

    private fun scheduleClearRetry(seq: Long, attempt: Int, forceReload: Boolean) {
        if (destroyed || seq != renderSeq || desiredTex.isNotEmpty()) return
        if (attempt >= MAX_RENDER_RETRIES) {
            if (forceReload) {
                previewReady = false
                previewWebView.loadUrl(KatexWebViewHelper.PREVIEW_ENTRY)
            }
            return
        }
        retryRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            retryRunnable = null
            if (destroyed || seq != renderSeq || desiredTex.isNotEmpty()) return@Runnable
            dispatchClearJs(seq, attempt + 1)
        }
        retryRunnable = r
        handler.postDelayed(r, RENDER_RETRY_MS)
    }

    /**
     * 请求渲染一段 LaTeX 及其光标位置。内部做 35ms 合并与尺寸/就绪保护，保证连续按键不丢帧。
     */
    fun render(tex: String, cursor: Int = tex.length, force: Boolean = false) {
        renderInternal(tex, cursor, force = force, resetRetry = true)
    }

    private fun renderInternal(tex: String, cursor: Int, force: Boolean, resetRetry: Boolean) {
        if (destroyed) return
        if (tex.isEmpty()) {
            clearImmediate(force = force)
            return
        }
        val safeCursor = cursor.coerceIn(0, tex.length)
        desiredTex = tex
        desiredCursor = safeCursor
        pendingTex = tex
        pendingCursor = safeCursor
        retryRunnable?.let { handler.removeCallbacks(it) }
        retryRunnable = null
        if (force) {
            if (resetRetry) retryCount = 0
            lastRenderedTex = null
            lastRenderedCursor = -1
        }
        if (!previewReady) return
        if (previewWebView.width <= 0 || previewWebView.height <= 0) {
            previewWebView.post {
                if (!destroyed && previewReady &&
                    previewWebView.width > 0 && previewWebView.height > 0 &&
                    pendingTex != null
                ) {
                    val queued = pendingTex ?: return@post
                    render(queued, pendingCursor, force = true)
                }
            }
            return
        }
        if (!force && tex == lastRenderedTex && safeCursor == lastRenderedCursor) return
        if (renderScheduled) {
            if (!force) return
            pendingRenderRunnable?.let { handler.removeCallbacks(it) }
            pendingRenderRunnable = null
            renderScheduled = false
        }
        renderScheduled = true
        val delayMs = if (force || lastRenderedTex.isNullOrEmpty()) 0L else 35L
        val runnable = Runnable {
            pendingRenderRunnable = null
            renderScheduled = false
            if (destroyed || !previewReady) return@Runnable
            if (previewWebView.width <= 0 || previewWebView.height <= 0) return@Runnable
            val raw = pendingTex ?: return@Runnable
            val cur = pendingCursor
            if (!force && raw == lastRenderedTex && cur == lastRenderedCursor) {
                pendingTex = null
                return@Runnable
            }
            pendingTex = null
            dispatchRenderJs(raw, cur)
        }
        pendingRenderRunnable = runnable
        handler.postDelayed(runnable, delayMs)
    }

    private fun dispatchRenderJs(raw: String, cur: Int) {
        retryRunnable?.let { handler.removeCallbacks(it) }
        retryRunnable = null
        val seq = ++renderSeq
        lastRenderedTex = raw
        lastRenderedCursor = cur

        val projected = LatexPreviewProjector.project(raw, cur)
        val hint = LatexPreviewProjector.pendingStatusHint(raw, cur, english = englishUi)
        val rawQuoted = JSONObject.quote(raw)
        val previewQuoted = JSONObject.quote(projected)
        val hintQuoted = JSONObject.quote(hint)
        val js = "(function(){try{" +
            "if(!window.render) return 'not_ready';" +
            "var st = window.render($rawQuoted, $previewQuoted, $hintQuoted, $seq);" +
            "return document.hidden ? ('hidden:' + st) : st;" +
            "}catch(e){return 'err';}})()"

        try {
            previewWebView.evaluateJavascript(js) { result ->
                if (destroyed || seq != renderSeq || raw != desiredTex || cur != desiredCursor) {
                    return@evaluateJavascript
                }
                val status = result?.trim()?.trim('"')
                if (status != null && status.startsWith("hidden:")) {
                    windowVisible = false
                    ensureWebViewAwake()
                    previewWebView.invalidate()
                    if (retryCount < MAX_RENDER_RETRIES) {
                        scheduleRenderRetry(forceReload = false)
                    }
                    return@evaluateJavascript
                }
                if (status == "ok" || status == "held" || status == "pending") {
                    retryCount = 0
                    previewWebView.invalidate()
                    previewWebView.postInvalidateOnAnimation()
                } else {
                    scheduleRenderRetry(forceReload = (status == "not_ready"))
                }
            }
        } catch (_: Throwable) {
            scheduleRenderRetry(forceReload = false)
        }
    }

    private fun scheduleRenderRetry(forceReload: Boolean) {
        if (destroyed || desiredTex.isEmpty()) return
        lastRenderedTex = null
        lastRenderedCursor = -1
        if (pendingTex == null) {
            pendingTex = desiredTex
            pendingCursor = desiredCursor
        }
        if (retryCount >= MAX_RENDER_RETRIES) {
            if (forceReload) {
                previewReady = false
                previewWebView.loadUrl(KatexWebViewHelper.PREVIEW_ENTRY)
            }
            return
        }
        retryCount++
        retryRunnable?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            retryRunnable = null
            if (destroyed || desiredTex.isEmpty()) return@Runnable
            renderInternal(desiredTex, desiredCursor, force = true, resetRetry = false)
        }
        retryRunnable = r
        handler.postDelayed(r, RENDER_RETRY_MS)
    }

    /**
     * 在懒加载的独立导出 WebView 中以恒定清晰字号渲染纯净 [rawTex] 并截成透明底高分辨率位图，
     * 后续由 [FormulaExporter] 统一完成裁边与白底合成。
     */
    fun captureAsync(
        rawTex: String,
        scale: Float,
        callback: (Bitmap?) -> Unit
    ): Boolean {
        if (destroyed) return false
        return exportCapturer.captureAsync(rawTex, scale, callback)
    }

    fun destroy() {
        destroyed = true
        hostShowing = false
        hostSyncRunnable = null
        pendingRenderRunnable = null
        retryRunnable = null
        handler.removeCallbacksAndMessages(null)
        exportCapturer.destroy()
        previewLayoutListener?.let {
            previewWebView.removeOnLayoutChangeListener(it)
            previewLayoutListener = null
        }
        try {
            previewWebView.removeJavascriptInterface(BRIDGE_NAME)
        } catch (_: Throwable) {
            // 已销毁
        }
        KatexWebViewHelper.destroyWebView(previewWebView)
    }
}
