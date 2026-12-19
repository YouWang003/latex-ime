package com.latexime.ime

/**
 * 将纯净的 LaTeX 源码投影为供实时预览使用的富标记 KaTeX 字符串：
 *
 * 1. 可视化光标：在安全位置插入绝对零宽高锚点 `\htmlId{ime-caret-anchor}{}`，由预览页独立覆盖层绘制；
 * 2. 空槽提示框：将 `{}` 与矩阵空单元格投影为虚线框（带光标时高亮激活态）；
 * 3. 点击定位锚点：通过 `\htmlData{s=...,e=...}` / `\htmlData{pos=...}` 将源码偏移
 *    附加到可交互节点上，配合 WebView 触摸坐标反查实现点击公式调整光标。
 *
 * 导出图片与文本输出始终使用原始 [source]，完全不受投影标记影响。
 */
object LatexPreviewProjector {

    private val PURE_TEXT_CMD_PREFIXES = arrayOf("\\text{", "\\textbf{")
    private val MATH_TEXT_CMD_PREFIXES = arrayOf("\\mathrm{", "\\operatorname{")

    enum class PendingState { COMPLETE, INCOMPLETE_COMMAND, UNCLOSED_SYNTAX }

    private data class EmptySlot(
        val replaceStart: Int,
        val replaceEnd: Int,
        val wrapBraces: Boolean,
        val defaultPos: Int,
        val isActive: Boolean,
        val activePos: Int
    )

    private data class MatrixEnvSpan(
        val env: String,
        val bodyStart: Int,
        val bodyEnd: Int
    )

