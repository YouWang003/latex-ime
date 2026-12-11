package com.latexime.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LatexCompleterTest {

    @Test
    fun suggestReturnsEmptyForShortOrNonCommandPrefix() {
        assertTrue(LatexCompleter.suggest("").isEmpty())
        assertTrue(LatexCompleter.suggest("\\").isEmpty())
        assertTrue(LatexCompleter.suggest("frac").isEmpty())
    }

    @Test
    fun suggestPrioritizesCommonMatchesAndRespectsLimit() {
        val fr = LatexCompleter.suggest("\\fr")
        assertTrue(fr.isNotEmpty())
        assertEquals("\\frac", fr.first().command)

        val al = LatexCompleter.suggest("\\al")
        assertTrue(al.any { it.command == "\\alpha" })

        val limited = LatexCompleter.suggest("\\a", limit = 3)
        assertEquals(3, limited.size)
    }

    @Test
    fun resolveInsertTemplateRespectsFollowingBracesAndSpaces() {
        val dfrac = LatexCompleter.suggest("\\df").first { it.command == "\\dfrac" }
        val textBeforeBraces = "\\df{a}{b}"
        assertEquals(
            "\\dfrac",
            LatexCompleter.resolveInsertTemplate(dfrac, textBeforeBraces, 0..2)
        )

        val alpha = LatexCompleter.suggest("\\al").first { it.command == "\\alpha" }
        val textBeforeSpace = "\\al + b"
        assertEquals(
            "\\alpha",
            LatexCompleter.resolveInsertTemplate(alpha, textBeforeSpace, 0..2)
        )

        val frac = LatexCompleter.suggest("\\fr").first { it.command == "\\frac" }
        val tailFrac = "x+\\fr"
        assertEquals(
            "\\frac{${LatexBuffer.ANCHOR}}{}",
            LatexCompleter.resolveInsertTemplate(frac, tailFrac, 2..4)
        )

        val tailAlpha = "x+\\al"
        assertEquals(
            "\\alpha ",
            LatexCompleter.resolveInsertTemplate(alpha, tailAlpha, 2..4)
        )
    }

    @Test
    fun entriesAreUniqueAndIncludeExtendedComparisonsAndStructures() {
        val entries = LatexCompleter.allEntries
        val seen = HashSet<String>(entries.size * 2)
        for (item in entries) {
            assertTrue("重复命令 ${item.command}", seen.add(item.command))
            assertTrue(item.label.isNotBlank())
            assertTrue(item.insert.isNotEmpty())
        }

        assertEquals("<", LatexCompleter.suggest("\\lt").first { it.command == "\\lt" }.insert)
        assertEquals(">", LatexCompleter.suggest("\\gt").first { it.command == "\\gt" }.insert)
        assertEquals("\\le ", LatexCompleter.suggest("\\le").first { it.command == "\\le" }.insert)
        assertEquals("\\ge ", LatexCompleter.suggest("\\ge").first { it.command == "\\ge" }.insert)
        assertEquals("\\ne ", LatexCompleter.suggest("\\ne").first { it.command == "\\ne" }.insert)
        assertTrue(LatexCompleter.suggest("\\ll").any { it.command == "\\ll" })
        assertTrue(LatexCompleter.suggest("\\gg").any { it.command == "\\gg" })
        assertTrue(LatexCompleter.suggest("\\im").any { it.command == "\\implies" })
        assertTrue(LatexCompleter.suggest("\\la").any { it.command == "\\langle" })
        assertTrue(LatexCompleter.suggest("\\ar").any { it.command == "\\argmax" })
    }
}
