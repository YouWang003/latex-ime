package com.latexime.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LatexBufferTest {

    @Test
    fun insertTemplatePositionsCursorAtAnchorAndSkipsCloser() {
        val buf = LatexBuffer()
        buf.insertTemplate("\\frac{${LatexBuffer.ANCHOR}}{}")
        assertEquals("\\frac{}{}", buf.text)
        assertEquals(6, buf.cursor)

        buf.insert("a")
        assertEquals("\\frac{a}{}", buf.text)
        assertEquals(7, buf.cursor)

        // 光标正前方就是 '}'，再输入 '}' 应跳过而不是重复插入
        buf.insert("}")
        assertEquals("\\frac{a}{}", buf.text)
        assertEquals(8, buf.cursor)
    }

    @Test
    fun backspaceStopsAtBeginningWithoutDeletingTail() {
        val buf = LatexBuffer()
        buf.set("abc", caret = 0)
        assertFalse(buf.backspace())
        assertEquals("abc", buf.text)
        assertEquals(0, buf.cursor)
    }

    @Test
    fun undoAndRedoRestoreTextAndCursor() {
        val buf = LatexBuffer()
        buf.insert("x")
        buf.insertTemplate("^{${LatexBuffer.ANCHOR}}")
        buf.insert("2")
        assertEquals("x^{2}", buf.text)

        buf.clear()
        assertTrue(buf.isEmpty)

        assertTrue(buf.undo())
        assertEquals("x^{2}", buf.text)
        assertEquals(4, buf.cursor)

        assertTrue(buf.undo())
        assertEquals("x^{}", buf.text)
        assertEquals(3, buf.cursor)

        assertTrue(buf.redo())
        assertEquals("x^{2}", buf.text)
    }

    @Test
    fun jumpToNextSlotHandlesEmptyBracesClosersAndMatrixSeparators() {
        val buf = LatexBuffer()
        buf.insertTemplate("\\frac{${LatexBuffer.ANCHOR}}{}")
        buf.insert("a")
        assertTrue(buf.jumpToNextSlot())
        assertEquals(9, buf.cursor) // 落在第二个 {} 内部

        buf.insert("b")
        assertTrue(buf.jumpToNextSlot())
        assertEquals(11, buf.cursor) // 跳出第二个 }

        val matrixBuf = LatexBuffer()
        matrixBuf.insertTemplate("\\begin{pmatrix} ${LatexBuffer.ANCHOR} & \\\\ & \\end{pmatrix}")
        matrixBuf.insert("1")
        assertTrue(matrixBuf.jumpToNextSlot()) // 跨过 '& ' 落到下一格位置
        assertEquals('\\', matrixBuf.text[matrixBuf.cursor])
    }

    @Test
    fun currentCommandRangeRecognizesSingleBackslashAndIgnoresLineBreak() {
        val buf = LatexBuffer()
        buf.set("\\frac{a}{b}+\\al")
        val range = buf.currentCommandRange()
        assertEquals(12 until 15, range)
        assertEquals("\\al", buf.text.substring(range!!))

        buf.set("a\\\\b")
        assertNull(buf.currentCommandRange())
    }

    @Test
    fun currentCommandRangeIgnoresMiddleOfCommandAndAllowsSuffixBeforeBraces() {
        val buf = LatexBuffer()
        buf.set("\\frac{a}{b}", caret = 3) // \fr|ac{a}{b}
        assertNull(buf.currentCommandRange())

        buf.set("\\fr{a}{b}", caret = 3) // \fr|{a}{b}
        assertEquals(0 until 3, buf.currentCommandRange())

        buf.set("\\frac{\\al}{b}", caret = 9) // \frac{\al|}{b}
        assertEquals(6 until 9, buf.currentCommandRange())
    }

    @Test
    fun replaceRangeCompletesCommandWithSingleUndoStep() {
        val buf = LatexBuffer()
        buf.set("x+\\fr")
        val range = buf.currentCommandRange()!!
        buf.replaceRange(range.first, range.last + 1, "\\frac{${LatexBuffer.ANCHOR}}{}")
        assertEquals("x+\\frac{}{}", buf.text)
        assertEquals(8, buf.cursor)

        assertTrue(buf.undo())
        assertEquals("x+\\fr", buf.text)
        assertEquals(5, buf.cursor)
    }

    @Test
    fun matchingBracketPairFindsBalancedPair() {
        val buf = LatexBuffer()
        buf.set("\\frac{a+b}{c}", caret = 6) // 光标紧挨第一个 '{' 右侧
        assertEquals(5 to 9, buf.matchingBracketPair())
    }

    @Test
    fun matchingBracketPairIgnoresEscapedBraces() {
        val buf = LatexBuffer()
        buf.set("\\{x\\}", caret = 2) // 光标紧挨转义 '\{' 右侧
        assertNull(buf.matchingBracketPair())

        buf.set("{a + \\{b\\}}", caret = 1) // 光标紧挨外层未转义 '{' 右侧，内部转义花括号不得干扰匹配
        assertEquals(0 to 10, buf.matchingBracketPair())
    }

    @Test
    fun autoPairsBracketsSafelyAndDeletesIndependentEmptyPairs() {
        val buf = LatexBuffer()
        buf.insert("(")
        assertEquals("()", buf.text)
        assertEquals(1, buf.cursor)

        buf.insert("x")
        assertEquals("(x)", buf.text)
        assertEquals(2, buf.cursor)

        buf.insert(")")
        assertEquals("(x)", buf.text)
        assertEquals(3, buf.cursor)

        // 光标紧邻已有变量左侧时不自动配对
        buf.set("x+1", caret = 0)
        buf.insert("(")
        assertEquals("(x+1", buf.text)
        assertEquals(1, buf.cursor)

        // 转义反斜杠后的 '{' 不自动配对
        buf.clear()
        buf.insert("\\")
        buf.insert("{")
        assertEquals("\\{", buf.text)
        assertEquals(2, buf.cursor)

        // 独立空括号成对退格删除并支持单次撤销恢复
        buf.clear()
        buf.insert("(")
        assertTrue(buf.backspace())
        assertEquals("", buf.text)
        assertEquals(0, buf.cursor)
        assertTrue(buf.undo())
        assertEquals("()", buf.text)
        assertEquals(1, buf.cursor)

        // \frac{|}{} 等结构模板骨架退格只删单边括号
        buf.set("\\frac{}{}", caret = 6)
        assertTrue(buf.backspace())
        assertEquals("\\frac}{}", buf.text)
        assertEquals(5, buf.cursor)
    }

    @Test
    fun consecutiveSingleCharInsertsMergeUndoWithinWindowAndSplitOtherwise() {
        var now = 1000L
        val buf = LatexBuffer(clock = { now })

        // 700ms 时间窗内连续输入字母/数字合并为 1 步 Undo
        buf.insert("a")
        now += 150L
        buf.insert("b")
        now += 150L
        buf.insert("1")
        assertEquals("ab1", buf.text)
        assertTrue(buf.undo())
        assertEquals("", buf.text)
        assertTrue(buf.redo())
        assertEquals("ab1", buf.text)

        // 超过时间窗后切分为新的 Undo 步骤
        now += 800L
        buf.insert("c")
        assertEquals("ab1c", buf.text)
        assertTrue(buf.undo())
        assertEquals("ab1", buf.text)

        // 插入空格/符号或执行模板操作后切分 Undo 步骤
        buf.insert(" ")
        now += 50L
        buf.insert("x")
        assertEquals("ab1 x", buf.text)
        assertTrue(buf.undo())
        assertEquals("ab1 ", buf.text)

        // 700ms 内调用 jumpToNextSlot() 后再输入单字符，不与跳转前的输入合并 Undo
        buf.clear()
        buf.insertTemplate("\\frac{${LatexBuffer.ANCHOR}}{}")
        buf.insert("a")
        now += 50L
        assertTrue(buf.jumpToNextSlot())
        now += 50L
        buf.insert("b")
        assertEquals("\\frac{a}{b}", buf.text)
        assertTrue(buf.undo())
        assertEquals("\\frac{a}{}", buf.text)
    }

    @Test
    fun lineBreakAllowsAutoPairAndEscapedDelimitersAreIgnored() {
        val buf = LatexBuffer()
        buf.set("\\\\")
        buf.insert("{")
        assertEquals("\\\\{}", buf.text)
        assertEquals(3, buf.cursor)

        buf.set("\\\\")
        buf.insert("(")
        assertEquals("\\\\()", buf.text)
        assertEquals(3, buf.cursor)

        // 转义闭合括号 \} 前敲 '}' 应正常插入，不得跳过
        buf.set("\\{a\\}", caret = 4)
        buf.insert("}")
        assertEquals("\\{a\\}}", buf.text)
        assertEquals(5, buf.cursor)

        // jumpToNextSlot 应跳过转义的 \{ / \} / \&，直达真正的空槽
        buf.set("\\{a\\}+b\\&c{}", caret = 0)
        assertTrue(buf.jumpToNextSlot())
        assertEquals(11, buf.cursor)

        buf.set("\\{}", caret = 0)
        assertTrue(buf.jumpToNextSlot())
        assertEquals(3, buf.cursor)
    }

    @Test
    fun backspaceDeletesEmptyPairAfterLineBreakButSingleBraceAfterEscape() {
        val buf = LatexBuffer()
        buf.set("\\\\")
        buf.insert("{")
        assertEquals("\\\\{}", buf.text)
        assertEquals(3, buf.cursor)

        assertTrue(buf.backspace())
        assertEquals("\\\\", buf.text)
        assertEquals(2, buf.cursor)

        buf.set("\\{}", caret = 2)
        assertTrue(buf.backspace())
        assertEquals("\\}", buf.text)
        assertEquals(1, buf.cursor)
    }
}