    fun project(source: String, cursor: Int): String {
        if (source.isEmpty()) return ""
        val safeCursor = cursor.coerceIn(0, source.length)

        val protectedArgRanges = findProtectedArgBraceRanges(source)
        val verbRanges = findVerbRanges(source)
        var verbIdx = 0
        val pureTextRanges = findCommandBodyRanges(source, PURE_TEXT_CMD_PREFIXES)
        var pureTextIdx = 0
        val mathTextRanges = findCommandBodyRanges(source, MATH_TEXT_CMD_PREFIXES)
        var mathTextIdx = 0
        val slots = collectEmptySlots(source, safeCursor, protectedArgRanges, verbRanges)
        val slotByStart = slots.associateBy { it.replaceStart }
        val caretInSlot = slots.any { it.isActive }
        val suppressCaret = caretInSlot || isCaretInSensitivePosition(source, safeCursor, protectedArgRanges, verbRanges)

        val out = StringBuilder(source.length * 2)
        var i = 0
        var caretEmitted = caretInSlot

        fun maybeEmitCaret(atIndex: Int) {
            if (!suppressCaret && !caretEmitted && atIndex == safeCursor) {
                out.append(CARET_ANCHOR)
                caretEmitted = true
            }
        }

        while (i < source.length) {
            val slot = slotByStart[i]
            if (slot != null) {
                if (slot.isActive) {
                    caretEmitted = true
                } else {
                    maybeEmitCaret(i)
                }
                if (slot.wrapBraces) out.append('{')
                if (slot.isActive) {
                    out.append("\\htmlData{pos=").append(slot.activePos).append("}{")
                    out.append("\\htmlClass{ime-slot-active}{")
                    out.append(CARET_ANCHOR)
                    out.append("\\phantom{0}}}")
                } else {
                    out.append("\\htmlData{pos=").append(slot.defaultPos).append("}{")
                    out.append("\\htmlClass{ime-slot}{\\phantom{0}}}")
                }
                if (slot.wrapBraces) out.append('}')
                i = slot.replaceEnd
                continue
            }

            maybeEmitCaret(i)

            val ch = source[i]

            // \verb / \verb* 区间整体不透明，跳过光标与宏包装
            while (verbIdx < verbRanges.size && i > verbRanges[verbIdx].last) {
                verbIdx++
            }
            if (verbIdx < verbRanges.size && i in verbRanges[verbIdx]) {
                val endInclusive = verbRanges[verbIdx].last
                out.append(source, i, endInclusive + 1)
                i = endInclusive + 1
                continue
            }

            // \text{...} / \textbf{...} 内部按原文本输出，避免数学模式宏、符号包装与角标规则干扰文本内容（基于预扫描区间 O(1) 判定）
            while (pureTextIdx < pureTextRanges.size && i > pureTextRanges[pureTextIdx].last) {
                pureTextIdx++
            }
            if (pureTextIdx < pureTextRanges.size && i in pureTextRanges[pureTextIdx]) {
                out.append(ch)
                i++
                continue
            }

            // 换行 \\ 与特殊转义字符（\{, \}, \|, \%, \$, \&, \_, \ , \, 等）
            if (ch == '\\') {
                if (i + 1 < source.length && !LatexRegistry.isAsciiLetter(source[i + 1])) {
                    val end = i + 2
                    val esc = source.substring(i, end)
                    out.append(esc)
                    i = end
                    continue
                }
                if (i + 1 < source.length && LatexRegistry.isAsciiLetter(source[i + 1])) {
                    var end = i + 1
                    while (end < source.length && LatexRegistry.isAsciiLetter(source[end])) {
                        end++
                    }
                    val cmd = source.substring(i, end)
                    val inMathText = isInSortedRanges(mathTextRanges, i)
                    when {
                        cmd == "\\begin" || cmd == "\\end" || cmd in LatexRegistry.RAW_FIRST_ARG_CMDS -> {
                            out.append(cmd)
                            // 连带环境名 {env} 或字面参数 {red}/{1em} 原样输出，避免内部字母被拆包
                            if (end < source.length && source[end] == '{') {
                                val close = source.indexOf('}', end + 1)
                                if (close > end) {
                                    out.append(source, end, close + 1)
                                    i = close + 1
                                    continue
                                }
                            }
                            i = end
                        }
                        inMathText || cmd in LatexRegistry.STRUCTURAL_CMDS || cmd in LatexRegistry.BIG_OPS -> {
                            out.append(cmd)
                            i = end
                        }
                        cmd in LatexRegistry.BINARY_OPS -> {
                            out.append("\\mathbin{\\htmlData{s=").append(i).append(",e=").append(end)
                                .append("}{").append(cmd).append("}}")
                            i = end
                        }
                        cmd in LatexRegistry.REL_OPS -> {
                            out.append("\\mathrel{\\htmlData{s=").append(i).append(",e=").append(end)
                                .append("}{").append(cmd).append("}}")
                            i = end
                        }
                        else -> {
                            // 独立符号命令（如 \alpha, \infty 等）可包裹点击区域；若正前有 ^/_ 由前面分支处理，
                            // 这里只在非裸角标正后方包裹，或者外加 {} 保护
                            if (isBareScriptFollower(source, i)) {
                                out.append("{\\htmlData{s=").append(i).append(",e=").append(end)
                                    .append("}{").append(cmd).append("}}")
                            } else {
                                out.append("\\htmlData{s=").append(i).append(",e=").append(end)
                                    .append("}{").append(cmd).append("}")
                            }
                            i = end
                        }
                    }
                    continue
                }
                out.append(ch)
                i++
                continue
            }

            // 角标符 ^ 或 _：如果后方是裸单字符/无括号位置，妥善处理光标与包裹
            if (ch == '^' || ch == '_') {
                out.append(ch)
                val nextIdx = i + 1
                var j = nextIdx
                while (j < source.length && source[j] == ' ') j++

                if (!suppressCaret && !caretEmitted && safeCursor in nextIdx..j) {
                    // 光标正落在 ^ 或 _ 后方且尚未进入 '{'
                    if (j >= source.length || source[j] != '{') {
                        caretEmitted = true
                        if (j < source.length && isBareAtomStart(source, j)) {
                            val atomEnd = findSingleBareAtomEnd(source, j)
                            val atom = source.substring(j, atomEnd)
                            val isArgTakingCmd = atom.startsWith("\\") && (
                                atom == "\\begin" ||
                                    atom == "\\end" ||
                                    atom in LatexRegistry.STRUCTURAL_CMDS ||
                                    atom in LatexRegistry.RAW_FIRST_ARG_CMDS
                                )
                            if (isArgTakingCmd) {
                                out.append(source, nextIdx, j)
                                i = j
                                continue
                            }
                            if (isInSortedRanges(mathTextRanges, j)) {
                                out.append('{').append(CARET_ANCHOR).append(atom).append('}')
                            } else {
                                out.append('{').append(CARET_ANCHOR)
                                    .append("\\htmlData{s=").append(j).append(",e=").append(atomEnd)
                                    .append("}{").append(atom).append("}}")
                            }
                            i = atomEnd
                            continue
                        } else {
                            out.append('{').append(CARET_ANCHOR).append('}')
                            i = j
                            continue
                        }
                    }
                }
                i++
                continue
            }

            // 裸角标后的单个字母或数字必须整体包成 ^{...} / _{...}（\mathrm/\operatorname 内跳过 \htmlData）
            if (isBareScriptFollower(source, i) && ch.isLetterOrDigit() && !isInSortedRanges(mathTextRanges, i)) {
                out.append("{\\htmlData{s=").append(i).append(",e=").append(i + 1)
                    .append("}{").append(ch).append("}}")
                i++
                continue
            }

            // \mathrm{...} / \operatorname{...} 内部跳过普通字符的 \htmlData 包裹，保留数学上下标排版
            while (mathTextIdx < mathTextRanges.size && i > mathTextRanges[mathTextIdx].last) {
                mathTextIdx++
            }
            if (mathTextIdx < mathTextRanges.size && i in mathTextRanges[mathTextIdx]) {
                out.append(ch)
                i++
                continue
            }

            // 可交互单字符（字母、数字、常见二元/关系符号）
            when {
                ch.isLetterOrDigit() -> {
                    out.append("\\htmlData{s=").append(i).append(",e=").append(i + 1)
                        .append("}{").append(ch).append("}")
                }
                ch == '+' || ch == '-' -> {
                    out.append("\\mathbin{\\htmlData{s=").append(i).append(",e=").append(i + 1)
                        .append("}{").append(ch).append("}}")
                }
                ch == '=' || ch == '<' || ch == '>' -> {
                    out.append("\\mathrel{\\htmlData{s=").append(i).append(",e=").append(i + 1)
                        .append("}{").append(ch).append("}}")
                }
                else -> out.append(ch)
            }
            i++
        }

        maybeEmitCaret(source.length)
        return out.toString()
    }

