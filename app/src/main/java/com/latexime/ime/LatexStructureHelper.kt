package com.latexime.ime

/**
 * 数学结构上下文识别与结构化编辑引擎：
 *
 * - 矩阵 / 分段 / 多行环境（pmatrix / bmatrix / vmatrix / Bmatrix / matrix / cases / aligned）：
 *   支持动态增删行列、上下跳行、一键切换括号样式、生成任意 m×n 模板；
 * - 大算子（\int / \iint / \iiint / \oint / \sum / \prod / \lim）：
 *   支持上下限跳槽/补全、预设上下限、追加微分算子 `\,dx`；
 * - 根号（\sqrt）：支持补全/跳转根次 `[n]`；
 * - 智能包裹前一项：敲完 `x` / `2x` / `(a+b)` 后点分式/根号/饰符键自动将其吞入模板参数。
 */
object LatexStructureHelper {

    data class EditResult(val text: String, val cursor: Int)

    sealed class StructureContext {
        data class MatrixContext(
            val env: String,
            val envStart: Int,
            val envEnd: Int,
            val bodyStart: Int,
            val bodyEnd: Int,
            val rows: List<List<IntRange>>,
            val rowIndex: Int,
            val colIndex: Int
        ) : StructureContext() {
            val rowCount: Int get() = rows.size
            val colCount: Int get() = rows.maxOfOrNull { it.size } ?: 1
            val supportsColumnOps: Boolean get() = env !in LatexRegistry.NON_COLUMN_MATRIX_ENVS
        }

        data class BigOpContext(
            val op: String,
            val opStart: Int,
            val opEnd: Int,
            val spanEnd: Int,
            val subContentRange: IntRange?,
            val supContentRange: IntRange?
        ) : StructureContext()

        data class SqrtContext(
            val cmdStart: Int,
            val indexRange: IntRange?,
            val bodyRange: IntRange
        ) : StructureContext()
    }

    private const val A = LatexBuffer.ANCHOR

    /** 二元包裹模板（如分式/二项式）：优先把前一项放入第一对 `{}`，光标落入第二对 `{}`。 */
    private val BINARY_WRAP_PREFIXES = mapOf(
        "\\frac{$A}{}" to "\\frac",
        "\\dfrac{$A}{}" to "\\dfrac",
        "\\tfrac{$A}{}" to "\\tfrac",
        "\\binom{$A}{}" to "\\binom"
    )

    /** 一元包裹模板（如根号/矢量/帽子/方框）：将前一项放入 `{}`，光标落到闭合 `}` 之后。 */
    private val UNARY_WRAP_TEMPLATES = setOf(
        "\\sqrt{$A}",
        "\\sqrt[3]{$A}",
        "\\overline{$A}",
        "\\underline{$A}",
        "\\vec{$A}",
        "\\hat{$A}",
        "\\tilde{$A}",
        "\\dot{$A}",
        "\\ddot{$A}",
        "\\boxed{$A}"
    )

    // =====================================================================
    // 上下文检测
    // =====================================================================

    fun detectContext(text: String, cursor: Int): StructureContext? {
        if (text.isEmpty()) return null
        val c = cursor.coerceIn(0, text.length)
        val bigOp = detectBigOp(text, c)
        val sqrt = detectSqrt(text, c)
        val matrix = detectMatrix(text, c)

        val candidates = ArrayList<Pair<StructureContext, Int>>(3)
        if (bigOp != null) {
            val end = maxOf(bigOp.spanEnd, c)
            candidates.add(bigOp to (end - bigOp.opStart))
        }
        if (sqrt != null) {
            candidates.add(sqrt to ((sqrt.bodyRange.last + 1) - sqrt.cmdStart))
        }
        if (matrix != null) {
            candidates.add(matrix to (matrix.envEnd - matrix.envStart))
        }
        return candidates.minByOrNull { it.second }?.first
    }

