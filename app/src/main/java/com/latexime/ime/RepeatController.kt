package com.latexime.ime

import android.annotation.SuppressLint
import android.os.Handler
import android.view.MotionEvent
import android.view.View

/**
 * 长按连发控制器，供退格与光标移动键复用。
 *
 * 关键保护：
 * - [repeatActive] 标志必须在 `action()` 执行前与执行后各核对一次，避免在 `action()`
 *   内部已经停止连发后，外层仍把任务重新 `postDelayed` 续上导致失控。
 * - 当 `action()` 返回 false 或触发次数达到 [MAX_REPEAT] 时立即终止连发。
 */
class RepeatController(private val handler: Handler) {

    companion object {
        const val MAX_REPEAT = 240
        private const val INITIAL_DELAY_MS = 260L
        private const val STEP_START_MS = 220L
        private const val STEP_MIN_MS = 42L
        private const val DECAY = 0.80f
    }

    private var repeatRunnable: Runnable? = null
    private var repeatActive = false
    private var repeatCount = 0

    @SuppressLint("ClickableViewAccessibility")
    fun attach(view: View, onHaptic: () -> Unit, action: () -> Boolean) {
        view.setOnClickListener {
            onHaptic()
            action()
        }
        view.setOnLongClickListener {
            onHaptic()
            if (action()) {
                start(action)
            }
            true
        }
        view.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP ||
                event.actionMasked == MotionEvent.ACTION_CANCEL
            ) {
                stop()
            }
            false
        }
    }

    fun start(action: () -> Boolean) {
        stop()
        repeatActive = true
        repeatCount = 0
        var delay = STEP_START_MS
        val runnable = object : Runnable {
            override fun run() {
                if (!repeatActive) return
                repeatCount++
                val shouldContinue = action()
                if (!repeatActive || !shouldContinue || repeatCount >= MAX_REPEAT) {
                    stop()
                    return
                }
                delay = (delay * DECAY).toLong().coerceAtLeast(STEP_MIN_MS)
                handler.postDelayed(this, delay)
            }
        }
        repeatRunnable = runnable
        handler.postDelayed(runnable, INITIAL_DELAY_MS)
    }

    fun stop() {
        repeatActive = false
        repeatRunnable?.let { handler.removeCallbacks(it) }
        repeatRunnable = null
    }
}