    /**
     * 零宽高光标锚点，绝不引入 `\mathord{}` 等参与 KaTeX 盒模型高度计算的元素，
     * 避免撑大 `\left( \right)` 括号或造成左右括号不对称。
     */
    const val CARET_ANCHOR = "\\htmlId{ime-caret-anchor}{}"

    private fun isBareAtomStart(s: String, idx: Int): Boolean {
        val c = s[idx]
        return c.isLetterOrDigit() || c == '\\'
    }

    private fun findSingleBareAtomEnd(s: String, start: Int): Int {
        if (s[start] == '\\') {
            var k = start + 1
            while (k < s.length && LatexRegistry.isAsciiLetter(s[k])) k++
            return if (k == start + 1 && k < s.length) k + 1 else k
        }
        return start + 1
    }

    private fun isBareScriptFollower(source: String, index: Int): Boolean {
        var k = index - 1
        while (k >= 0 && source[k] == ' ') k--
        if (k < 0) return false
        if (source[k] != '^' && source[k] != '_') return false
        return !LatexRegistry.isEscaped(source, k)
    }

    /** 查找所有 `\begin{env}`、`\\end{env}` 与 [RAW_FIRST_ARG_CMDS] 的受保护 `{...}` 区间。 */
    private fun findProtectedArgBraceRanges(source: String): List<IntRange> {
        val result = ArrayList<IntRange>()
        var i = 0
        while (i < source.length) {
            if (source[i] == '\\' && !LatexRegistry.isEscaped(source, i)) {
                var end = i + 1
                while (end < source.length && LatexRegistry.isAsciiLetter(source[end])) {
                    end++
                }
                val cmd = source.substring(i, end)
                if ((cmd == "\\begin" || cmd == "\\end" || cmd in LatexRegistry.RAW_FIRST_ARG_CMDS) &&
                    end < source.length && source[end] == '{'
                ) {
                    val braceClose = source.indexOf('}', end + 1)
                    if (braceClose > end) {
                        result.add(end..braceClose)
                        i = braceClose + 1
                        continue
                    }
                }
            }
            i++
        }
        return result
    }

