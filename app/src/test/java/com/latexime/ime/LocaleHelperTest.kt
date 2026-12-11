package com.latexime.ime

import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class LocaleHelperTest {

    @Test
    fun appLanguageFromTagHandlesKnownAndFallbackValues() {
        assertEquals(Prefs.AppLanguage.SYSTEM, Prefs.AppLanguage.fromTag(null))
        assertEquals(Prefs.AppLanguage.SYSTEM, Prefs.AppLanguage.fromTag(""))
        assertEquals(Prefs.AppLanguage.SYSTEM, Prefs.AppLanguage.fromTag("fr"))
        assertEquals(Prefs.AppLanguage.SYSTEM, Prefs.AppLanguage.fromTag("system"))
        assertEquals(Prefs.AppLanguage.ZH, Prefs.AppLanguage.fromTag("zh"))
        assertEquals(Prefs.AppLanguage.EN, Prefs.AppLanguage.fromTag("en"))
    }

    @Test
    fun resolveLocaleRespectsExplicitAndSystemPreferences() {
        assertEquals(
            Locale.SIMPLIFIED_CHINESE,
            LocaleHelper.resolveLocale(Prefs.AppLanguage.SYSTEM, Locale.SIMPLIFIED_CHINESE)
        )
        assertEquals(
            Locale.SIMPLIFIED_CHINESE,
            LocaleHelper.resolveLocale(Prefs.AppLanguage.SYSTEM, Locale.TRADITIONAL_CHINESE)
        )
        assertEquals(
            Locale.ENGLISH,
            LocaleHelper.resolveLocale(Prefs.AppLanguage.SYSTEM, Locale.US)
        )
        assertEquals(
            Locale.ENGLISH,
            LocaleHelper.resolveLocale(Prefs.AppLanguage.SYSTEM, Locale.JAPAN)
        )
        assertEquals(
            Locale.SIMPLIFIED_CHINESE,
            LocaleHelper.resolveLocale(Prefs.AppLanguage.ZH, Locale.US)
        )
        assertEquals(
            Locale.ENGLISH,
            LocaleHelper.resolveLocale(Prefs.AppLanguage.EN, Locale.SIMPLIFIED_CHINESE)
        )

        assertFalse(LocaleHelper.isEnglish(Prefs.AppLanguage.ZH, Locale.US))
        assertTrue(LocaleHelper.isEnglish(Prefs.AppLanguage.EN, Locale.SIMPLIFIED_CHINESE))
        assertTrue(LocaleHelper.isEnglish(Prefs.AppLanguage.SYSTEM, Locale.US))
        assertFalse(LocaleHelper.isEnglish(Prefs.AppLanguage.SYSTEM, Locale.CHINA))
    }

    @Test
    fun englishStringsXmlCoversEveryKeyInDefaultStringsXml() {
        val zhFile = listOf(File("src/main/res/values/strings.xml"), File("app/src/main/res/values/strings.xml"))
            .firstOrNull { it.isFile }
        val enFile = listOf(File("src/main/res/values-en/strings.xml"), File("app/src/main/res/values-en/strings.xml"))
            .firstOrNull { it.isFile }
        assertNotNull("缺少默认 strings.xml", zhFile)
        assertNotNull("缺少英文 values-en/strings.xml", enFile)

        val zhStrings = parseStrings(zhFile!!)
        val enStrings = parseStrings(enFile!!)

        assertEquals(
            "values/strings.xml 与 values-en/strings.xml 的条目键不一致",
            zhStrings.keys,
            enStrings.keys
        )
        for ((key, value) in enStrings) {
            assertTrue("英文翻译为空: $key", value.isNotBlank())
        }
    }

    private fun parseStrings(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        val map = LinkedHashMap<String, String>(nodes.length)
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            val name = el.getAttribute("name")
            if (name.isNotEmpty()) {
                map[name] = el.textContent ?: ""
            }
        }
        return map
    }
}
