package com.latexime.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.SystemClock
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
        val requestId: Long,
        val deadlineUptimeMs: Long,
        val rawTex: String,
        val scale: Float,
        val callback: (Bitmap?) -> Unit
    )

    companion object {
        internal const val MAX_EXPORT_EDGE = 4096
        internal const val MAX_EXPORT_PIXELS = 6_000_000L

        private const val MAX_CAPTURE_ATTEMPTS = 4
        private const val CAPTURE_FIRST_DELAY_MS = 260L
        private const val CAPTURE_POST_REFIT_DELAY_MS = 80L
        private const val CAPTURE_RETRY_MS = 260L
        private const val EXPORT_MEASURE_DELAY_MS = 140L
        private const val EXPORT_READY_TIMEOUT_MS = 4000L
        private const val EXPORT_TOTAL_TIMEOUT_MS = 5000L

        internal fun computeRemainingTimeoutMs(
            deadlineUptimeMs: Long,
            nowUptimeMs: Long,
            maxDelayMs: Long = EXPORT_TOTAL_TIMEOUT_MS
        ): Long {
            val remaining = deadlineUptimeMs - nowUptimeMs
            if (remaining <= 0L) return 0L
            return min(remaining, maxDelayMs)
        }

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
    private var activeRestoreLayout: (() -> Unit)? = null
    private var activeFallbackBitmap: Bitmap? = null
    private var exportTimeoutRunnable: Runnable? = null
    private var captureRunnable: Runnable? = null
    private var nextRequestId: Long = 0L
    private var activeRequestId: Long = 0L

    val isBusy: Boolean
        get() = isCapturing

    private fun isRequestActive(requestId: Long, wv: WebView? = null): Boolean =
        !destroyed && isCapturing && activeRequestId == requestId &&
            (wv == null || wv === exportWebView)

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
        val requestId = ++nextRequestId
        activeRequestId = requestId
        val deadlineUptimeMs = SystemClock.uptimeMillis() + EXPORT_TOTAL_TIMEOUT_MS
        val exportWv = ensureExportWebView()
        if (!exportReady) {
            pendingExport = PendingExport(requestId, deadlineUptimeMs, rawTex, scale, callback)
            activeCallback = callback
            scheduleExportTimeout(requestId, deadlineUptimeMs, EXPORT_READY_TIMEOUT_MS)
            return true
        }
        captureInternal(exportWv, requestId, deadlineUptimeMs, rawTex, scale, callback)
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

    private fun scheduleExportTimeout(
        requestId: Long,
        deadlineUptimeMs: Long,
        maxDelayMs: Long = EXPORT_TOTAL_TIMEOUT_MS
    ): Boolean {
        exportTimeoutRunnable?.let { handler.removeCallbacks(it) }
        exportTimeoutRunnable = null
        val delayMs = computeRemainingTimeoutMs(deadlineUptimeMs, SystemClock.uptimeMillis(), maxDelayMs)
        if (delayMs <= 0L) {
            failActiveCapture(requestId)
            return false
        }
        val timeout = Runnable {
            if (!isRequestActive(requestId)) return@Runnable
            exportTimeoutRunnable = null
            failActiveCapture(requestId)
        }
        exportTimeoutRunnable = timeout
        handler.postDelayed(timeout, delayMs)
        return true
    }

    private fun markExportReady(wv: WebView) {
        if (destroyed || wv !== exportWebView) return
        exportReady = true
        exportTimeoutRunnable?.let { handler.removeCallbacks(it) }
        exportTimeoutRunnable = null
        KatexWebViewHelper.applyThemeColors(
            wv,
            KatexWebViewHelper.EXPORT_INK_COLOR,
            KatexWebViewHelper.LIGHT_CARET_COLOR,
            isDark = false
        )
        KatexWebViewHelper.applyDisplayMode(wv, displayMode)
        val pending = pendingExport ?: return
        pendingExport = null
        if (!isRequestActive(pending.requestId, wv)) return
        captureInternal(wv, pending.requestId, pending.deadlineUptimeMs, pending.rawTex, pending.scale, pending.callback)
    }

    private fun captureInternal(
        exportWv: WebView,
        requestId: Long,
        deadlineUptimeMs: Long,
        rawTex: String,
        scale: Float,
        callback: (Bitmap?) -> Unit
    ) {
        if (!isRequestActive(requestId, exportWv)) {
            return
        }
        activeCallback = callback
        if (!scheduleExportTimeout(requestId, deadlineUptimeMs)) {
            return
        }
        val baseW = exportWv.width.takeIf { it > 0 } ?: exportHost.width
        val baseH = exportWv.height.takeIf { it > 0 } ?: exportHost.height
        if (baseW <= 0 || baseH <= 0) {
            failActiveCapture(requestId)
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

        val measureTask = Runnable {
            if (!isRequestActive(requestId, exportWv)) return@Runnable
            captureRunnable = null
            val density = context.resources.displayMetrics.density
            try {
                exportWv.evaluateJavascript(
                    "(function(){return window.__measureExportBox ? window.__measureExportBox() : '';})()"
                ) { rawJson ->
                    if (!isRequestActive(requestId, exportWv)) return@evaluateJavascript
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
                        requestId = requestId,
                        view = exportWv,
                        targetW = sizing.targetW,
                        targetH = sizing.targetH,
                        pureFallback = pureFallback
                    )
                }
            } catch (_: Throwable) {
                if (!isRequestActive(requestId, exportWv)) return@Runnable
                val pureFallback = captureNonUniformBitmap(exportWv, exportWv.width, exportWv.height)
                beginEnlargeAndCapture(
                    requestId = requestId,
                    view = exportWv,
                    targetW = baseW,
                    targetH = baseH,
                    pureFallback = pureFallback
                )
            }
        }
        try {
            exportWv.evaluateJavascript(
                "(function(){try{" +
                    "window.setExportMode && window.setExportMode(true);" +
                    "window.setExportFontSize && window.setExportFontSize($exportFontPx);" +
                    "return window.render ? window.render($rawQuoted, $rawQuoted) : 'not_ready';" +
                    "}catch(e){return 'err';}})()"
            ) { rawStatus ->
                if (!isRequestActive(requestId, exportWv)) {
                    return@evaluateJavascript
                }
                if (rawStatus?.trim()?.trim('"') != "ok") {
                    failActiveCapture(requestId)
                    return@evaluateJavascript
                }
                captureRunnable = measureTask
                handler.postDelayed(measureTask, EXPORT_MEASURE_DELAY_MS)
            }
        } catch (_: Throwable) {
            failActiveCapture(requestId)
        }
    }

    private fun beginEnlargeAndCapture(
        requestId: Long,
        view: WebView,
        targetW: Int,
        targetH: Int,
        pureFallback: Bitmap?
    ) {
        if (!isRequestActive(requestId, view)) {
            recycleSafely(pureFallback)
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
            if (activeRequestId == requestId) {
                activeRestoreLayout = null
                cancelScheduledRunnables()
                isCapturing = false
            }
            if (!destroyed && view === exportWebView) {
                view.layoutParams = oldLp
                view.visibility = View.INVISIBLE
                view.requestLayout()
            }
        }
        activeRestoreLayout = ::restoreViewLayout

        fun finishWith(result: Bitmap?) {
            if (activeRequestId != requestId) {
                recycleSafely(result)
                return
            }
            activeRequestId = 0L
            val cb = activeCallback
            activeCallback = null
            cb?.invoke(result)
        }

        fun emitFallback() {
            if (!isRequestActive(requestId, view)) {
                restoreViewLayout()
                return
            }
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
            if (restored || !isRequestActive(requestId, view)) return
            captureRunnable = null
            fun scheduleRetryOrFallback() {
                if (restored || !isRequestActive(requestId, view)) return
                if (index + 1 >= MAX_CAPTURE_ATTEMPTS) {
                    emitFallback()
                    return
                }
                val next = Runnable { attempt(index + 1) }
                captureRunnable = next
                handler.postDelayed(next, CAPTURE_RETRY_MS)
            }
            try {
                view.evaluateJavascript(
                    "(function(){try{if(!window.__refit) return 'not_ready'; window.__refit(); return 'ok';}catch(e){return 'err';}})()"
                ) { refitRes ->
                    if (restored || !isRequestActive(requestId, view)) {
                        return@evaluateJavascript
                    }
                    if (refitRes?.trim()?.trim('"') != "ok") {
                        scheduleRetryOrFallback()
                        return@evaluateJavascript
                    }
                    view.invalidate()
                    val captureTask = Runnable {
                        if (restored || !isRequestActive(requestId, view)) return@Runnable
                        captureRunnable = null
                        val bmp = drawExportBitmap(view, targetW, targetH)
                        if (bmp != null && !isUniform(bmp)) {
                            recycleActiveFallback()
                            restoreViewLayout()
                            finishWith(bmp)
                            return@Runnable
                        }
                        recycleSafely(bmp)
                        scheduleRetryOrFallback()
                    }
                    captureRunnable = captureTask
                    handler.postDelayed(captureTask, CAPTURE_POST_REFIT_DELAY_MS)
                }
            } catch (_: Throwable) {
                scheduleRetryOrFallback()
            }
        }

        val first = Runnable { attempt(0) }
        captureRunnable = first
        handler.postDelayed(first, CAPTURE_FIRST_DELAY_MS)
    }

    private fun failActiveCapture(expectedRequestId: Long? = null) {
        if (expectedRequestId != null && activeRequestId != expectedRequestId) return
        val restore = activeRestoreLayout
        activeRestoreLayout = null
        val pending = pendingExport
        pendingExport = null
        val cb = activeCallback
        activeCallback = null
        cancelScheduledRunnables()
        recycleActiveFallback()
        restore?.invoke()
        if (restore == null && !destroyed) {
            exportWebView?.visibility = View.INVISIBLE
        }
        activeRequestId = 0L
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
        exportTimeoutRunnable?.let { handler.removeCallbacks(it) }
        exportTimeoutRunnable = null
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