    private fun detectBigOp(text: String, cursor: Int): StructureContext.BigOpContext? {
        var best: StructureContext.BigOpContext? = null
        var i = 0
        while (i < text.length) {
            if (text[i] == '\\' && !LatexRegistry.isEscaped(text, i)) {
                val op = LatexRegistry.EDITABLE_BIG_OPS_DESC.firstOrNull { cand ->
                    text.startsWith(cand, i) &&
                        (i + cand.length >= text.length || !LatexRegistry.isAsciiLetter(text[i + cand.length]))
                }
                if (op != null) {
                    val opEnd = i + op.length
                    var pos = opEnd
                    var subContent: IntRange? = null
                    var supContent: IntRange? = null
                    var lastEnd = opEnd

                    repeat(2) {
                        val afterSpace = skipSpaces(text, lastEnd)
                        if (afterSpace < text.length && (text[afterSpace] == '_' || text[afterSpace] == '^')) {
                            val isSub = text[afterSpace] == '_'
                            val argStart = skipSpaces(text, afterSpace + 1)
                            val parsed = parseScriptArgument(text, argStart)
                            if (parsed != null) {
                                if (isSub && subContent == null) subContent = parsed.first
                                if (!isSub && supContent == null) supContent = parsed.first
                                lastEnd = parsed.second
                                pos = lastEnd
                            }
                        }
                    }

                    // spanEnd 指向算子或角标末尾（不含尾随空格），trailingGrace 允许落在紧随其后的单个空格后
                    val spanEnd = pos.coerceAtLeast(opEnd)
                    val trailingGrace = if (spanEnd < text.length && text[spanEnd] == ' ') {
                        spanEnd + 1
                    } else {
                        spanEnd
                    }

                    val inIntegralBody = isIntegralOp(op) &&
                        cursor > trailingGrace &&
                        canStayInIntegralBody(text, trailingGrace, cursor)

                    if (cursor in i..trailingGrace || inIntegralBody) {
                        best = StructureContext.BigOpContext(
                            op = op,
                            opStart = i,
                            opEnd = opEnd,
                            spanEnd = spanEnd,
                            subContentRange = subContent,
                            supContentRange = supContent
                        )
                    }
                    i = opEnd
                    continue
                }
            }
            i++
        }
        return best
    }

    private fun isIntegralOp(op: String): Boolean = op in LatexRegistry.INTEGRAL_OPS

    /**
     * 积分算子后方写入被积函数期间保持上下文条激活，一旦出现顶层 `&`/`\\`/`=`、
     * 越出外层 `}`，或已追加 `\,d` 微分算子则自动退出积分上下文。
     */
    private fun canStayInIntegralBody(text: String, start: Int, cursor: Int): Boolean {
        if (start >= cursor || cursor > text.length) return false
        val body = text.substring(start, cursor)
        if (body.contains("\\,d")) return false

        var braceDepth = 0
        var i = start
        while (i < cursor) {
            val c = text[i]
            if (c == '{' && !LatexRegistry.isEscaped(text, i)) {
                braceDepth++
            } else if (c == '}' && !LatexRegistry.isEscaped(text, i)) {
                braceDepth--
                if (braceDepth < 0) return false
            } else if (braceDepth == 0) {
                if ((c == '&' || c == '=') && !LatexRegistry.isEscaped(text, i)) return false
                if (c == '\\' && i + 1 < cursor && text[i + 1] == '\\' && !LatexRegistry.isEscaped(text, i)) {
                    return false
                }
            }
            i++
        }
        return true
    }

    private fun detectSqrt(text: String, cursor: Int): StructureContext.SqrtContext? {
        var best: StructureContext.SqrtContext? = null
        var i = 0
        while (i < text.length) {
            if (text.startsWith("\\sqrt", i) && !LatexRegistry.isEscaped(text, i) &&
                (i + 5 >= text.length || !LatexRegistry.isAsciiLetter(text[i + 5]))
            ) {
                var pos = skipSpaces(text, i + 5)
                var indexRange: IntRange? = null
                if (pos < text.length && text[pos] == '[') {
                    val closeBracket = text.indexOf(']', pos + 1)
                    if (closeBracket > pos) {
                        indexRange = (pos + 1) until closeBracket
                        pos = skipSpaces(text, closeBracket + 1)
                    }
                }
                if (pos < text.length && text[pos] == '{') {
                    val closeBrace = findMatchingBrace(text, pos)
                    if (closeBrace > pos && cursor in i..(closeBrace + 1)) {
                        best = StructureContext.SqrtContext(
                            cmdStart = i,
                            indexRange = indexRange,
                            bodyRange = (pos + 1) until closeBrace
                        )
                    }
                }
                i += 5
                continue
            }
            i++
        }
        return best
    }

