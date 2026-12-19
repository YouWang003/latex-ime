package com.latexime.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LatexPreviewProjectorTest {

    @Test
    fun emptyBracesProjectAsActiveOrInactiveSlots() {
        val tex = "\\frac{}{}"
        val inFirst = LatexPreviewProjector.project(tex, 6)
        assertTrue(inFirst.contains("\\htmlClass{ime-slot-active}"))
        assertTrue(inFirst.contains("\\htmlClass{ime-slot}"))
        assertTrue(inFirst.contains("\\htmlData{pos=6}"))
        assertTrue(inFirst.contains("\\htmlData{pos=8}"))
        assertTrue(inFirst.contains(LatexPreviewProjector.CARET_ANCHOR))
        assertTrue(inFirst.contains("\\phantom{0}"))
        assertFalse(inFirst.contains("\\phantom{x}"))
    }

    @Test
    fun matrixEmptyCellsProjectAsSlotsWithCaretInActiveCell() {
        val tex = "\\begin{pmatrix} 1 &  \\\\  &  \\end{pmatrix}"
        val projected = LatexPreviewProjector.project(tex, 20)
        assertTrue(projected.contains("\\htmlClass{ime-slot-active}"))
        assertTrue(projected.contains("\\htmlClass{ime-slot}"))
    }

    @Test
    fun sensitivePositionsDoNotSplitCommandsOrEnvNames() {
        val midCmd = LatexPreviewProjector.project("\\frac{a}{b}", 3)
        assertFalse(midCmd.contains("\\fr\\htmlId"))

        val midEnv = LatexPreviewProjector.project("\\begin{pmatrix} a \\end{pmatrix}", 10)
        assertFalse(midEnv.contains("\\begin{pma\\htmlId"))

        val betweenBraces = LatexPreviewProjector.project("\\frac{a}{b}", 8)
        assertFalse(betweenBraces.contains("}${LatexPreviewProjector.CARET_ANCHOR}{b}"))
    }

    @Test
    fun bareScriptCaretAndAtomsAreWrappedInBraces() {
        val atScript = LatexPreviewProjector.project("x^", 2)
        assertTrue(atScript.contains("^{${LatexPreviewProjector.CARET_ANCHOR}}"))

        val beforeBareAtom = LatexPreviewProjector.project("x^2", 2)
        assertTrue(beforeBareAtom.contains("^{${LatexPreviewProjector.CARET_ANCHOR}\\htmlData{s=2,e=3}{2}}"))
    }

    @Test
    fun caretInsideParensUsesZeroHeightAnchorWithoutMathord() {
        val plain = LatexPreviewProjector.project("()", 1)
        assertTrue(plain.contains("(${LatexPreviewProjector.CARET_ANCHOR})"))
        assertFalse(plain.contains("\\mathord{}"))

        val leftRight = LatexPreviewProjector.project("\\left(\\right)", 6)
        assertTrue(leftRight.contains("\\left(${LatexPreviewProjector.CARET_ANCHOR}\\right)"))
        assertFalse(leftRight.contains("\\mathord{}"))
    }

    @Test
    fun trailingSpaceAfterCommandProjectsCleanly() {
        val atEnd = LatexPreviewProjector.project("\\alpha ", 7)
        assertTrue(atEnd.contains("\\htmlData{s=0,e=6}{\\alpha} "))
        assertTrue(atEnd.endsWith(LatexPreviewProjector.CARET_ANCHOR))

        val beforeSpace = LatexPreviewProjector.project("\\alpha ", 6)
        assertTrue(beforeSpace.contains("\\htmlData{s=0,e=6}{\\alpha}${LatexPreviewProjector.CARET_ANCHOR} "))
    }

    @Test
    fun rawFirstArgCommandsDoNotWrapColorOrSizeArg() {
        val color = LatexPreviewProjector.project("\\color{red}{x}", 14)
        assertTrue(color.contains("\\color{red}{"))
        assertFalse(color.contains("\\color{\\htmlData"))

        val textColor = LatexPreviewProjector.project("\\textcolor{blue}{x}", 19)
        assertTrue(textColor.contains("\\textcolor{blue}{"))
        assertFalse(textColor.contains("\\textcolor{\\htmlData"))

        val hspace = LatexPreviewProjector.project("\\hspace{1em}", 12)
        assertTrue(hspace.contains("\\hspace{1em}"))
        assertFalse(hspace.contains("\\hspace{\\htmlData"))
    }

    @Test
    fun classifyPendingStateAndHints() {
        assertEquals(
            LatexPreviewProjector.PendingState.INCOMPLETE_COMMAND,
            LatexPreviewProjector.classifyPendingState("\\", 1)
        )
        assertEquals(
            LatexPreviewProjector.PendingState.INCOMPLETE_COMMAND,
            LatexPreviewProjector.classifyPendingState("\\c", 2)
        )
        assertEquals(
            "输入 \\c…",
            LatexPreviewProjector.pendingStatusHint("\\c", 2)
        )
        assertEquals(
            "Typing \\c…",
            LatexPreviewProjector.pendingStatusHint("\\c", 2, english = true)
        )
        assertEquals(
            LatexPreviewProjector.PendingState.INCOMPLETE_COMMAND,
            LatexPreviewProjector.classifyPendingState("a + \\fr", 7)
        )
        assertEquals(
            LatexPreviewProjector.PendingState.UNCLOSED_SYNTAX,
            LatexPreviewProjector.classifyPendingState("\\frac{1}{2", 10)
        )
        assertEquals(
            "等待闭合…",
            LatexPreviewProjector.pendingStatusHint("\\frac{1}{2", 10)
        )
        assertEquals(
            "Unclosed…",
            LatexPreviewProjector.pendingStatusHint("\\frac{1}{2", 10, english = true)
        )
        assertEquals(
            "Incomplete",
            LatexPreviewProjector.pendingStatusHint("a+b", 3, english = true)
        )
        assertEquals(
            LatexPreviewProjector.PendingState.UNCLOSED_SYNTAX,
            LatexPreviewProjector.classifyPendingState("\\left( x", 8)
        )
        assertEquals(
            LatexPreviewProjector.PendingState.UNCLOSED_SYNTAX,
            LatexPreviewProjector.classifyPendingState("\\begin{pmatrix} a", 17)
        )
        assertEquals(
            LatexPreviewProjector.PendingState.UNCLOSED_SYNTAX,
            LatexPreviewProjector.classifyPendingState("x^", 2)
        )
        assertEquals(
            LatexPreviewProjector.PendingState.COMPLETE,
            LatexPreviewProjector.classifyPendingState("\\alpha ", 7)
        )
        assertEquals(
            LatexPreviewProjector.PendingState.COMPLETE,
            LatexPreviewProjector.classifyPendingState("\\frac{1}{2}", 11)
        )
    }

    @Test
    fun textCommandBodyRangesArePreservedWithoutDataWrapping() {
        val tex = "\\text{hello {world}} + x + \\mathrm{abc}"
        val projected = LatexPreviewProjector.project(tex, tex.length)
        assertTrue(projected.contains("\\text{hello {world}}"))
        assertTrue(projected.contains("\\mathrm{abc}"))
        assertTrue(projected.contains("\\htmlData{s=23,e=24}{x}"))
        assertFalse(projected.contains("\\text{\\htmlData"))
        assertFalse(projected.contains("\\mathrm{\\htmlData"))
    }

    @Test
    fun textCommandPreservesSubscriptsSuperscriptsAndEmptyBody() {
        val sub = LatexPreviewProjector.project("\\text{a_1}", 10)
        assertTrue(sub.contains("\\text{a_1}"))
        assertFalse(sub.contains("_{"))
        assertFalse(sub.contains("\\htmlData{s="))

        val supAndOuter = LatexPreviewProjector.project("\\text{x^2} + x", 14)
        assertTrue(supAndOuter.contains("\\text{x^2}"))
        assertTrue(supAndOuter.contains("\\htmlData{s=13,e=14}{x}"))

        val emptyText = LatexPreviewProjector.project("\\text{}", 6)
        assertTrue(emptyText.contains("\\htmlClass{ime-slot-active}"))
        assertTrue(emptyText.contains("\\phantom{0}"))
        assertFalse(emptyText.contains("\\phantom{x}"))
    }

    @Test
    fun mathrmAndOperatornamePreserveBareScriptCaretProtection() {
        val supCaret = LatexPreviewProjector.project("\\mathrm{x^2}", 10)
        assertTrue(supCaret.contains("\\mathrm{x^{${LatexPreviewProjector.CARET_ANCHOR}2}}"))

        val subCaret = LatexPreviewProjector.project("\\mathrm{H_2O}", 10)
        assertTrue(subCaret.contains("\\mathrm{H_{${LatexPreviewProjector.CARET_ANCHOR}2}O}"))

        val endPos = LatexPreviewProjector.project("\\mathrm{x^2}", 12)
        assertTrue(endPos.contains("\\mathrm{x^2}"))
        assertFalse(endPos.contains("\\htmlData"))
    }

    @Test
    fun textAndMathrmCommandsDoNotWrapInnerBackslashCommands() {
        val t1 = "\\text{a \\times b}"
        val textWithOps = LatexPreviewProjector.project(t1, t1.length)
        assertTrue(textWithOps.contains(t1))
        assertFalse(textWithOps.contains("\\mathbin"))
        assertFalse(textWithOps.contains("\\htmlData"))

        val t2 = "\\text{x \\le 0}"
        val textWithRel = LatexPreviewProjector.project(t2, t2.length)
        assertTrue(textWithRel.contains(t2))
        assertFalse(textWithRel.contains("\\mathrel"))
        assertFalse(textWithRel.contains("\\htmlData"))

        val t3 = "\\mathrm{\\alpha + x}"
        val mathrmAlpha = LatexPreviewProjector.project(t3, t3.length)
        assertTrue(mathrmAlpha.contains(t3))
        assertFalse(mathrmAlpha.contains("\\htmlData"))
    }

    @Test
    fun bareScriptBeforeStructuralCommandDoesNotSplitCommandFromArgs() {
        val fracExp = LatexPreviewProjector.project("x^\\frac{1}{2}", 2)
        assertFalse(fracExp.contains("{\\frac}"))
        assertFalse(fracExp.contains("{${LatexPreviewProjector.CARET_ANCHOR}\\htmlData"))
        assertTrue(fracExp.contains("^\\frac{"))

        val sqrtExp = LatexPreviewProjector.project("x^\\sqrt{2}", 2)
        assertFalse(sqrtExp.contains("{\\sqrt}"))
        assertTrue(sqrtExp.contains("^\\sqrt{"))
    }

    @Test
    fun caretAtScriptBoundariesIsSuppressedToKeepValidKatex() {
        val afterCaretBeforeBrace = LatexPreviewProjector.project("x^{2}", 2)
        assertFalse(afterCaretBeforeBrace.contains(LatexPreviewProjector.CARET_ANCHOR))

        val beforeCaretAfterBase = LatexPreviewProjector.project("x^{2}", 1)
        assertFalse(beforeCaretAfterBase.contains(LatexPreviewProjector.CARET_ANCHOR))

        val betweenSubAndSup = LatexPreviewProjector.project("\\sum_{i=1}^{n}", 10)
        assertFalse(betweenSubAndSup.contains(LatexPreviewProjector.CARET_ANCHOR))
    }

    @Test
    fun verbSpansRemainOpaqueToCaretAndEmptySlots() {
        val textVerb = "\\text{\\verb|abc|}"
        val insideVerb = LatexPreviewProjector.project(textVerb, 13)
        assertTrue(insideVerb.contains("\\verb|abc|"))
        assertFalse(insideVerb.contains(LatexPreviewProjector.CARET_ANCHOR))

        val plainVerbEmptyBraces = LatexPreviewProjector.project("\\verb|{}|", 7)
        assertEquals("\\verb|{}|", plainVerbEmptyBraces)
        assertFalse(plainVerbEmptyBraces.contains("ime-slot"))

        val starredVerbEmptyBraces = LatexPreviewProjector.project("\\verb*+{}+", 8)
        assertEquals("\\verb*+{}+", starredVerbEmptyBraces)
        assertFalse(starredVerbEmptyBraces.contains("ime-slot"))

        val beforeVerb = LatexPreviewProjector.project("\\verb|abc|", 0)
        assertEquals("${LatexPreviewProjector.CARET_ANCHOR}\\verb|abc|", beforeVerb)

        val afterVerb = LatexPreviewProjector.project("\\verb|abc|", 10)
        assertEquals("\\verb|abc|${LatexPreviewProjector.CARET_ANCHOR}", afterVerb)
    }
}