    /**
     * 判断当前源码在 KaTeX 报错时对应的编辑阶段（仅作前端降级提示分类，不拦截正常渲染）。
     */
    fun classifyPendingState(source: String, cursor: Int = source.length): PendingState {
        if (source.isEmpty()) return PendingState.COMPLETE
        val safeCursor = cursor.coerceIn(0, source.length)
        if (findIncompleteCommandToken(source, safeCursor) != null) {
            return PendingState.INCOMPLETE_COMMAND
        }
        if (hasUnclosedSyntax(source)) {
            return PendingState.UNCLOSED_SYNTAX
        }
        return PendingState.COMPLETE
    }

    /**
     * 生成用于在 KaTeX 解析尚未通过时展示的状态胶囊短提示。
     */
    fun pendingStatusHint(
        source: String,
        cursor: Int = source.length,
        english: Boolean = false
    ): String {
        val safeCursor = cursor.coerceIn(0, source.length)
        val token = findIncompleteCommandToken(source, safeCursor)
        if (token != null) {
            return if (english) {
                if (token.length <= 10) "Typing $token…" else "Typing cmd…"
            } else {
                if (token.length <= 10) "输入 $token…" else "输入命令中…"
            }
        }
        if (hasUnclosedSyntax(source)) {
            return if (english) "Unclosed…" else "等待闭合…"
        }
        return if (english) "Incomplete" else "语法待完善"
    }

    private fun findIncompleteCommandToken(source: String, cursor: Int): String? {
        if (cursor <= 0) return null
        var k = cursor - 1
        while (k >= 0 && LatexRegistry.isAsciiLetter(source[k])) {
            k--
        }
        if (k < 0 || source[k] != '\\' || LatexRegistry.isEscaped(source, k)) return null
        if (k + 1 == cursor) {
            return "\\"
        }
        var end = cursor
        while (end < source.length && LatexRegistry.isAsciiLetter(source[end])) {
            end++
        }
        return source.substring(k, end)
    }

    private fun hasUnclosedSyntax(source: String): Boolean {
        var braceDepth = 0
        var leftCount = 0
        var rightCount = 0
        val envStack = ArrayDeque<String>()
        var openSqrtOpt = false

        var i = 0
        while (i < source.length) {
            val ch = source[i]
            if (ch == '\\' && !LatexRegistry.isEscaped(source, i)) {
                if (i + 1 < source.length && LatexRegistry.isAsciiLetter(source[i + 1])) {
                    var end = i + 1
                    while (end < source.length && LatexRegistry.isAsciiLetter(source[end])) end++
                    val cmd = source.substring(i, end)
                    when (cmd) {
                        "\\left" -> leftCount++
                        "\\right" -> rightCount++
                        "\\sqrt" -> {
                            var p = end
                            while (p < source.length && source[p] == ' ') p++
                            if (p < source.length && source[p] == '[') {
                                openSqrtOpt = true
                            }
                        }
                        "\\begin" -> {
                            if (end < source.length && source[end] == '{') {
                                val close = source.indexOf('}', end + 1)
                                if (close > end) {
                                    envStack.addLast(source.substring(end + 1, close))
                                    i = close + 1
                                    continue
                                }
                            }
                        }
                        "\\end" -> {
                            if (end < source.length && source[end] == '{') {
                                val close = source.indexOf('}', end + 1)
                                if (close > end) {
                                    val name = source.substring(end + 1, close)
                                    if (envStack.isNotEmpty() && envStack.last() == name) {
                                        envStack.removeLast()
                                    }
                                    i = close + 1
                                    continue
                                }
                            }
                        }
                    }
                    i = end
                    continue
                }
                i += 2
                continue
            }

            if (ch == '{' && !LatexRegistry.isEscaped(source, i)) {
                braceDepth++
            } else if (ch == '}' && !LatexRegistry.isEscaped(source, i)) {
                if (braceDepth > 0) braceDepth--
            } else if (openSqrtOpt && ch == ']') {
                openSqrtOpt = false
            }
            i++
        }

        if (braceDepth != 0 || leftCount != rightCount || envStack.isNotEmpty() || openSqrtOpt) {
            return true
        }

        var tail = source.length - 1
        while (tail >= 0 && source[tail] == ' ') tail--
        if (tail >= 0 && (source[tail] == '^' || source[tail] == '_') && !LatexRegistry.isEscaped(source, tail)) {
            return true
        }
        return false
    }

