package com.latexime.ime

import android.content.Context
import android.content.SharedPreferences

/** 轻量设置持久化（SharedPreferences），输入法与设置页共用。 */
object Prefs {

    enum class DelimiterMode(val id: Int) {
        INLINE(0),
        DISPLAY(1),
        RAW(2);

        fun next(): DelimiterMode = when (this) {
            INLINE -> DISPLAY
            DISPLAY -> RAW
            RAW -> INLINE
        }

        companion object {
            fun fromId(id: Int): DelimiterMode = entries.firstOrNull { it.id == id } ?: INLINE
        }
    }

    enum class AppLanguage(val tag: String) {
        SYSTEM("system"),
        ZH("zh"),
        EN("en");

        companion object {
            fun fromTag(tag: String?): AppLanguage =
                entries.firstOrNull { it.tag == tag } ?: SYSTEM
        }
    }

    private const val FILE = "latex_ime_prefs"

    const val KEY_WRAP_DOLLAR = "wrap_dollar"
    const val KEY_DELIMITER_MODE = "delimiter_mode"
    const val KEY_DISPLAY_PREVIEW = "display_preview"
    const val KEY_HAPTIC = "haptic"
    const val KEY_TRANSPARENT = "export_transparent"
    const val KEY_SCALE = "export_scale"
    const val KEY_KEEP_GALLERY_HISTORY = "keep_gallery_history"
    const val KEY_APP_LANGUAGE = "app_language"

    const val MIN_SCALE = 1.0f
    const val MAX_SCALE = 8.0f
    const val DEFAULT_SCALE = 4.0f

    private fun sp(ctx: Context): SharedPreferences =
        (ctx.applicationContext ?: ctx).getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** 输出定界符模式（支持行内 $...$、行间 $$...$$、纯源码），兼容旧版 wrap_dollar 开关迁移。 */
    fun delimiterMode(ctx: Context): DelimiterMode {
        val prefs = sp(ctx)
        if (prefs.contains(KEY_DELIMITER_MODE)) {
            return DelimiterMode.fromId(prefs.getInt(KEY_DELIMITER_MODE, DelimiterMode.INLINE.id))
        }
        val legacyWrap = prefs.getBoolean(KEY_WRAP_DOLLAR, true)
        return if (legacyWrap) DelimiterMode.INLINE else DelimiterMode.RAW
    }

    fun setDelimiterMode(ctx: Context, mode: DelimiterMode) {
        sp(ctx).edit()
            .putInt(KEY_DELIMITER_MODE, mode.id)
            .putBoolean(KEY_WRAP_DOLLAR, mode != DelimiterMode.RAW)
            .apply()
    }

    /** 兼容旧版开关语义：是否包裹 `$` 定界符。 */
    fun wrapDollar(ctx: Context): Boolean = delimiterMode(ctx) != DelimiterMode.RAW

    fun setWrapDollar(ctx: Context, value: Boolean) {
        setDelimiterMode(ctx, if (value) DelimiterMode.INLINE else DelimiterMode.RAW)
    }

    /** 预览区是否启用 KaTeX 行间样式（displayMode），开启后分式与积分上下限更舒展。 */
    fun displayModePreview(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_DISPLAY_PREVIEW, true)

    fun setDisplayModePreview(ctx: Context, value: Boolean) =
        sp(ctx).edit().putBoolean(KEY_DISPLAY_PREVIEW, value).apply()

    fun haptic(ctx: Context): Boolean = sp(ctx).getBoolean(KEY_HAPTIC, true)

    fun setHaptic(ctx: Context, value: Boolean) =
        sp(ctx).edit().putBoolean(KEY_HAPTIC, value).apply()

    /** 转图是否使用透明底（默认白底，便于聊天软件直接发送）。 */
    fun transparentBackground(ctx: Context): Boolean =
        sp(ctx).getBoolean(KEY_TRANSPARENT, false)

    fun setTransparentBackground(ctx: Context, value: Boolean) =
        sp(ctx).edit().putBoolean(KEY_TRANSPARENT, value).apply()

    /** 导图分辨率倍率（1.0x - 8.0x）。 */
    fun exportScale(ctx: Context): Float =
        sp(ctx).getFloat(KEY_SCALE, DEFAULT_SCALE).coerceIn(MIN_SCALE, MAX_SCALE)

    fun setExportScale(ctx: Context, value: Float) =
        sp(ctx).edit().putFloat(KEY_SCALE, value.coerceIn(MIN_SCALE, MAX_SCALE)).apply()

    /** 相册是否保留全部导出的公式图（默认关闭，仅保留最近若干张防止相册堆积）。 */
    fun keepGalleryHistory(ctx: Context): Boolean =
        sp(ctx).getBoolean(KEY_KEEP_GALLERY_HISTORY, false)

    fun setKeepGalleryHistory(ctx: Context, value: Boolean) =
        sp(ctx).edit().putBoolean(KEY_KEEP_GALLERY_HISTORY, value).apply()

    /** 应用与键盘界面语言偏好（跟随系统 / 简体中文 / English）。 */
    fun appLanguage(ctx: Context): AppLanguage =
        AppLanguage.fromTag(sp(ctx).getString(KEY_APP_LANGUAGE, AppLanguage.SYSTEM.tag))

    fun setAppLanguage(ctx: Context, language: AppLanguage) =
        sp(ctx).edit().putString(KEY_APP_LANGUAGE, language.tag).apply()
}
