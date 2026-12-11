package com.latexime.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import kotlin.math.hypot

/**
 * 源码提示行控制器：负责渲染带光标/括号高亮的等宽源码，处理点击定位与光标行滚动跟随。
 */
class HintBarController(
    private var context: Context,
    private val hintText: TextView,
    private val hintScroll: MaxHeightScrollView
) {

    private var pendingCursorIdx: Int = 0

    private val scrollRunnable = Runnable {
        val layout = hintText.layout ?: return@Runnable
        val textLen = hintText.text.length
        if (textLen <= 0) return@Runnable
        val safeOffset = pendingCursorIdx.coerceIn(0, textLen - 1)
        val line = layout.getLineForOffset(safeOffset)
        val lineTop = layout.getLineTop(line) + hintText.paddingTop
        val lineBottom = layout.getLineBottom(line) + hintText.paddingTop
        val curY = hintScroll.scrollY
        val viewH = hintScroll.height
        if (viewH <= 0) return@Runnable
        when {
            lineTop < curY -> hintScroll.scrollTo(0, lineTop)
            lineBottom > curY + viewH -> hintScroll.scrollTo(0, lineBottom - viewH)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun bindCursorTouch(
        buffer: LatexBuffer,
        onHaptic: () -> Unit,
        onCursorChanged: () -> Unit,
        onCompletionDismissed: () -> Unit
    ) {
        hintText.isClickable = true
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        var downX = 0f
        var downY = 0f

        hintText.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                }
                MotionEvent.ACTION_UP -> {
                    if (buffer.isEmpty) return@setOnTouchListener false
                    val dist = hypot(event.x - downX, event.y - downY)
                    if (dist <= touchSlop) {
                        val layout = (v as? TextView)?.layout ?: return@setOnTouchListener false
                        val x = (event.x - v.totalPaddingLeft).coerceAtLeast(0f)
                        val y = (event.y - v.totalPaddingTop).coerceAtLeast(0f).toInt()
                        val line = layout.getLineForVertical(y)
                        val offset = layout.getOffsetForHorizontal(line, x)
                        val markerLen = LatexBuffer.CURSOR_MARKER.length
                        val targetCursor = if (offset > buffer.cursor) {
                            (offset - markerLen).coerceIn(0, buffer.length)
                        } else {
                            offset.coerceIn(0, buffer.length)
                        }
                        if (buffer.setCursor(targetCursor)) {
                            onHaptic()
                            onCursorChanged()
                        } else {
                            onCompletionDismissed()
                        }
                    }
                }
            }
            false
        }
    }

    fun update(buffer: LatexBuffer) {
        if (buffer.isEmpty) {
            hintScroll.removeCallbacks(scrollRunnable)
            hintText.text = context.getString(R.string.hint_empty)
            hintText.setTextColor(color(R.color.hint_text))
            hintScroll.scrollTo(0, 0)
            return
        }

        val marker = LatexBuffer.CURSOR_MARKER
        val markerLen = marker.length
        val display = buffer.displayText(marker)
        val cursorIdx = buffer.displayCursorIndex().coerceIn(0, display.length - 1)
        val spannable = SpannableString(display)

        spannable.setSpan(
            ForegroundColorSpan(color(R.color.hint_cursor)),
            cursorIdx,
            (cursorIdx + markerLen).coerceAtMost(display.length),
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        spannable.setSpan(
            StyleSpan(Typeface.BOLD),
            cursorIdx,
            (cursorIdx + markerLen).coerceAtMost(display.length),
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )

        buffer.matchingBracketPair()?.let { (openIdx, closeIdx) ->
            val mappedOpen = if (openIdx >= buffer.cursor) openIdx + markerLen else openIdx
            val mappedClose = if (closeIdx >= buffer.cursor) closeIdx + markerLen else closeIdx
            val bgColor = color(R.color.hint_cursor_bg)
            if (mappedOpen in 0 until display.length) {
                spannable.setSpan(
                    BackgroundColorSpan(bgColor),
                    mappedOpen,
                    mappedOpen + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            if (mappedClose in 0 until display.length) {
                spannable.setSpan(
                    BackgroundColorSpan(bgColor),
                    mappedClose,
                    mappedClose + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }

        hintText.text = spannable
        hintText.setTextColor(color(R.color.key_text))

        pendingCursorIdx = cursorIdx
        hintScroll.removeCallbacks(scrollRunnable)
        hintScroll.post(scrollRunnable)
    }

    fun clearCallbacks() {
        hintScroll.removeCallbacks(scrollRunnable)
    }

    fun updateLocale(localizedContext: Context) {
        context = localizedContext
    }

    private fun color(id: Int): Int = context.resources.getColor(id, context.theme)
}