    private fun collectEmptySlots(
        source: String,
        cursor: Int,
        envNameRanges: List<IntRange>,
        verbRanges: List<IntRange>
    ): List<EmptySlot> {
        val slots = ArrayList<EmptySlot>()

        // 1. 收集普通空花括号 {}（中间全为空白）
        var i = 0
        while (i < source.length) {
            if (source[i] == '{' && !LatexRegistry.isEscaped(source, i)) {
                val inProtected = envNameRanges.any { i in it } || verbRanges.any { i in it }
                if (!inProtected) {
                    var j = i + 1
                    while (j < source.length && source[j] == ' ') j++
                    if (j < source.length && source[j] == '}') {
                        val active = cursor > i && cursor <= j
                        slots.add(
                            EmptySlot(
                                replaceStart = i,
                                replaceEnd = j + 1,
                                wrapBraces = true,
                                defaultPos = i + 1,
                                isActive = active,
                                activePos = cursor
                            )
                        )
                        i = j + 1
                        continue
                    }
                }
            }
            i++
        }

        // 2. 收集矩阵/多行环境中的空白单元格
        val envs = findMatrixEnvs(source)
        for (env in envs) {
            val cellRanges = splitTopLevelCells(source, env.bodyStart, env.bodyEnd)
            for (cell in cellRanges) {
                val text = source.substring(cell.first, cell.last + 1)
                if (text.isBlank()) {
                    // 避免与已被普通空花括号消费的区间冲突
                    val overlaps = slots.any {
                        cell.first < it.replaceEnd && (cell.last + 1) > it.replaceStart
                    } || verbRanges.any {
                        cell.first <= it.last && cell.last >= it.first
                    }
                    if (!overlaps) {
                        val cellStart = cell.first
                        val cellEnd = cell.last + 1
                        val defaultPos = when {
                            cellEnd - cellStart >= 2 && source[cellStart] == ' ' -> cellStart + 1
                            else -> cellStart
                        }
                        val active = cursor in cellStart..cellEnd
                        slots.add(
                            EmptySlot(
                                replaceStart = cellStart,
                                replaceEnd = cellEnd,
                                wrapBraces = false,
                                defaultPos = defaultPos,
                                isActive = active,
                                activePos = cursor
                            )
                        )
                    }
                }
            }
        }

        slots.sortBy { it.replaceStart }
        return slots
    }

