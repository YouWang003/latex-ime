package com.latexime.ime

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.PopupWindow
import android.widget.TextView

/**
 * 按键按压放大气泡预览控制器，预计算尺寸并复用定位数组与 [TextView]。
 */
class KeyPopupController(private val context: Context) {

    companion object {
        private val TYPEFACE_MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private val dm = context.resources.displayMetrics
    private val minWidthPx: Int = dp(50f)
    private val heightPx: Int = dp(54f)
    private val gapPx: Int = dp(6f)
    private val elevationPx: Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 6f, dm)
    private val anchorLoc = IntArray(2)

    private var popup: PopupWindow? = null
    private var popupText: TextView? = null

    fun show(anchor: View, label: String) {
        if (anchor.windowToken == null || label.isEmpty()) return
        val tv = popupText ?: TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 24f
            typeface = TYPEFACE_MEDIUM
            includeFontPadding = false
            setBackgroundResource(R.drawable.bg_key_popup)
            setTextColor(color(R.color.key_text))
            elevation = elevationPx
            popupText = this
        }
        tv.text = label

        val popW = minWidthPx.coerceAtLeast(anchor.width + 12)
        val popH = heightPx

        val win = popup ?: PopupWindow(tv, popW, popH, false).apply {
            isTouchable = false
            isFocusable = false
            isClippingEnabled = false
            popup = this
        }
        win.width = popW
        win.height = popH

        anchor.getLocationInWindow(anchorLoc)
        val x = anchorLoc[0] + (anchor.width - popW) / 2
        val y = anchorLoc[1] - popH - gapPx

        try {
            if (win.isShowing) {
                win.update(x, y, popW, popH)
            } else {
                win.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
            }
        } catch (_: Throwable) {
            // 窗口未就绪或已销毁时忽略
        }
    }

    fun updateLabelIfShowing(label: String) {
        if (popup?.isShowing == true) {
            popupText?.text = label
        }
    }

    fun applyTheme() {
        popupText?.apply {
            setBackgroundResource(R.drawable.bg_key_popup)
            setTextColor(color(R.color.key_text))
        }
    }

    fun dismiss() {
        try {
            if (popup?.isShowing == true) {
                popup?.dismiss()
            }
        } catch (_: Throwable) {
            // 忽略窗口销毁期异常
        }
    }

    fun destroy() {
        dismiss()
        popup = null
        popupText = null
    }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, dm).toInt()

    private fun color(id: Int): Int = context.resources.getColor(id, context.theme)
}
