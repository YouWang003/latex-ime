package com.latexime.ime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * 公式图片导出器：
 * 1. 通过懒加载独立导出 WebView 异步渲染纯净公式（绝无光标穿帮）；
 * 2. 在后台线程按行扫描真实非透明墨迹包围盒（避免整图像素数组堆内存峰值），
 *    四周统一叠加 20dp 安全留白，并对短公式/单字符执行最小宽度保底与居中绘制；
 * 3. 白底导出时在最终画布上一次性铺满纯白并关闭 Alpha 通道（`setHasAlpha(false)`），
 *    彻底杜绝在暗黑模式下隐身。
 */
class FormulaExporter {

    enum class ExportAction {
        CLIPBOARD,
        SHARE
    }

    enum class Result {
        COPIED,
        SHARED,
        BUSY,
        FAILED,
        NO_SHARE_TARGET
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isShutdown = AtomicBoolean(false)
    private val exportInFlight = AtomicBoolean(false)

    fun export(
        context: Context,
        renderer: FormulaRenderer,
        rawTex: String,
        scale: Float,
        whiteBackground: Boolean,
        action: ExportAction,
        onComplete: (Result) -> Unit
    ) {
        if (isShutdown.get()) {
            onComplete(Result.FAILED)
            return
        }
        if (!exportInFlight.compareAndSet(false, true)) {
            onComplete(Result.BUSY)
            return
        }
        fun finish(result: Result) {
            exportInFlight.set(false)
            onComplete(result)
        }
        val appCtx = context.applicationContext
        val density = appCtx.resources.displayMetrics.density.coerceAtLeast(1f)
        val keepGallery = Prefs.keepGalleryHistory(appCtx)

        val accepted = renderer.captureAsync(rawTex, scale) { rawBitmap ->
            if (isShutdown.get()) {
                exportInFlight.set(false)
                if (rawBitmap != null && !rawBitmap.isRecycled) {
                    rawBitmap.recycle()
                }
                return@captureAsync
            }
            if (rawBitmap == null) {
                finish(Result.FAILED)
                return@captureAsync
            }
            try {
                executor.execute {
                    if (isShutdown.get()) {
                        exportInFlight.set(false)
                        if (!rawBitmap.isRecycled) rawBitmap.recycle()
                        return@execute
                    }
                    var trimmed: Bitmap? = null
                    val uri: Uri? = try {
                        trimmed = trimAndPadBitmap(rawBitmap, whiteBackground, density)
                        if (trimmed != null) {
                            FormulaImageStore.publish(appCtx, trimmed, keepGallery)
                        } else {
                            null
                        }
                    } catch (_: Throwable) {
                        null
                    } finally {
                        if (trimmed != null && trimmed !== rawBitmap && !trimmed.isRecycled) {
                            trimmed.recycle()
                        }
                        if (!rawBitmap.isRecycled) {
                            rawBitmap.recycle()
                        }
                    }

                    if (isShutdown.get()) {
                        exportInFlight.set(false)
                        return@execute
                    }
                    mainHandler.post {
                        if (isShutdown.get()) {
                            exportInFlight.set(false)
                            return@post
                        }
                        if (uri == null) {
                            finish(Result.FAILED)
                            return@post
                        }
                        val result = when (action) {
                            ExportAction.CLIPBOARD -> copyToClipboard(appCtx, uri)
                            ExportAction.SHARE -> shareImage(appCtx, uri)
                        }
                        finish(result)
                    }
                }
            } catch (_: RejectedExecutionException) {
                exportInFlight.set(false)
                if (!rawBitmap.isRecycled) rawBitmap.recycle()
            }
        }
        if (!accepted) {
            finish(Result.BUSY)
        }
    }

    private fun copyToClipboard(context: Context, uri: Uri): Result {
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newUri(context.contentResolver, "LaTeX Formula", uri))
            Result.COPIED
        } catch (_: Throwable) {
            Result.FAILED
        }
    }

    private fun shareImage(context: Context, uri: Uri): Result {
        return try {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("LaTeX Formula", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(
                sendIntent,
                LocaleHelper.wrapContext(context).getString(R.string.btn_share)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            Result.SHARED
        } catch (_: Throwable) {
            Result.NO_SHARE_TARGET
        }
    }

    /**
     * 按行扫描透明层墨迹包围盒、叠加 20dp 安全内边距，并为单字符/短公式设置最小画布保底与居中绘制，
     * 同时在最终小尺寸画布上完成白底合成。
     */
    private fun trimAndPadBitmap(src: Bitmap, whiteBackground: Boolean, density: Float): Bitmap? {
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return null

        val rowPixels = IntArray(w)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h) {
            src.getPixels(rowPixels, 0, w, 0, y, w, 1)
            var rowLeft = -1
            for (x in 0 until w) {
                if (((rowPixels[x] ushr 24) and 0xFF) > 8) {
                    rowLeft = x
                    break
                }
            }
            if (rowLeft >= 0) {
                if (rowLeft < minX) minX = rowLeft
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                var rowRight = rowLeft
                for (x in (w - 1) downTo rowLeft) {
                    if (((rowPixels[x] ushr 24) and 0xFF) > 8) {
                        rowRight = x
                        break
                    }
                }
                if (rowRight > maxX) maxX = rowRight
            }
        }

        if (maxX < minX || maxY < minY) {
            return null
        }

        val padPx = (20f * density).toInt().coerceIn(32, 80)
        val contentW = maxX - minX + 1
        val contentH = maxY - minY + 1

        // 对单字符或短公式提供最小宽度与高度保底并居中绘制，避免聊天软件将窄图拉满半屏
        val minOutW = (160f * density).toInt()
        val minOutH = (64f * density).toInt()
        val outW = max(contentW + padPx * 2, minOutW)
        val outH = max(contentH + padPx * 2, minOutH)
        val dstLeft = (outW - contentW) / 2
        val dstTop = (outH - contentH) / 2

        return try {
            val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            if (whiteBackground) {
                canvas.drawColor(Color.WHITE)
            }
            val srcRect = Rect(minX, minY, maxX + 1, maxY + 1)
            val dstRect = Rect(dstLeft, dstTop, dstLeft + contentW, dstTop + contentH)
            canvas.drawBitmap(src, srcRect, dstRect, null)
            if (whiteBackground) {
                out.setHasAlpha(false)
            }
            out
        } catch (_: Throwable) {
            null
        }
    }

    fun shutdown() {
        isShutdown.set(true)
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
    }
}
