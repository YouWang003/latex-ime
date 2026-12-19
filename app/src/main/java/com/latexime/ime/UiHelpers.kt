package com.latexime.ime

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Outline
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.view.ViewOutlineProvider

/**
 * UI 层共用的无状态字体、圆角裁剪与版本信息读取工具。
 */
internal object UiHelpers {

    val TYPEFACE_MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val TYPEFACE_NORMAL: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

    fun applyRoundedOutline(view: View, radiusDp: Float) {
        val radiusPx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            radiusDp,
            view.resources.displayMetrics
        )
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, radiusPx)
            }
        }
        view.clipToOutline = true
    }

    fun resolveVersionName(context: Context): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.versionName ?: "1.0"
        } catch (_: Throwable) {
            "1.0"
        }
    }
}