    private fun detectMatrix(text: String, cursor: Int): StructureContext.MatrixContext? {
        val stack = ArrayDeque<Triple<String, Int, Int>>() // env, envStart, bodyStart
        var best: StructureContext.MatrixContext? = null
        var i = 0
        while (i < text.length) {
            if (text.startsWith("\\begin{", i) && !LatexRegistry.isEscaped(text, i)) {
                val close = text.indexOf('}', i + 7)
                if (close > i + 7) {
                    val env = text.substring(i + 7, close)
                    stack.addLast(Triple(env, i, close + 1))
                    i = close + 1
                    continue
                }
            }
            if (text.startsWith("\\end{", i) && !LatexRegistry.isEscaped(text, i)) {
                val close = text.indexOf('}', i + 5)
                if (close > i + 5) {
                    val env = text.substring(i + 5, close)
                    if (stack.isNotEmpty() && stack.last().first == env) {
                        val (_, envStart, bodyStart) = stack.removeLast()
                        val envEnd = close + 1
                        if (env in LatexRegistry.MATRIX_ENVS && cursor in bodyStart..i &&
                            (best == null || (envEnd - envStart) < (best.envEnd - best.envStart))
                        ) {
                            val rows = parseMatrixCells(text, bodyStart, i)
                            val (rIdx, cIdx) = locateCursorInMatrix(rows, cursor)
                            best = StructureContext.MatrixContext(
                                env = env,
                                envStart = envStart,
                                envEnd = envEnd,
                                bodyStart = bodyStart,
                                bodyEnd = i,
                                rows = rows,
                                rowIndex = rIdx,
                                colIndex = cIdx
                            )
                        }
                    }
                    i = close + 1
                    continue
                }
            }
            i++
        }
        return best
    }

    // =====================================================================
    // 矩阵编辑操作
    // =====================================================================

    fun buildMatrixTemplate(env: String, rows: Int, cols: Int): String {
        val r = rows.coerceIn(1, 6)
        val c = cols.coerceIn(1, 6)
        return buildString {
            append("\\begin{").append(env).append("} ")
            for (ri in 0 until r) {
                for (ci in 0 until c) {
                    if (ri == 0 && ci == 0) append(A)
                    if (ci < c - 1) append(" & ")
                }
                if (ri < r - 1) append(" \\\\ ")
            }
            append(" \\end{").append(env).append("}")
        }
    }

    fun addMatrixRowBelow(text: String, cursor: Int): EditResult? {
        val ctx = detectMatrix(text, cursor) ?: return null
        val targetRow = ctx.rows[ctx.rowIndex]
        val rowEnd = targetRow.last().last + 1
        val cols = ctx.colCount.coerceAtLeast(1)
        val newRowContent = buildString {
            append(" \\\\ ")
            repeat(cols - 1) { append(" & ") }
        }
        val nextText = StringBuilder(text).insert(rowEnd, newRowContent).toString()
        val nextCursor = rowEnd + 4 // 落在 " \\\\ " 之后的第一格
        return EditResult(nextText, nextCursor.coerceIn(0, nextText.length))
    }

    fun addMatrixColRight(text: String, cursor: Int): EditResult? {
        val ctx = detectMatrix(text, cursor) ?: return null
        if (!ctx.supportsColumnOps) return null

        val insertPositions = ArrayList<Pair<Int, Boolean>>(ctx.rows.size)
        for (ri in ctx.rows.indices) {
            val row = ctx.rows[ri]
            val targetIdx = ctx.colIndex.coerceAtMost(row.lastIndex)
            val pos = row[targetIdx].last + 1
            insertPositions.add(pos to (ri == ctx.rowIndex))
        }

        val sb = StringBuilder(text)
        var newCursor = cursor
        // 从后往前插入，防止前面行偏移变化；若在当前行之前的行插入了分隔符，同步累加 newCursor 偏移
        for (ri in insertPositions.indices.reversed()) {
            val (pos, isCurrentRow) = insertPositions[ri]
            sb.insert(pos, " & ")
            if (isCurrentRow) {
                newCursor = pos + 3
            } else if (ri < ctx.rowIndex) {
                newCursor += 3
            }
        }
        return EditResult(sb.toString(), newCursor.coerceIn(0, sb.length))
    }

