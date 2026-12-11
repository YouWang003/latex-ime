package com.latexime.ime

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * 预览容器：捕获输入法窗口级可见性变化，通知渲染器在 Surface 重新挂载后强制同步最新帧。
 */
class PreviewContainerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var onWindowVisibilityChangedListener: ((Int) -> Unit)? = null

    override fun dispatchWindowVisibilityChanged(visibility: Int) {
        super.dispatchWindowVisibilityChanged(visibility)
        onWindowVisibilityChangedListener?.invoke(visibility)
    }
}