    private fun findMatrixEnvs(source: String): List<MatrixEnvSpan> {
        val result = ArrayList<MatrixEnvSpan>()
        val stack = ArrayDeque<Pair<String, Int>>()
        var i = 0
        while (i < source.length) {
            if (source.startsWith("\\begin{", i) && !LatexRegistry.isEscaped(source, i)) {
                val close = source.indexOf('}', i + 7)
                if (close > i + 7) {
                    val env = source.substring(i + 7, close)
                    stack.addLast(env to (close + 1))
                    i = close + 1
                    continue
                }
            }
            if (source.startsWith("\\end{", i) && !LatexRegistry.isEscaped(source, i)) {
                val close = source.indexOf('}', i + 5)
                if (close > i + 5) {
                    val env = source.substring(i + 5, close)
                    if (stack.isNotEmpty() && stack.last().first == env) {
                        val (_, bodyStart) = stack.removeLast()
                        if (env in LatexRegistry.MATRIX_ENVS && bodyStart <= i) {
                            result.add(MatrixEnvSpan(env, bodyStart, i))
                        }
                    }
                    i = close + 1
                    continue
                }
            }
            i++
        }
        return result
    }

    private fun splitTopLevelCells(source: String, start: Int, end: Int): List<IntRange> {
        if (end < start) return emptyList()
        val cells = ArrayList<IntRange>()
        var braceDepth = 0
        var envDepth = 0
        var cellStart = start
        var i = start
        while (i < end) {
            if (source.startsWith("\\begin{", i) && !LatexRegistry.isEscaped(source, i)) {
                envDepth++
                val c = source.indexOf('}', i + 7)
                if (c in (i + 7) until end) {
                    i = c + 1
                    continue
                }
            } else if (source.startsWith("\\end{", i) && !LatexRegistry.isEscaped(source, i)) {
                if (envDepth > 0) envDepth--
                val c = source.indexOf('}', i + 5)
                if (c in (i + 5) until end) {
                    i = c + 1
                    continue
                }
            } else if (source[i] == '{' && !LatexRegistry.isEscaped(source, i)) {
                braceDepth++
            } else if (source[i] == '}' && !LatexRegistry.isEscaped(source, i)) {
                if (braceDepth > 0) braceDepth--
            } else if (braceDepth == 0 && envDepth == 0) {
                if (source[i] == '&' && !LatexRegistry.isEscaped(source, i)) {
                    if (i - 1 >= cellStart) {
                        cells.add(cellStart..(i - 1))
                    } else {
                        // 相邻 '&&'，插入虚拟空范围不替换，只处理非零宽空白单元格
                    }
                    cellStart = i + 1
                } else if (i + 1 < end && source[i] == '\\' && source[i + 1] == '\\' && !LatexRegistry.isEscaped(source, i)) {
                    if (i - 1 >= cellStart) {
                        cells.add(cellStart..(i - 1))
                    }
                    cellStart = i + 2
                    i += 2
                    continue
                }
            }
            i++
        }
        if (end - 1 >= cellStart) {
            cells.add(cellStart..(end - 1))
        }
        return cells
    }