    fun removeMatrixRow(text: String, cursor: Int): EditResult? {
        val ctx = detectMatrix(text, cursor) ?: return null
        if (ctx.rowCount <= 1) return null

        val row = ctx.rows[ctx.rowIndex]
        val rowStart = row.first().first
        val rowEnd = row.last().last + 1

        val removeStart: Int
        val removeEnd: Int
        if (ctx.rowIndex < ctx.rowCount - 1) {
            // 删当前行连带后面的 '\\'
            val nextRowStart = ctx.rows[ctx.rowIndex + 1].first().first
            removeStart = rowStart
            removeEnd = nextRowStart
        } else {
            // 最后一行：删前面的 '\\' 连带当前行；若前一行末尾与 \end{...} 之间缺少空格，保留末尾空格防止粘连
            val prevRowEnd = ctx.rows[ctx.rowIndex - 1].last().last + 1
            removeStart = prevRowEnd
            val prevHasTrailingSpace = prevRowEnd > 0 && text[prevRowEnd - 1] == ' '
            val curHasTrailingSpace = rowEnd > prevRowEnd && text[rowEnd - 1] == ' '
            removeEnd = if (!prevHasTrailingSpace && curHasTrailingSpace) rowEnd - 1 else rowEnd
        }

        val nextText = StringBuilder(text).delete(removeStart, removeEnd).toString()
        val targetCursor = if (ctx.rowIndex < ctx.rowCount - 1) {
            removeStart
        } else {
            ctx.rows[ctx.rowIndex - 1].first().first
        }
        return EditResult(nextText, targetCursor.coerceIn(0, nextText.length))
    }

    fun removeMatrixCol(text: String, cursor: Int): EditResult? {
        val ctx = detectMatrix(text, cursor) ?: return null
        if (!ctx.supportsColumnOps || ctx.colCount <= 1) return null

        val deletions = ArrayList<IntRange>()
        for (row in ctx.rows) {
            if (ctx.colIndex >= row.size) continue
            val cell = row[ctx.colIndex]
            val cellStart = cell.first
            val cellEnd = cell.last + 1
            if (ctx.colIndex < row.lastIndex) {
                val nextCellStart = row[ctx.colIndex + 1].first
                val delStart = if (
                    ctx.colIndex == 0 &&
                    cellStart < cellEnd &&
                    text[cellStart] == ' ' &&
                    (nextCellStart >= ctx.bodyEnd || text[nextCellStart] != ' ')
                ) {
                    cellStart + 1
                } else {
                    cellStart
                }
                deletions.add(delStart until nextCellStart)
            } else if (ctx.colIndex > 0) {
                val prevCellEnd = row[ctx.colIndex - 1].last + 1
                val prevHasTrailingSpace = prevCellEnd > 0 && text[prevCellEnd - 1] == ' '
                val curHasTrailingSpace = cellEnd > prevCellEnd && text[cellEnd - 1] == ' '
                val delEnd = if (!prevHasTrailingSpace && curHasTrailingSpace) cellEnd - 1 else cellEnd
                deletions.add(prevCellEnd until delEnd)
            }
        }
        if (deletions.isEmpty()) return null

        val sb = StringBuilder(text)
        var nextCursor = cursor
        for (range in deletions.sortedByDescending { it.first }) {
            val len = range.last - range.first + 1
            if (nextCursor > range.last + 1) {
                nextCursor -= len
            } else if (nextCursor in range.first..(range.last + 1)) {
                nextCursor = range.first
            }
            sb.delete(range.first, range.last + 1)
        }
        return EditResult(sb.toString(), nextCursor.coerceIn(0, sb.length))
    }

    fun cycleMatrixEnv(text: String, cursor: Int): EditResult? {
        val ctx = detectMatrix(text, cursor) ?: return null
        val idx = LatexRegistry.MATRIX_CYCLE_ORDER.indexOf(ctx.env)
        val nextEnv = if (idx >= 0) {
            LatexRegistry.MATRIX_CYCLE_ORDER[(idx + 1) % LatexRegistry.MATRIX_CYCLE_ORDER.size]
        } else {
            LatexRegistry.MATRIX_CYCLE_ORDER.first()
        }
        if (nextEnv == ctx.env) return null

        val beginNameStart = ctx.envStart + 7 // "\begin{".length
        val beginNameEnd = beginNameStart + ctx.env.length
        val endNameStart = ctx.bodyEnd + 5  // "\end{".length
        val endNameEnd = endNameStart + ctx.env.length

        val sb = StringBuilder(text)
        sb.replace(endNameStart, endNameEnd, nextEnv)
        sb.replace(beginNameStart, beginNameEnd, nextEnv)

        val delta = nextEnv.length - ctx.env.length
        val nextCursor = (cursor + delta).coerceIn(0, sb.length)
        return EditResult(sb.toString(), nextCursor)
    }

