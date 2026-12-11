package com.latexime.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.util.TypedValue
import android.widget.TextView

/**
 * 支持右上角副字符角标的键盘按键（用于 Gboard 风格的长按提示渲染）。
 */
class KeyButtonView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : TextView(context, attrs, defStyleAttr) {

    var subLabel: String = ""
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var longInsert: String = ""

    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            8.5f,
            resources.displayMetrics
        )
        color = resources.getColor(R.color.key_text_sub, context.theme)
    }

    private val rightPadPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        4.5f,
        resources.displayMetrics
    )

    private val topPadPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        2.5f,
        resources.displayMetrics
    )

    init {
        if (attrs != null) {
            val ta = context.obtainStyledAttributes(attrs, R.styleable.KeyButtonView)
            subLabel = ta.getString(R.styleable.KeyButtonView_subLabel).orEmpty()
            longInsert = ta.getString(R.styleable.KeyButtonView_longInsert).orEmpty()
            ta.recycle()
        }
    }

    fun applySubLabelColor(color: Int) {
        if (subPaint.color != color) {
            subPaint.color = color
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (subLabel.isEmpty()) return
        val x = width - rightPadPx
        val y = topPadPx - subPaint.ascent()
        canvas.drawText(subLabel, x, y, subPaint)
    }
}
