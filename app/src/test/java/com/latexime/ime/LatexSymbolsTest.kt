package com.latexime.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LatexSymbolsTest {

    @Test
    fun allCategoriesUseTwoCharTitlesAndAlignToFourColumns() {
        val expectedTitles = listOf("常用", "希腊", "微积", "结构", "关系", "箭头", "修饰", "集合", "数集")
        val expectedEnTitles = listOf("Common", "Greek", "Calc", "Struct", "Rel", "Arrow", "Accent", "Set", "Num")
        assertEquals(expectedTitles, LatexSymbols.categories.map { it.title })
        assertEquals(expectedEnTitles, LatexSymbols.categories.map { it.enTitle })
        for (category in LatexSymbols.categories) {
            assertEquals("分类名长度应为 2 字: ${category.title}", 2, category.title.length)
            assertTrue("英文分类名过长: ${category.enTitle}", category.enTitle.length in 1..7)
            assertEquals(category.title, category.displayTitle(english = false))
            assertEquals(category.enTitle, category.displayTitle(english = true))
            assertTrue("分类 ${category.title} 按键数应大于 0", category.keys.isNotEmpty())
            assertEquals("分类 ${category.title} 按键数应为 4 的倍数以对齐 4 列网格", 0, category.keys.size % 4)
            for (key in category.keys) {
                assertTrue(key.label.isNotBlank())
                assertTrue(key.enLabel.isNotBlank())
                assertTrue(key.insert.isNotEmpty())
            }
        }
    }

    @Test
    fun commonCalcCategoryIncludesBasicComparisonsAndEscapedPercent() {
        val calcKeys = LatexSymbols.categories.first().keys
        assertTrue(calcKeys.any { it.label == "<" && it.insert == "<" })
        assertTrue(calcKeys.any { it.label == ">" && it.insert == ">" })
        assertTrue(calcKeys.any { it.label == "≤" && it.insert.trim() == "\\leq" })
        assertTrue(calcKeys.any { it.label == "≥" && it.insert.trim() == "\\geq" })
        assertTrue(calcKeys.any { it.label == "%" && it.insert == "\\%" })
    }

    @Test
    fun normalizeForInsertAddsTrailingSpaceOnlyForBareCommands() {
        assertEquals("\\alpha ", LatexSymbols.normalizeForInsert("\\alpha"))
        assertEquals("\\alpha ", LatexSymbols.normalizeForInsert("\\alpha "))
        assertEquals("\\frac{\u00A6}{}", LatexSymbols.normalizeForInsert("\\frac{\u00A6}{}"))
        assertEquals("+", LatexSymbols.normalizeForInsert("+"))
        assertFalse(LatexSymbols.normalizeForInsert("\\mathbb{R}").endsWith(" "))
    }
}
