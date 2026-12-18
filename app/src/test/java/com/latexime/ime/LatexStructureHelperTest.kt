package com.latexime.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LatexStructureHelperTest {

    @Test
    fun matrixRowColAddRemoveAndCycleEnvWork() {
        val init = "\\begin{pmatrix} 1 & 2 \\\\ 3 & 4 \\end{pmatrix}"
        val ctx = LatexStructureHelper.detectContext(init, 16)
        assertTrue(ctx is LatexStructureHelper.StructureContext.MatrixContext)
        val mc = ctx as LatexStructureHelper.StructureContext.MatrixContext
        assertEquals(2, mc.rowCount)
        assertEquals(2, mc.colCount)
        assertEquals(0, mc.rowIndex)
        assertEquals(0, mc.colIndex)

        val addedRow = LatexStructureHelper.addMatrixRowBelow(init, 16)!!
        val ctxRow = LatexStructureHelper.detectContext(addedRow.text, addedRow.cursor)
            as LatexStructureHelper.StructureContext.MatrixContext
        assertEquals(3, ctxRow.rowCount)
        assertEquals(2, ctxRow.colCount)

        val addedCol = LatexStructureHelper.addMatrixColRight(addedRow.text, addedRow.cursor)!!
        val ctxCol = LatexStructureHelper.detectContext(addedCol.text, addedCol.cursor)
            as LatexStructureHelper.StructureContext.MatrixContext
        assertEquals(3, ctxCol.rowCount)
        assertEquals(3, ctxCol.colCount)

        val cycled = LatexStructureHelper.cycleMatrixEnv(addedCol.text, addedCol.cursor)!!
        assertTrue(cycled.text.startsWith("\\begin{bmatrix}"))
        assertTrue(cycled.text.endsWith("\\end{bmatrix}"))

        val removedRow = LatexStructureHelper.removeMatrixRow(cycled.text, cycled.cursor)!!
        val ctxAfterRemove = LatexStructureHelper.detectContext(removedRow.text, removedRow.cursor)
            as LatexStructureHelper.StructureContext.MatrixContext
        assertEquals(2, ctxAfterRemove.rowCount)
    }

    @Test
    fun bigOpContextSupportsLimitsAndPresets() {
        val base = "\\int "
        val ctx = LatexStructureHelper.detectContext(base, base.length)
        assertTrue(ctx is LatexStructureHelper.StructureContext.BigOpContext)

        val withSub = LatexStructureHelper.focusOrAddSub(base, base.length)!!
        assertEquals("\\int_{} ", withSub.text)
        assertEquals(6, withSub.cursor)

        val preset = LatexStructureHelper.applyBigOpPreset(withSub.text, withSub.cursor, "0", "\\infty")!!
        assertEquals("\\int_{0}^{\\infty} ", preset.text)
        assertEquals(preset.text.length, preset.cursor)
        // 应用上下限预设后依然保持积分上下文，方便继续输入被积函数或点击 dx
        assertTrue(LatexStructureHelper.detectContext(preset.text, preset.cursor) is LatexStructureHelper.StructureContext.BigOpContext)

        val integrandText = preset.text + "e^{-x}"
        assertTrue(LatexStructureHelper.detectContext(integrandText, integrandText.length) is LatexStructureHelper.StructureContext.BigOpContext)

        val diff = LatexStructureHelper.appendDifferential(integrandText, integrandText.length, "x")!!
        assertEquals("\\int_{0}^{\\infty} e^{-x}\\,dx ", diff.text)
        // 追加微分后自动收起积分上下文条
        assertNull(LatexStructureHelper.detectContext(diff.text, diff.cursor))
    }

    @Test
    fun tryWrapTemplateWrapsAtomsBalancedParensAndCommands() {
        val fracWrap = LatexStructureHelper.tryWrapTemplate("x", 1, "\\frac{${LatexBuffer.ANCHOR}}{}")
        assertNotNull(fracWrap)
        assertEquals("\\frac{x}{}", fracWrap!!.text)
        assertEquals(9, fracWrap.cursor)

        val parenWrap = LatexStructureHelper.tryWrapTemplate("(a+b)", 5, "\\frac{${LatexBuffer.ANCHOR}}{}")
        assertNotNull(parenWrap)
        assertEquals("\\frac{a+b}{}", parenWrap!!.text)

        val twoParens = LatexStructureHelper.tryWrapTemplate("(a)+(b)", 7, "\\frac{${LatexBuffer.ANCHOR}}{}")
        assertNotNull(twoParens)
        assertEquals("(a)+\\frac{b}{}", twoParens!!.text)

        val sqrtWrap = LatexStructureHelper.tryWrapTemplate("2x", 2, "\\sqrt{${LatexBuffer.ANCHOR}}")
        assertNotNull(sqrtWrap)
        assertEquals("\\sqrt{2x}", sqrtWrap!!.text)
        assertEquals(9, sqrtWrap.cursor)

        val afterOp = LatexStructureHelper.tryWrapTemplate("a+", 2, "\\frac{${LatexBuffer.ANCHOR}}{}")
        assertNull(afterOp)
    }

    @Test
    fun tryWrapTemplateDoesNotSwallowBigOpLimitsOrOperators() {
        val frac = "\\frac{${LatexBuffer.ANCHOR}}{}"
        val sqrt = "\\sqrt{${LatexBuffer.ANCHOR}}"

        val nonWrappable = listOf(
            "\\zeta (s)=\\sum_{k=1}^{\\infty }",
            "\\int_{0}^{\\infty}",
            "\\int ",
            "\\int_0^1",
            "\\lim_{x \\to 0}",
            "\\prod_{i=1}^{n}",
            "\\bigcup_{i=1}^{n}",
            "a \\cdot ",
            "a \\leq ",
            "a \\to "
        )
        for (expr in nonWrappable) {
            assertNull("不应包裹: $expr", LatexStructureHelper.tryWrapTemplate(expr, expr.length, frac))
            assertNull("不应包裹根号: $expr", LatexStructureHelper.tryWrapTemplate(expr, expr.length, sqrt))
        }

        assertEquals("\\frac{x^{2}}{}", LatexStructureHelper.tryWrapTemplate("x^{2}", 5, frac)?.text)
        assertEquals("\\frac{a_{i}^{2}}{}", LatexStructureHelper.tryWrapTemplate("a_{i}^{2}", 9, frac)?.text)
        assertEquals("\\frac{\\alpha}{}", LatexStructureHelper.tryWrapTemplate("\\alpha ", 7, frac)?.text)
    }

    @Test
    fun sqrtContextAddsOptionalRootIndex() {
        val tex = "\\sqrt{x}"
        val res = LatexStructureHelper.focusOrAddRootIndex(tex, 6)!!
        assertEquals("\\sqrt[]{x}", res.text)
        assertEquals(6, res.cursor)
    }

    @Test
    fun innermostContextWinsInsideNestedMatrixAndExtendedEnvsWork() {
        val nested = "\\begin{pmatrix} \\sqrt{x} & 2 \\end{pmatrix}"
        val sqrtPos = nested.indexOf("\\sqrt{x}") + 6 // 光标在 x 处（位于 \sqrt 内部）
        val insideSqrt = LatexStructureHelper.detectContext(nested, sqrtPos)
        assertTrue(insideSqrt is LatexStructureHelper.StructureContext.SqrtContext)

        val secondCellPos = nested.indexOf("2")
        val inMatrix = LatexStructureHelper.detectContext(nested, secondCellPos)
        assertTrue(inMatrix is LatexStructureHelper.StructureContext.MatrixContext)

        val small = "\\begin{smallmatrix} a & b \\\\ c & d \\end{smallmatrix}"
        val smallCtx = LatexStructureHelper.detectContext(small, small.indexOf(" a ") + 1)
        assertTrue(smallCtx is LatexStructureHelper.StructureContext.MatrixContext)
        assertTrue((smallCtx as LatexStructureHelper.StructureContext.MatrixContext).supportsColumnOps)

        val gathered = "\\begin{gathered} x = 1 \\\\ y = 2 \\end{gathered}"
        val gatheredCtx = LatexStructureHelper.detectContext(gathered, gathered.indexOf("1"))
        assertTrue(gatheredCtx is LatexStructureHelper.StructureContext.MatrixContext)
        assertFalse((gatheredCtx as LatexStructureHelper.StructureContext.MatrixContext).supportsColumnOps)

        val bigCup = "\\bigcup_{i=1}^{n} A_i"
        val bigCupCtx = LatexStructureHelper.detectContext(bigCup, 4)
        assertTrue(bigCupCtx is LatexStructureHelper.StructureContext.BigOpContext)
        assertEquals("\\bigcup", (bigCupCtx as LatexStructureHelper.StructureContext.BigOpContext).op)
    }

    @Test
    fun nestedMatrixPrefersInnermostMatrixOverOuterCases() {
        val nested = "\\begin{cases} \\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix} & x > 0 \\\\ 0 & x \\le 0 \\end{cases}"
        val innerPos = nested.indexOf(" a ") + 1
        val innerCtx = LatexStructureHelper.detectContext(nested, innerPos)
        assertTrue(innerCtx is LatexStructureHelper.StructureContext.MatrixContext)
        assertEquals("pmatrix", (innerCtx as LatexStructureHelper.StructureContext.MatrixContext).env)

        val outerPos = nested.indexOf("x > 0") + 1
        val outerCtx = LatexStructureHelper.detectContext(nested, outerPos)
        assertTrue(outerCtx is LatexStructureHelper.StructureContext.MatrixContext)
        assertEquals("cases", (outerCtx as LatexStructureHelper.StructureContext.MatrixContext).env)
    }

    @Test
    fun removeMatrixLastRowPreservesSpaceBeforeEndEnv() {
        val withSpaceBeforeBreak = "\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}"
        val res1 = LatexStructureHelper.removeMatrixRow(withSpaceBeforeBreak, withSpaceBeforeBreak.indexOf("c"))!!
        assertEquals("\\begin{pmatrix} a & b \\end{pmatrix}", res1.text)

        val withoutSpaceBeforeBreak = "\\begin{pmatrix} a & b\\\\ c & d \\end{pmatrix}"
        val res2 = LatexStructureHelper.removeMatrixRow(withoutSpaceBeforeBreak, withoutSpaceBeforeBreak.indexOf("c"))!!
        assertEquals("\\begin{pmatrix} a & b \\end{pmatrix}", res2.text)
    }

    @Test
    fun addMatrixColRightKeepsCursorInNewColumnOnNonFirstRows() {
        val m2 = "\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}"
        val res2 = LatexStructureHelper.addMatrixColRight(m2, m2.indexOf("c"))!!
        val ctx2 = LatexStructureHelper.detectContext(res2.text, res2.cursor)
            as LatexStructureHelper.StructureContext.MatrixContext
        assertEquals(1, ctx2.rowIndex)
        assertEquals(1, ctx2.colIndex)

        val m3 = "\\begin{pmatrix} 1 & 2 \\\\ 3 & 4 \\\\ 5 & 6 \\end{pmatrix}"
        val res3 = LatexStructureHelper.addMatrixColRight(m3, m3.indexOf("5"))!!
        val ctx3 = LatexStructureHelper.detectContext(res3.text, res3.cursor)
            as LatexStructureHelper.StructureContext.MatrixContext
        assertEquals(2, ctx3.rowIndex)
        assertEquals(1, ctx3.colIndex)
    }
}
