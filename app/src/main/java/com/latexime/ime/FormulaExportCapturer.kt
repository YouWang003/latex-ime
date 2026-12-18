package com.latexime.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import kotlin.math.min
import kotlin.math.sqrt
import org.json.JSONObject

/**
 * 独立公式导图捕获器：
 * - 按需懒加载专用导出 WebView（`?export=1`，软件层绘制），彻底避免光标覆盖层与占位框穿帮；
 * - 放大前先对纯净导出 WebView 抓一张基准兜底图，放大后轮询截屏并限幅等比输出；
 * - 渲染进程崩溃时彻底销毁并置空旧实例，确保下次导图重新挂载全新 WebView。
 */
internal class FormulaExportCapturer(
    private val context: Context,
    private val exportHost: ViewGroup,
    private val handler: Handler
) {

    internal data class ExportSizing(
        val targetW: Int,
        val targetH: Int,
        val adjustedFontPx: Float
    )

    private data class PendingExport(
        val rawTex: String,
        val scale: Float,
        val callback: (Bitmap?) -> Unit
    )

    companion object {
        internal const val MAX_EXPORT_EDGE = 4096
        internal const val MAX_EXPORT_PIXELS = 6_000_000L

        private const val MAX_CAPTURE_ATTEMPTS = 4
        private const val CAPTURE_FIRST_DELAY_MS = 380L
        private const val CAPTURE_RETRY_MS = 260L
        private const val EXPORT_MEASURE_DELAY_MS = 140L
        private const val EXPORT_READY_TIMEOUT_MS = 4000L

        private val MEASURE_W_REGEX = Regex(""""w"\s*:\s*(-?[0-9]+(?:\.[0-9]+)?)""")
        private val MEASURE_H_REGEX = Regex(""""h"\s*:\s*(-?[0-9]+(?:\.[0-9]+)?)""")

        internal fun parseMeasureJson(raw: String?): Pair<Float, Float>? {
            if (raw.isNullOrBlank() || raw == "null") return null
            val trimmed = raw.trim()
            val cleaned = if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length >= 2) {
                trimmed.substring(1, trimmed.length - 1).replace("\\\"", "\"")
            } else {
                trimmed
            }
            if (cleaned.isBlank() || !cleaned.startsWith("{")) return null
            val w = MEASURE_W_REGEX.find(cleaned)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: return null
            val h = MEASURE_H_REGEX.find(cleaned)?.groupValues?.getOrNull(1)?.toFloatOrNull() ?: return null
            return if (w > 0f && h > 0f) w to h else null
        }

        internal fun computeExportSizing(
            rawJsResult: String?,
            baseW: Int,
            baseH: Int,
            exportFontPx: Float,
            density: Float
        ): ExportSizing {
            val safeDensity = density.coerceAtLeast(1f)
            val minW = (160f * safeDensity).toInt().coerceAtLeast(200)
            val minH = (64f * safeDensity).toInt().coerceAtLeast(120)

            var desiredW = baseW.coerceAtLeast(minW)
            var desiredH = baseH.coerceAtLeast(minH)

            val parsed = parseMeasureJson(rawJsResult)
            if (parsed != null) {
                val (cw, ch) = parsed
                desiredW = (cw * safeDensity).toInt().coerceAtLeast(minW)
                desiredH = (ch * safeDensity).toInt().coerceAtLeast(minH)
            }

            // 等比限幅：超宽或超大时按同一比例同步缩小宽高与字号，严禁非等比压缩
            var ratio = 1.0
            if (desiredW > MAX_EXPORT_EDGE) {
                ratio = min(ratio, MAX_EXPORT_EDGE.toDouble() / desiredW.toDouble())
            }
            if (desiredH > MAX_EXPORT_EDGE) {
                ratio = min(ratio, MAX_EXPORT_EDGE.toDouble() / desiredH.toDouble())
            }
            val pixels = (desiredW * ratio) * (desiredH * ratio)
            if (pixels > MAX_EXPORT_PIXELS) {
                ratio *= sqrt(MAX_EXPORT_PIXELS.toDouble() / pixels)
            }

            val finalW = (desiredW * ratio).toInt().coerceIn(minW, MAX_EXPORT_EDGE)
            val finalH = (desiredH * ratio).toInt().coerceIn(minH, MAX_EXPORT_EDGE)
            val finalFont = (exportFontPx * ratio.toFloat()).coerceIn(20f, exportFontPx)
            return ExportSizing(finalW, finalH, finalFont)
        }
    }

    private var exportWebView: WebView? = null
    private var exportReady = false
    private var isCapturing = false
    private var destroyed = false
    private var displayMode = true

    private var pendingExport: PendingExport? = null
    private var activeCallback: ((Bitmap?) -> Unit)? = null
    private var activeFallbackBitmap: Bitmap? = null
    private var exportReadyTimeoutRunnable: Runnable? = null
    private var captureRunnable: Runnable? = null

    val isBusy: Boolean
        get() = isCapturing

    fun setDisplayMode(enabled: Boolean) {
        if (displayMode == enabled) return
        displayMode = enabled
        val wv = exportWebView
        if (exportReady && wv != null) {
            KatexWebViewHelper.applyDisplayMode(wv, enabled)
        }
    }

    fun captureAsync(
        rawTex: String,
        scale: Float,
        callback: (Bitmap?) -> Unit
    ): Boolean {
        if (destroyed || isCapturing) return false
        if (rawTex.isBlank()) {
            callback(null)
            return true
        }
        isCapturing = true
        val exportWv = ensureExportWebView()
        if (!exportReady) {
            pendingExport = PendingExport(rawTex, scale, callback)
            scheduleReadyTimeout()
            return true
        }
        captureInternal(exportWv, rawTex, scale, callback)
        return true
    }

    fun destroy() {
        destroyed = true
        cancelScheduledRunnables()
        failActiveCapture()
        exportReady = false
        exportWebView?.let { KatexWebViewHelper.destroyWebView(it) }
        exportWebView = null
    }

    private fun ensureExportWebView(): WebView {
        exportWebView?.let { return it }
        val wv = WebView(context)
        KatexWebViewHelper.configureWebView(wv, useSoftwareLayer = true)
        wv.isFocusable = false
        wv.isFocusableInTouchMode = false
        wv.isClickable = false
        wv.alpha = 0.01f
        wv.visibility = View.INVISIBLE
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
                if (destroyed || view !== exportWebView || !url.startsWith("https://${KatexWebViewHelper.HOST}/")) {
                    return
                }
                KatexWebViewHelper.verifyWebViewReady(
                    wv = view,
                    handler = handler,
                    isDestroyed = { destroyed || view !== exportWebView }
                ) {
                    markExportReady(view)
                }
            }

            override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail
            ): Boolean {
                if (view !== exportWebView) {
                    KatexWebViewHelper.destroyWebView(view)
                    return true
                }
                cancelScheduledRunnables()
                exportReady = false
                exportWebView = null
                KatexWebViewHelper.destroyWebView(view)
                failActiveCapture()
                return true
            }
        }
        exportHost.addView(
            wv,
            0,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        exportWebView = wv
        wv.loadUrl(KatexWebViewHelper.EXPORT_ENTRY)
        return wv
    }

    private fun scheduleReadyTimeout() {
        exportReadyTimeoutRunnable?.let { handler.removeCallbacks(it) }
        val timeout = Runnable {
            exportReadyTimeoutRunnable = null
            if (destroyed) return@Runnable
            failActiveCapture()
        }
        exportReadyTimeoutRunnable = timeout
        handler.postDelayed(timeout, EXPORT_READY_TIMEOUT_MS)
    }

    private fun markExportReady(wv: WebView) {
        if (destroyed || wv !== exportWebView) return
        exportReady = true
        exportReadyTimeoutRunnable?.let { handler.removeCallbacks(it) }
        exportReadyTimeoutRunnable = null
        KatexWebViewHelper.applyThemeColors(
            wv,
            KatexWebViewHelper.EXPORT_INK_COLOR,
            KatexWebViewHelper.LIGHT_CARET_COLOR,
            isDark = false
        )
        KatexWebViewHelper.applyDisplayMode(wv, displayMode)
        val pending = pendingExport ?: return
        pendingExport = null
        captureInternal(wv, pending.rawTex, pending.scale, pending.callback)
    }

    private fun captureInternal(
        exportWv: WebView,
        rawTex: String,
        scale: Float,
        callback: (Bitmap?) -> Unit
    ) {
        activeCallback = callback
        if (destroyed || exportWv !== exportWebView) {
            failActiveCapture()
            return
        }
        val baseW = exportWv.width.takeIf { it > 0 } ?: exportHost.width
        val baseH = exportWv.height.takeIf { it > 0 } ?: exportHost.height
        if (baseW <= 0 || baseH <= 0) {
            failActiveCapture()
            return
        }

        // 恒定导出字号：与公式长短解耦，确保单字符 "e" 与长公式中的字符大小一致
        val exportFontPx = (24f + scale * 7f).coerceIn(32f, 78f)
        val rawQuoted = JSONObject.quote(rawTex)

        exportWv.visibility = View.VISIBLE
        exportWv.alpha = 0.01f
        KatexWebViewHelper.applyThemeColors(
            exportWv,
            KatexWebViewHelper.EXPORT_INK_COLOR,
            KatexWebViewHelper.LIGHT_CARET_COLOR,
            isDark = false
        )
        KatexWebViewHelper.applyDisplayMode(exportWv, displayMode)
        KatexWebViewHelper.eval(
            exportWv,
            "(function(){try{" +
                "window.setExportMode && window.setExportMode(true);" +
                "window.setExportFontSize && window.setExportFontSize($exportFontPx);" +
                "window.render && window.render($rawQuoted, $rawQuoted);" +
                "}catch(e){}})()"
        )

        val measureTask = Runnable {
            captureRunnable = null
            if (destroyed || exportWv !== exportWebView) {
                failActiveCapture()
                return@Runnable
            }
            val density = context.resources.displayMetrics.density
            try {
                exportWv.evaluateJavascript(
                    "(function(){return window.__measureExportBox ? window.__measureExportBox() : '';})()"
                ) { rawJson ->
                    if (destroyed || exportWv !== exportWebView) {
                        failActiveCapture()
                        return@evaluateJavascript
                    }
                    val sizing = computeExportSizing(rawJson, baseW, baseH, exportFontPx, density)
                    if (sizing.adjustedFontPx < exportFontPx - 0.5f) {
                        KatexWebViewHelper.eval(
                            exportWv,
                            "(function(){try{window.setExportFontSize && window.setExportFontSize(${sizing.adjustedFontPx});}catch(e){}})()"
                        )
                    }
                    // 放大前先对纯净导出 WebView 抓基准兜底图，避免放大失败时从带光标的预览 WebView 截屏穿帮
                    val pureFallback = captureNonUniformBitmap(exportWv, exportWv.width, exportWv.height)
                    beginEnlargeAndCapture(
                        view = exportWv,
                        targetW = sizing.targetW,
                        targetH = sizing.targetH,
                        pureFallback = pureFallback
                    )
                }
            } catch (_: Throwable) {
                val pureFallback = captureNonUniformBitmap(exportWv, exportWv.width, exportWv.height)
                beginEnlargeAndCapture(
                    view = exportWv,
                    targetW = baseW,
                    targetH = baseH,
                    pureFallback = pureFallback
                )
            }
        }
        captureRunnable = measureTask
        handler.postDelayed(measureTask, EXPORT_MEASURE_DELAY_MS)
    }

    private fun beginEnlargeAndCapture(
        view: WebView,
        targetW: Int,
        targetH: Int,
        pureFallback: Bitmap?
    ) {
        if (destroyed || view !== exportWebView) {
            recycleSafely(pureFallback)
            failActiveCapture()
            return
        }
        if (activeFallbackBitmap !== pureFallback) {
            recycleSafely(activeFallbackBitmap)
        }
        activeFallbackBitmap = pureFallback
        val oldLp = view.layoutParams
        var restored = false

        fun restoreViewLayout() {
            if (restored) return
            restored = true
            isCapturing = false
            if (!destroyed && view === exportWebView) {
                view.layoutParams = oldLp
                view.visibility = View.INVISIBLE
                view.requestLayout()
            }
        }

        fun finishWith(result: Bitmap?) {
            val cb = activeCallback
            activeCallback = null
            cb?.invoke(result)
        }

        fun emitFallback() {
            val rawFallback = activeFallbackBitmap
            activeFallbackBitmap = null
            restoreViewLayout()
            if (destroyed || rawFallback == null || rawFallback.isRecycled) {
                recycleSafely(rawFallback)
                finishWith(null)
                return
            }
            // 等比缩放纯净兜底图，严禁单独拉伸某一轴
            val ratio = min(
                targetW.toFloat() / rawFallback.width.coerceAtLeast(1),
                targetH.toFloat() / rawFallback.height.coerceAtLeast(1)
            ).coerceIn(0.5f, 3.0f)
            val outW = (rawFallback.width * ratio).toInt().coerceAtLeast(1)
            val outH = (rawFallback.height * ratio).toInt().coerceAtLeast(1)
            val result = if (outW == rawFallback.width && outH == rawFallback.height) {
                rawFallback
            } else {
                val scaled = try {
                    Bitmap.createScaledBitmap(rawFallback, outW, outH, true)
                } catch (_: Throwable) {
                    null
                }
                if (scaled !== rawFallback) {
                    recycleSafely(rawFallback)
                }
                scaled
            }
            finishWith(result)
        }

        view.layoutParams = cloneLp(oldLp, targetW, targetH)
        view.requestLayout()

        fun attempt(index: Int) {
            captureRunnable = null
            if (restored) {
                recycleActiveFallback()
                return
            }
            if (destroyed || view !== exportWebView) {
                recycleActiveFallback()
                restoreViewLayout()
                finishWith(null)
                return
            }
            KatexWebViewHelper.eval(view, "(function(){try{window.__refit && window.__refit();}catch(e){}})()")
            view.invalidate()
            val bmp = drawExportBitmap(view, targetW, targetH)
            if (bmp != null && !isUniform(bmp)) {
                recycleActiveFallback()
                restoreViewLayout()
                finishWith(bmp)
                return
            }
            recycleSafely(bmp)
            if (index + 1 >= MAX_CAPTURE_ATTEMPTS) {
                emitFallback()
                return
            }
            val next = Runnable { attempt(index + 1) }
            captureRunnable = next
            handler.postDelayed(next, CAPTURE_RETRY_MS)
        }

        val first = Runnable { attempt(0) }
        captureRunnable = first
        handler.postDelayed(first, CAPTURE_FIRST_DELAY_MS)
    }

    private fun failActiveCapture() {
        val pending = pendingExport
        pendingExport = null
        val cb = activeCallback
        activeCallback = null
        recycleActiveFallback()
        isCapturing = false
        pending?.callback?.invoke(null)
        if (cb != null && cb !== pending?.callback) {
            cb.invoke(null)
        }
    }

    private fun recycleActiveFallback() {
        recycleSafely(activeFallbackBitmap)
        activeFallbackBitmap = null
    }

    private fun cancelScheduledRunnables() {
        exportReadyTimeoutRunnable?.let { handler.removeCallbacks(it) }
        exportReadyTimeoutRunnable = null
        captureRunnable?.let { handler.removeCallbacks(it) }
        captureRunnable = null
    }

    private fun captureNonUniformBitmap(view: WebView, w: Int, h: Int): Bitmap? {
        if (w <= 0 || h <= 0) return null
        val bmp = drawExportBitmap(view, w, h) ?: return null
        if (!isUniform(bmp)) return bmp
        recycleSafely(bmp)
        return null
    }

    private fun drawExportBitmap(view: WebView, w: Int, h: Int): Bitmap? {
        if (w <= 0 || h <= 0) return null
        var rawLayer: Bitmap? = null
        return try {
            rawLayer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val rawCanvas = Canvas(rawLayer)
            view.draw(rawCanvas)
            val out = rawLayer
            rawLayer = null
            out
        } catch (_: Throwable) {
            null
        } finally {
            recycleSafely(rawLayer)
        }
    }

    private fun isUniform(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return true

        val rowBuf = IntArray(w)
        val stepX = (w / 32).coerceAtLeast(1)
        val stepY = (h / 32).coerceAtLeast(1)
        var y = 0
        while (y < h) {
            bmp.getPixels(rowBuf, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                if (isContentPixel(rowBuf[x])) return false
                x += stepX
            }
            y += stepY
        }

        val midY = h / 2
        bmp.getPixels(rowBuf, 0, w, 0, midY, w, 1)
        var x = 0
        while (x < w) {
            if (isContentPixel(rowBuf[x])) return false
            x += 4
        }

        val midX = w / 2
        val colBuf = IntArray(h)
        bmp.getPixels(colBuf, 0, 1, midX, 0, 1, h)
        y = 0
        while (y < h) {
            if (isContentPixel(colBuf[y])) return false
            y += 4
        }
        return true
    }

    private fun isContentPixel(px: Int): Boolean {
        val alpha = (px ushr 24) and 0xFF
        return alpha > 8
    }

    private fun cloneLp(lp: ViewGroup.LayoutParams?, w: Int, h: Int): ViewGroup.LayoutParams =
        when (lp) {
            is FrameLayout.LayoutParams ->
                FrameLayout.LayoutParams(w, h).also { it.gravity = lp.gravity }
            is LinearLayout.LayoutParams ->
                LinearLayout.LayoutParams(w, h).also {
                    it.weight = lp.weight
                    it.gravity = lp.gravity
                }
            is ViewGroup.MarginLayoutParams ->
                ViewGroup.MarginLayoutParams(w, h)
            else -> ViewGroup.LayoutParams(w, h)
        }

    private fun recycleSafely(bmp: Bitmap?) {
        if (bmp != null && !bmp.isRecycled) {
            bmp.recycle()
        }
    }
}