    fun moveMatrixCellVertical(text: String, cursor: Int, deltaRow: Int): Int? {
        val ctx = detectMatrix(text, cursor) ?: return null
        val targetRowIdx = ctx.rowIndex + deltaRow
        if (targetRowIdx !in ctx.rows.indices) return null
        val targetRow = ctx.rows[targetRowIdx]
        val targetCol = ctx.colIndex.coerceIn(0, targetRow.lastIndex)
        return cellDefaultCursor(text, targetRow[targetCol])
    }

    // =====================================================================
    // 大算子（积分 / 求和 / 连乘 / 极限）与根号操作
    // =====================================================================

    fun focusOrAddSub(text: String, cursor: Int): EditResult? {
        val ctx = detectBigOp(text, cursor) ?: return null
        ctx.subContentRange?.let { range ->
            return EditResult(text, (range.last + 1).coerceIn(0, text.length))
        }
        val insertPos = ctx.opEnd
        val nextText = StringBuilder(text).insert(insertPos, "_{}").toString()
        return EditResult(nextText, insertPos + 2)
    }

    fun focusOrAddSup(text: String, cursor: Int): EditResult? {
        val ctx = detectBigOp(text, cursor) ?: return null
        ctx.supContentRange?.let { range ->
            return EditResult(text, (range.last + 1).coerceIn(0, text.length))
        }
        val insertPos = ctx.spanEnd
        val nextText = StringBuilder(text).insert(insertPos, "^{}").toString()
        return EditResult(nextText, insertPos + 2)
    }

    fun applyBigOpPreset(text: String, cursor: Int, sub: String, sup: String?): EditResult? {
        val ctx = detectBigOp(text, cursor) ?: return null
        val scriptBuilder = StringBuilder()
        if (sub.isNotEmpty()) {
            scriptBuilder.append("_{").append(sub).append('}')
        }
        if (!sup.isNullOrEmpty()) {
            scriptBuilder.append("^{").append(sup).append('}')
        }
        val hasTrailingSpace = ctx.spanEnd < text.length && text[ctx.spanEnd] == ' '
        if (!hasTrailingSpace) {
            scriptBuilder.append(' ')
        }
        val replacement = scriptBuilder.toString()
        val nextText = StringBuilder(text)
            .replace(ctx.opEnd, ctx.spanEnd, replacement)
            .toString()
        val nextCursor = ctx.opEnd + replacement.length + if (hasTrailingSpace) 1 else 0
        return EditResult(nextText, nextCursor.coerceIn(0, nextText.length))
    }

    fun appendDifferential(text: String, cursor: Int, variable: String): EditResult? {
        val ctx = detectBigOp(text, cursor)
        val insertPos = if (ctx != null && cursor < ctx.spanEnd) {
            ctx.spanEnd
        } else {
            cursor.coerceIn(0, text.length)
        }
        val diff = "\\,d$variable "
        val nextText = StringBuilder(text).insert(insertPos, diff).toString()
        return EditResult(nextText, insertPos + diff.length)
    }

    fun focusOrAddRootIndex(text: String, cursor: Int): EditResult? {
        val ctx = detectSqrt(text, cursor) ?: return null
        ctx.indexRange?.let { range ->
            return EditResult(text, (range.last + 1).coerceIn(0, text.length))
        }
        val insertPos = ctx.cmdStart + 5 // "\sqrt".length
        val nextText = StringBuilder(text).insert(insertPos, "[]").toString()
        return EditResult(nextText, insertPos + 1)
    }

    // =====================================================================
    // 智能包裹前一项
    // =====================================================================