    /** 判断光标是否停留在若注入标记就会破坏 LaTeX 语法的敏感区间。 */
    private fun isCaretInSensitivePosition(
        source: String,
        cursor: Int,
        envNameRanges: List<IntRange>,
        verbRanges: List<IntRange>
    ): Boolean {
        // 0. \verb / \verb* 字面量内部禁止注入锚点
        if (verbRanges.any { cursor in (it.first + 1)..it.last }) return true

        // 1. \begin{...} / \end{...} 环境名内部
        if (envNameRanges.any { cursor in (it.first + 1)..it.last }) return true

        // 2. 多参数结构命令的参数括号衔接处（如 \frac{a}|{b} 或 \sqrt[3]|{x}），避免拆散参数
        if (cursor > 0 && cursor < source.length) {
            val prev = source[cursor - 1]
            val next = source[cursor]
            if ((prev == '}' || prev == ']') && next == '{') return true
        }

        // 3. 角标边界：^/_ 与 { 之间，或底数/角标后紧接 ^/_ 之前（防止报错及拆散上下限）
        var nextNonSpace = cursor
        while (nextNonSpace < source.length && source[nextNonSpace] == ' ') nextNonSpace++
        if (nextNonSpace < source.length) {
            val nextCh = source[nextNonSpace]
            if (cursor > 0 && (nextCh == '^' || nextCh == '_') && !LatexRegistry.isEscaped(source, nextNonSpace)) {
                return true
            }
            if (nextCh == '{' && !LatexRegistry.isEscaped(source, nextNonSpace)) {
                var prevNonSpace = cursor - 1
                while (prevNonSpace >= 0 && source[prevNonSpace] == ' ') prevNonSpace--
                if (prevNonSpace >= 0 &&
                    (source[prevNonSpace] == '^' || source[prevNonSpace] == '_') &&
                    !LatexRegistry.isEscaped(source, prevNonSpace)
                ) {
                    return true
                }
            }
        }

        // 4. \command 命令字母内部（例如 \fr|ac 或刚敲完 \fr|）
        if (cursor > 0) {
            var k = cursor - 1
            while (k >= 0 && LatexRegistry.isAsciiLetter(source[k])) k--
            if (k >= 0 && source[k] == '\\' && !LatexRegistry.isEscaped(source, k)) {
                // 刚好在 `\cmd` 字母序列内部或刚敲完未加空格的命令尾部（后面还是字母）
                if (cursor < source.length && LatexRegistry.isAsciiLetter(source[cursor])) return true
                // 正在敲尚未完整/紧跟非分隔符的命令尾巴（如 \f|）且前面仅是反斜杠前缀
                if (cursor - k >= 1 && k + 1 == cursor) return true // 刚敲完单个 '\'
            }
            // 光标正处于结构性命令（\frac, \sqrt 等）与其参数花括号之间
            for (cmd in LatexRegistry.STRUCTURAL_CMDS) {
                val start = cursor - cmd.length
                if (start >= 0 && source.startsWith(cmd, start) && !LatexRegistry.isEscaped(source, start)) {
                    return true
                }
            }
        }
        return false
    }

    private fun isInSortedRanges(ranges: List<IntRange>, index: Int): Boolean {
        for (range in ranges) {
            if (index < range.first) return false
            if (index in range) return true
        }
        return false
    }

    private fun findVerbRanges(source: String): List<IntRange> {
        val ranges = ArrayList<IntRange>()
        var i = 0
        while (i < source.length) {
            if (LatexRegistry.matchesCommandAt(source, i, "\\verb")) {
                var delimIdx = i + 5
                if (delimIdx < source.length && source[delimIdx] == '*') {
                    delimIdx++
                }
                if (delimIdx < source.length) {
                    val delim = source[delimIdx]
                    if (!LatexRegistry.isAsciiLetter(delim) && delim != '\n' && delim != '\r') {
                        val close = source.indexOf(delim, delimIdx + 1)
                        val endInclusive = if (close > delimIdx) close else source.length - 1
                        ranges.add(i..endInclusive)
                        i = endInclusive + 1
                        continue
                    }
                }
            }
            i++
        }
        return ranges
    }

    private fun findCommandBodyRanges(source: String, prefixes: Array<String>): List<IntRange> {
        val ranges = ArrayList<IntRange>()
        var i = 0
        while (i < source.length) {
            if (source[i] == '\\' && !LatexRegistry.isEscaped(source, i)) {
                var matchedPrefix: String? = null
                for (p in prefixes) {
                    if (source.startsWith(p, i)) {
                        matchedPrefix = p
                        break
                    }
                }
                if (matchedPrefix != null) {
                    val bodyStart = i + matchedPrefix.length
                    var depth = 1
                    var k = bodyStart
                    while (k < source.length && depth > 0) {
                        if (source[k] == '{' && !LatexRegistry.isEscaped(source, k)) depth++
                        else if (source[k] == '}' && !LatexRegistry.isEscaped(source, k)) depth--
                        k++
                    }
                    val bodyEndExclusive = if (depth == 0) k - 1 else source.length
                    if (bodyStart < bodyEndExclusive) {
                        ranges.add(bodyStart until bodyEndExclusive)
                    }
                    i = k
                    continue
                }
            }
            i++
        }
        return ranges
    }
}
