package com.latexime.ime

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/**
 * 轻量多语言包装器：无第三方依赖，仅通过 Configuration 覆盖本地化资源。
 */
internal object LocaleHelper {

    fun systemLocale(): Locale {
        val locales = Resources.getSystem().configuration.locales
        return if (!locales.isEmpty) locales[0] else Locale.getDefault()
    }

    fun resolveLocale(language: Prefs.AppLanguage, sysLocale: Locale = systemLocale()): Locale {
        return when (language) {
            Prefs.AppLanguage.ZH -> Locale.SIMPLIFIED_CHINESE
            Prefs.AppLanguage.EN -> Locale.ENGLISH
            Prefs.AppLanguage.SYSTEM -> {
                if (sysLocale.language.equals("zh", ignoreCase = true)) {
                    Locale.SIMPLIFIED_CHINESE
                } else {
                    Locale.ENGLISH
                }
            }
        }
    }

    fun isEnglish(language: Prefs.AppLanguage, sysLocale: Locale = systemLocale()): Boolean =
        !resolveLocale(language, sysLocale).language.equals("zh", ignoreCase = true)

    fun isEnglish(context: Context): Boolean =
        !context.resources.configuration.locales[0].language.equals("zh", ignoreCase = true)

    fun wrapContext(base: Context): Context {
        val target = resolveLocale(Prefs.appLanguage(base))
        val config = Configuration(base.resources.configuration)
        config.setLocale(target)
        return base.createConfigurationContext(config)
    }
}