    /**
     * 尝试用模板 [template] 包裹光标前紧邻的数学原子（例如敲完 `x` 或 `(a+b)` 后点分式/根号键）。
     * 无法匹配原子或非包裹模板时返回 null，由调用方回退至普通模板插入。
     */
    fun tryWrapTemplate(text: String, cursor: Int, template: String): EditResult? {
        if (cursor <= 0 || cursor > text.length) return null
        val isBinary = BINARY_WRAP_PREFIXES.containsKey(template)
        val isUnary = template in UNARY_WRAP_TEMPLATES
        if (!isBinary && !isUnary) return null

        val atomRange = findPrecedingAtomRange(text, cursor) ?: return null
        var inner = text.substring(atomRange.first, atomRange.last + 1).trimEnd()
        if (inner.isEmpty()) return null

        if (isBinary) {
            inner = unwrapOuterParensIfBalanced(inner)
            val cmdPrefix = BINARY_WRAP_PREFIXES.getValue(template)
            val replacement = "$cmdPrefix{$inner}{}"
            val nextText = StringBuilder(text)
                .replace(atomRange.first, cursor, replacement)
                .toString()
            val nextCursor = atomRange.first + cmdPrefix.length + 1 + inner.length + 2
            return EditResult(nextText, nextCursor.coerceIn(0, nextText.length))
        }

        val anchorIdx = template.indexOf(A)
        if (anchorIdx < 0) return null
        val left = template.substring(0, anchorIdx)
        val right = template.substring(anchorIdx + A.length)
        val replacement = left + inner + right
        val nextText = StringBuilder(text)
            .replace(atomRange.first, cursor, replacement)
            .toString()
        val nextCursor = atomRange.first + replacement.length
        return EditResult(nextText, nextCursor.coerceIn(0, nextText.length))
    }

    /**
     * 向前回溯一个可被整体包裹的 LaTeX 原子区间（含闭括号、命令、变量/数字及其附着角标）。
     */
    fun findPrecedingAtomRange(text: String, cursor: Int): IntRange? {
        if (cursor <= 0 || cursor > text.length) return null

        // 允许跳过命令后的单个尾随空格（如点符号键插入 `\alpha ` 后紧接着点分式），但排除大算子/运算符等
        var end = cursor - 1
        if (text[end] == ' ') {
            if (end == 0) return null
            val beforeSpace = findCommandStartEndingAt(text, end - 1) ?: return null
            val cmd = text.substring(beforeSpace, end)
            if (cmd in LatexRegistry.NON_WRAPPABLE_COMMANDS) return null
            return beforeSpace..(cursor - 1)
        }

        return scanAtomBackward(text, end)?.let { start -> start..end }
    }

