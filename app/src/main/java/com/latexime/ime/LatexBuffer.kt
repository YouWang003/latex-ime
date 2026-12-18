package com.latexime.ime

/**
 * 输入法内部 LaTeX 文本缓冲区。
 *
 * 用户在键盘上敲击的一切字符先写进这里，只有在点击「输出」时才通过
 * InputConnection.commitText 送到宿主应用，因此缓冲区是一块完全独立的编辑区。
 */
class LatexBuffer(
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    private data class Snapshot(val text: String, val cursor: Int)

    private val sb = StringBuilder()
    private val undoStack = ArrayDeque<Snapshot>()
    private val redoStack = ArrayDeque<Snapshot>()
    private var lastOpWasSingleCharInsert = false
    private var lastSingleCharInsertAtMs = 0L
    private var lastSingleCharInsertCursor = -1

    /** 内部光标位置（0..length），插入与删除都以它为准。 */
    var cursor: Int = 0
        private set

    val text: String
        get() = sb.toString()

    val length: Int
        get() = sb.length

    val isEmpty: Boolean
        get() = sb.isEmpty()

    val isNotEmpty: Boolean
        get() = sb.isNotEmpty()

    val canUndo: Boolean
        get() = undoStack.isNotEmpty()

    val canRedo: Boolean
        get() = redoStack.isNotEmpty()

    fun set(content: String, caret: Int = content.length, recordUndo: Boolean = true) {
        val nextCursor = caret.coerceIn(0, content.length)
        if (sb.toString() == content && cursor == nextCursor) return
        lastOpWasSingleCharInsert = false
        if (recordUndo && (sb.isNotEmpty() || content.isNotEmpty())) {
            pushUndo()
        }
        sb.setLength(0)
        sb.append(content)
        cursor = nextCursor
    }

    /**
     * 插入普通字符。
     *
     * - 模板插入后光标会停在 `{}` 内部，此时再敲 `}` 不应该重复写入，
     *   而是直接把光标跳过已存在的闭合括号 —— 和主流编辑器行为一致。
     * - 在安全位置输入 `{` / `(` / `[` 时自动补全成对闭合括号并将光标置入其中。
     * - 短时间窗内连续敲入普通字母/数字时合并为单步 Undo 快照。
     */
    fun insert(ch: String) {
        if (ch.isEmpty()) return
        if (ch.length == 1) {
            val c = ch[0]
            if (isCloser(c) && cursor < sb.length && sb[cursor] == c && !isEscaped(cursor)) {
                lastOpWasSingleCharInsert = false
                cursor++
                return
            }
            val pair = autoPairFor(c)
            if (pair != null && !isEscaped(cursor) && shouldAutoPair()) {
                lastOpWasSingleCharInsert = false
                pushUndo()
                sb.insert(cursor, pair)
                cursor += 1
                return
            }
            if (c.isLetterOrDigit()) {
                val now = clock()
                val shouldMerge = lastOpWasSingleCharInsert &&
                    undoStack.isNotEmpty() &&
                    cursor == lastSingleCharInsertCursor &&
                    (now - lastSingleCharInsertAtMs) in 0L..UNDO_MERGE_WINDOW_MS
                if (!shouldMerge) {
                    pushUndo()
                } else {
                    redoStack.clear()
                }
                sb.insert(cursor, ch)
                cursor += 1
                lastOpWasSingleCharInsert = true
                lastSingleCharInsertAtMs = now
                lastSingleCharInsertCursor = cursor
                return
            }
        }
        lastOpWasSingleCharInsert = false
        pushUndo()
        sb.insert(cursor, ch)
        cursor += ch.length
    }

    /**
     * 插入结构化模板，模板中的锚点字符 [ANCHOR] 标记插入后光标停留的位置。
     *
     * `\frac{}{}` 会把光标落在第一个花括号内部。
     * 没有锚点时退化为「插到末尾」。用专用锚点而不是 `|`，是为了让
     * `\left| ... \right|` 这类含字面竖线的模板不被破坏。
     */
    fun insertTemplate(template: String) {
        if (template.isEmpty()) return
        lastOpWasSingleCharInsert = false
        pushUndo()
        insertTemplateInternal(template)
    }

    /**
     * 替换 `[start, end)` 区间为指定模板，并支持锚点光标定位（单次撤销可整体回退）。
     */
    fun replaceRange(start: Int, end: Int, template: String) {
        val s = start.coerceIn(0, sb.length)
        val e = end.coerceIn(s, sb.length)
        if (s == e && template.isEmpty()) return
        lastOpWasSingleCharInsert = false
        pushUndo()
        sb.delete(s, e)
        cursor = s
        insertTemplateInternal(template)
    }

    private fun insertTemplateInternal(template: String) {
        val anchor = template.indexOf(ANCHOR)
        val raw = if (anchor >= 0) template.replace(ANCHOR, "") else template
        sb.insert(cursor, raw)
        cursor += if (anchor >= 0) anchor else raw.length
        if (cursor > sb.length) cursor = sb.length
    }

    /** 删除光标前一个字符（若处于独立的空成对括号中则成对删除）；光标在 0 时返回 false。 */
    fun backspace(): Boolean {
        if (sb.isEmpty() || cursor <= 0) return false
        lastOpWasSingleCharInsert = false
        if (shouldDeleteEmptyPair()) {
            pushUndo()
            sb.delete(cursor - 1, cursor + 1)
            cursor--
            return true
        }
        pushUndo()
        sb.deleteCharAt(cursor - 1)
        cursor--
        return true
    }

    fun deleteForward(): Boolean {
        if (cursor >= sb.length) return false
        lastOpWasSingleCharInsert = false
        pushUndo()
        sb.deleteCharAt(cursor)
        return true
    }

    fun moveCursor(delta: Int): Boolean = setCursor(cursor + delta)

    fun setCursor(index: Int): Boolean {
        val next = index.coerceIn(0, sb.length)
        if (next == cursor) return false
        lastOpWasSingleCharInsert = false
        cursor = next
        return true
    }

    /**
     * 跳到下一个编辑槽或跳出当前分组：
     * 1. 优先寻找光标右侧最近的空槽（`{}` / `[]` / `()`），落在其中间；
     * 2. 否则跳出下一个闭合括号或跨越矩阵分隔符 `&` / `\\`；
     * 3. 最后直接跳到缓冲区末尾。
     */
    fun jumpToNextSlot(): Boolean {
        if (cursor >= sb.length) return false

        for (i in cursor until sb.length - 1) {
            val open = sb[i]
            val close = sb[i + 1]
            if (!isEscaped(i) && !isEscaped(i + 1) &&
                ((open == '{' && close == '}') ||
                    (open == '[' && close == ']') ||
                    (open == '(' && close == ')'))
            ) {
                return setCursor(i + 1)
            }
        }

        var i = cursor
        while (i < sb.length) {
            val c = sb[i]
            if (isCloser(c) && !isEscaped(i)) {
                return setCursor(i + 1)
            }
            if (c == '&' && !isEscaped(i)) {
                var target = i + 1
                if (target < sb.length && sb[target] == ' ') target++
                return setCursor(target)
            }
            if (c == '\\' && i + 1 < sb.length && sb[i + 1] == '\\' && !isEscaped(i)) {
                var target = i + 2
                if (target < sb.length && sb[target] == ' ') target++
                return setCursor(target)
            }
            i++
        }

        return setCursor(sb.length)
    }

    /**
     * 返回光标左侧正在输入中的 LaTeX 命令范围（例如 `\fr` -> `0 until 3`），否则返回 null。
     * 遇到偶数列反斜杠（如 `\\alpha` 中的换行符 `\\`）或光标落在已有命令词中间（右侧紧跟字母）时不触发。
     */
    fun currentCommandRange(): IntRange? {
        if (cursor < 2 || cursor > sb.length) return null
        if (cursor < sb.length && isAsciiLetter(sb[cursor])) return null
        var i = cursor - 1
        while (i >= 0 && isAsciiLetter(sb[i])) {
            i--
        }
        if (i < 0 || sb[i] != '\\') return null
        if (cursor - i < 2) return null

        var backslashCount = 0
        var k = i
        while (k >= 0 && sb[k] == '\\') {
            backslashCount++
            k--
        }
        if (backslashCount % 2 == 0) return null
        return i until cursor
    }

    /** 查找光标紧邻的成对括号索引，用于提示行高亮展示（忽略转义括号 `\{` / `\}`）。 */
    fun matchingBracketPair(): Pair<Int, Int>? {
        if (sb.isEmpty()) return null
        val candidate = when {
            cursor > 0 && isBracket(sb[cursor - 1]) && !isEscaped(cursor - 1) -> cursor - 1
            cursor < sb.length && isBracket(sb[cursor]) && !isEscaped(cursor) -> cursor
            else -> return null
        }
        val ch = sb[candidate]
        val match = when (ch) {
            '{' -> findForwardMatch(candidate, '{', '}')
            '(' -> findForwardMatch(candidate, '(', ')')
            '[' -> findForwardMatch(candidate, '[', ']')
            '}' -> findBackwardMatch(candidate, '{', '}')
            ')' -> findBackwardMatch(candidate, '(', ')')
            ']' -> findBackwardMatch(candidate, '[', ']')
            else -> -1
        }
        if (match < 0) return null
        return if (candidate < match) candidate to match else match to candidate
    }

    private fun findForwardMatch(start: Int, open: Char, close: Char): Int {
        var depth = 0
        for (i in start until sb.length) {
            if (isEscaped(i)) continue
            when (sb[i]) {
                open -> depth++
                close -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return -1
    }

    private fun findBackwardMatch(start: Int, open: Char, close: Char): Int {
        var depth = 0
        for (i in start downTo 0) {
            if (isEscaped(i)) continue
            when (sb[i]) {
                close -> depth++
                open -> {
                    depth--
                    if (depth == 0) return i
                }
            }
        }
        return -1
    }

    private fun isEscaped(index: Int): Boolean {
        var backslashes = 0
        var k = index - 1
        while (k >= 0 && sb[k] == '\\') {
            backslashes++
            k--
        }
        return backslashes % 2 == 1
    }

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        lastOpWasSingleCharInsert = false
        redoStack.addLast(Snapshot(sb.toString(), cursor))
        val prev = undoStack.removeLast()
        sb.setLength(0)
        sb.append(prev.text)
        cursor = prev.cursor.coerceIn(0, sb.length)
        return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        lastOpWasSingleCharInsert = false
        undoStack.addLast(Snapshot(sb.toString(), cursor))
        val next = redoStack.removeLast()
        sb.setLength(0)
        sb.append(next.text)
        cursor = next.cursor.coerceIn(0, sb.length)
        return true
    }

    fun clear() {
        lastOpWasSingleCharInsert = false
        if (sb.isEmpty()) {
            cursor = 0
            return
        }
        pushUndo()
        sb.setLength(0)
        cursor = 0
    }

    private fun pushUndo() {
        undoStack.addLast(Snapshot(sb.toString(), cursor))
        if (undoStack.size > MAX_HISTORY) {
            undoStack.removeFirst()
        }
        redoStack.clear()
    }

    /** 提示行文本：在光标处插入一个细竖线标记。 */
    fun displayText(marker: String = CURSOR_MARKER): String {
        val c = cursor.coerceIn(0, sb.length)
        return buildString(sb.length + marker.length) {
            append(sb, 0, c)
            append(marker)
            append(sb, c, sb.length)
        }.ifEmpty { marker }
    }

    /** 光标在 displayText 中的字符下标（与 cursor 一致，因为标记只有一个字符宽度）。 */
    fun displayCursorIndex(): Int = cursor.coerceIn(0, sb.length)

    private fun shouldAutoPair(): Boolean =
        cursor == sb.length || sb[cursor] in AUTO_PAIR_FOLLOWERS

    private fun autoPairFor(c: Char): String? = when (c) {
        '{' -> "{}"
        '(' -> "()"
        '[' -> "[]"
        else -> null
    }

    private fun shouldDeleteEmptyPair(): Boolean {
        if (cursor !in 1 until sb.length) return false
        val open = sb[cursor - 1]
        val close = sb[cursor]
        val isEmptyPair = (open == '{' && close == '}') ||
            (open == '(' && close == ')') ||
            (open == '[' && close == ']')
        if (!isEmptyPair) return false
        if (cursor - 2 < 0) return true
        val before = sb[cursor - 2]
        return !isEscaped(cursor - 1) && !isAsciiLetter(before) &&
            before != '^' && before != '_' && before != '}' && before != ']'
    }

    private fun isCloser(c: Char): Boolean = c == '}' || c == ')' || c == ']'

    private fun isBracket(c: Char): Boolean =
        c == '{' || c == '}' || c == '(' || c == ')' || c == '[' || c == ']'

    private fun isAsciiLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

    companion object {
        const val CURSOR_MARKER = "\u258F" // ▏

        /** 模板锚点：U+00A6 BROKEN BAR，不会出现在正常 LaTeX 源码里。 */
        const val ANCHOR = "\u00A6"

        private val AUTO_PAIR_FOLLOWERS = charArrayOf(
            ' ', '}', ')', ']', ',', ';', '+', '-', '=', '<', '>', '&', '^', '_'
        )

        private const val MAX_HISTORY = 128
        private const val UNDO_MERGE_WINDOW_MS = 700L
    }
}