    private fun scanAtomBackward(text: String, end: Int): Int? {
        if (end < 0) return null
        val ch = text[end]

        // 0. \left...\right<delim> 定界符包裹组（支持 ), ], |, \}, \|, . 等闭定界符）
        if (ch == ')' || ch == ']' || ch == '}' || ch == '|' || ch == '.') {
            val delimStart = if ((ch == '}' || ch == '|') && end > 0 &&
                text[end - 1] == '\\' && !LatexRegistry.isEscaped(text, end - 1)
            ) {
                end - 1
            } else {
                end
            }
            var beforeDelim = delimStart
            while (beforeDelim > 0 && text[beforeDelim - 1] == ' ') beforeDelim--
            if (beforeDelim >= 6 &&
                text.substring(beforeDelim - 6, beforeDelim) == "\\right" &&
                !LatexRegistry.isEscaped(text, beforeDelim - 6)
            ) {
                val rightStart = beforeDelim - 6
                val leftStart = findMatchingLeftBackward(text, rightStart) ?: return null
                return includePrecedingModifierAndScripts(text, leftStart)
            }
        }

        // 1. 闭合括号 / 花括号 / 方括号（可能是一条 \frac{a}{b} 或 \sqrt[3]{x} 的尾部）
        if ((ch == '}' || ch == ')' || ch == ']') && !LatexRegistry.isEscaped(text, end)) {
            val openChar = when (ch) {
                '}' -> '{'
                ')' -> '('
                else -> '['
            }
            var start = findMatchingOpenBackward(text, end, openChar, ch) ?: return null

            // 如果前面连着更多的花括号/方括号与命令（如 \frac{a}{b}、\sqrt[3]{x}）
            while (start > 0 && (text[start - 1] == '}' || text[start - 1] == ']')) {
                val prevClose = text[start - 1]
                val prevOpen = if (prevClose == '}') '{' else '['
                val prevStart = findMatchingOpenBackward(text, start - 1, prevOpen, prevClose) ?: break
                start = prevStart
            }

            // 若这一组括号前面紧贴反斜杠命令（非独立大算子，或本身附着于命令）
            val cmdStart = findCommandStartEndingAt(text, start - 1)
            if (cmdStart != null) {
                val cmd = text.substring(cmdStart, start)
                // \begin{...} / \end{...} 与不可包裹命令暂不作为简单原子向前拆包
                if (cmd == "\\end" || cmd == "\\begin" || cmd in LatexRegistry.NON_WRAPPABLE_COMMANDS) return null
                return cmdStart
            }

            // 如果是 ^{...} 或 _{...} 角标，必须连同底数整体吞入；若底数不可包裹（如 \sum_{k=1}^{\infty}），整体放弃包裹
            if (start > 0 && (text[start - 1] == '^' || text[start - 1] == '_') &&
                !LatexRegistry.isEscaped(text, start - 1)
            ) {
                return scanAtomBackward(text, start - 2)
            }

            // 裸括号组 (a+b) 或 {a+b}
            return start
        }

        // 2. 反斜杠命令结尾（如 \alpha, \pi；大算子/运算符/关系符不可作为分子被包裹）
        val cmdStart = findCommandStartEndingAt(text, end)
        if (cmdStart != null) {
            val cmd = text.substring(cmdStart, end + 1)
            if (cmd in LatexRegistry.NON_WRAPPABLE_COMMANDS) return null
            return cmdStart
        }

        // 3. 字母或数字：连续吞入数字/变量字母与紧附的单字符角标（如 2x, x^2, a_i）
        if (ch.isLetterOrDigit()) {
            var pos = end
            while (pos > 0) {
                val prev = text[pos - 1]
                when {
                    prev.isLetterOrDigit() -> {
                        // 如果前面紧跟着是反斜杠命令，检查是否允许吞入；不可包裹命令直接停在其后
                        val maybeCmd = findCommandStartEndingAt(text, pos - 1)
                        if (maybeCmd != null) {
                            val cmd = text.substring(maybeCmd, pos)
                            if (cmd !in LatexRegistry.NON_WRAPPABLE_COMMANDS) {
                                pos = maybeCmd
                            }
                            break
                        }
                        pos--
                    }
                    (prev == '^' || prev == '_') && !LatexRegistry.isEscaped(text, pos - 1) -> {
                        return scanAtomBackward(text, pos - 2)
                    }
                    else -> break
                }
            }
            return pos
        }

        return null
    }

    private fun includePrecedingModifierAndScripts(text: String, start: Int): Int? {
        if (start >= 2 && (text[start - 1] == '^' || text[start - 1] == '_') &&
            !LatexRegistry.isEscaped(text, start - 1)
        ) {
            return scanAtomBackward(text, start - 2)
        }
        return start
    }

    private fun unwrapOuterParensIfBalanced(expr: String): String {
        if (expr.length < 2 || expr.first() != '(' || expr.last() != ')') return expr
        var depth = 0
        for (i in expr.indices) {
            when (expr[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0 && i < expr.lastIndex) {
                        // 首字符 '(' 在末尾之前就已经闭合（如 "(a)+(b)"），不能剥离
                        return expr
                    }
                }
            }
        }
        return if (depth == 0) expr.substring(1, expr.lastIndex) else expr
    }

    // =====================================================================
    // 内部解析工具
    // =====================================================================

    private fun parseMatrixCells(text: String, bodyStart: Int, bodyEnd: Int): List<List<IntRange>> {
        val rows = ArrayList<List<IntRange>>()
        var currentRow = ArrayList<IntRange>()
        var cellStart = bodyStart
        var braceDepth = 0
        var envDepth = 0
        var i = bodyStart

        while (i < bodyEnd) {
            if (text.startsWith("\\begin{", i) && !LatexRegistry.isEscaped(text, i)) {
                envDepth++
                val c = text.indexOf('}', i + 7)
                if (c in (i + 7) until bodyEnd) {
                    i = c + 1
                    continue
                }
            } else if (text.startsWith("\\end{", i) && !LatexRegistry.isEscaped(text, i)) {
                if (envDepth > 0) envDepth--
                val c = text.indexOf('}', i + 5)
                if (c in (i + 5) until bodyEnd) {
                    i = c + 1
                    continue
                }
            } else if (text[i] == '{' && !LatexRegistry.isEscaped(text, i)) {
                braceDepth++
            } else if (text[i] == '}' && !LatexRegistry.isEscaped(text, i)) {
                if (braceDepth > 0) braceDepth--
            } else if (braceDepth == 0 && envDepth == 0) {
                if (text[i] == '&' && !LatexRegistry.isEscaped(text, i)) {
                    currentRow.add(cellStart until i)
                    cellStart = i + 1
                } else if (i + 1 < bodyEnd && text[i] == '\\' && text[i + 1] == '\\' &&
                    !LatexRegistry.isEscaped(text, i)
                ) {
                    currentRow.add(cellStart until i)
                    rows.add(currentRow)
                    currentRow = ArrayList()
                    cellStart = i + 2
                    i += 2
                    continue
                }
            }
            i++
        }
        currentRow.add(cellStart until bodyEnd)
        rows.add(currentRow)
        return rows
    }

    private fun locateCursorInMatrix(rows: List<List<IntRange>>, cursor: Int): Pair<Int, Int> {
        for (ri in rows.indices) {
            val row = rows[ri]
            for (ci in row.indices) {
                val cell = row[ci]
                if (cursor >= cell.first && cursor <= cell.last + 1) {
                    return ri to ci
                }
            }
        }
        for (ri in rows.indices) {
            val row = rows[ri]
            if (row.last().last + 1 < cursor &&
                (ri == rows.lastIndex || cursor < rows[ri + 1].first().first)
            ) {
                return ri to row.lastIndex
            }
        }
        return (rows.lastIndex.coerceAtLeast(0)) to 0
    }

    private fun cellDefaultCursor(text: String, cell: IntRange): Int {
        val start = cell.first
        val end = cell.last + 1
        if (start >= end) return start
        val raw = text.substring(start, end)
        if (raw.isBlank()) {
            return if (end - start >= 2 && text[start] == ' ') start + 1 else start
        }
        var p = end
        while (p > start && text[p - 1] == ' ') p--
        return p
    }

    /** 返回 `(contentRange, spanEnd)`。 */
    private fun parseScriptArgument(text: String, start: Int): Pair<IntRange, Int>? {
        if (start >= text.length) return null
        if (text[start] == '{') {
            val close = findMatchingBrace(text, start)
            if (close < 0) return null
            return ((start + 1) until close) to (close + 1)
        }
        if (text[start] == '\\') {
            var end = start + 1
            while (end < text.length && LatexRegistry.isAsciiLetter(text[end])) end++
            if (end == start + 1 && end < text.length) end++
            return (start until end) to end
        }
        return (start until (start + 1)) to (start + 1)
    }

    private fun findCommandStartEndingAt(text: String, end: Int): Int? {
        if (end < 0 || !LatexRegistry.isAsciiLetter(text[end])) return null
        var k = end
        while (k >= 0 && LatexRegistry.isAsciiLetter(text[k])) k--
        if (k >= 0 && text[k] == '\\' && !LatexRegistry.isEscaped(text, k)) return k
        return null
    }

    private fun findMatchingBrace(text: String, openIdx: Int): Int {
        var depth = 0
        for (i in openIdx until text.length) {
            if (text[i] == '{' && !LatexRegistry.isEscaped(text, i)) depth++
            else if (text[i] == '}' && !LatexRegistry.isEscaped(text, i)) {
                depth--
                if (depth == 0) return i
            }
        }
        return -1
    }

    private fun findMatchingOpenBackward(
        text: String,
        closeIdx: Int,
        openChar: Char,
        closeChar: Char
    ): Int? {
        var depth = 0
        for (i in closeIdx downTo 0) {
            if (text[i] == closeChar && !LatexRegistry.isEscaped(text, i)) depth++
            else if (text[i] == openChar && !LatexRegistry.isEscaped(text, i)) {
                depth--
                if (depth == 0) return i
            }
        }
        return null
    }

    private fun findMatchingLeftBackward(text: String, rightStart: Int): Int? {
        var depth = 1
        var i = rightStart - 1
        while (i >= 0) {
            if (LatexRegistry.matchesCommandAt(text, i, "\\right")) {
                depth++
            } else if (LatexRegistry.matchesCommandAt(text, i, "\\left")) {
                depth--
                if (depth == 0) return i
            }
            i--
        }
        return null
    }

    private fun skipSpaces(text: String, idx: Int): Int {
        var i = idx
        while (i < text.length && text[i] == ' ') i++
        return i
    }
}
