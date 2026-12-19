package com.latexime.ime

/**
 * 跨模块共享的 LaTeX 语法与命令元数据注册表（Single Source of Truth）。
 *
 * 由 [LatexPreviewProjector] 与 [LatexStructureHelper] 共用，
 * 避免矩阵环境、大算子与不可包裹命令列表在多个文件间各自维护导致漂移。
 */
internal object LatexRegistry {

    val MATRIX_ENVS = setOf(
        "pmatrix", "bmatrix", "vmatrix", "Bmatrix", "Vmatrix",
        "matrix", "cases", "aligned",
        "smallmatrix", "gathered", "rcases", "split"
    )

    val MATRIX_CYCLE_ORDER = listOf(
        "pmatrix", "bmatrix", "vmatrix", "Bmatrix", "matrix"
    )

    val NON_COLUMN_MATRIX_ENVS = setOf(
        "cases", "aligned", "gathered", "rcases", "split"
    )

    val BIG_OPS = setOf(
        "\\sum", "\\prod", "\\int", "\\iint", "\\iiint", "\\oint",
        "\\lim", "\\sup", "\\inf", "\\max", "\\min",
        "\\bigcup", "\\bigcap", "\\bigoplus", "\\bigotimes", "\\bigvee", "\\bigwedge", "\\bigsqcup",
        "\\limsup", "\\liminf"
    )

    /** 支持上下文条交互（上下限跳转 / 预设 / 微分追加）的大算子，按命令长度降序匹配。 */
    val EDITABLE_BIG_OPS_DESC = listOf(
        "\\bigoplus", "\\bigotimes", "\\bigcup", "\\bigcap",
        "\\iiint", "\\iint", "\\oint", "\\int",
        "\\sum", "\\prod", "\\lim"
    )

    val INTEGRAL_OPS = setOf("\\int", "\\iint", "\\iiint", "\\oint")

    val BINARY_OPS = setOf(
        "\\times", "\\div", "\\cdot", "\\pm", "\\mp", "\\ast", "\\cup", "\\cap", "\\setminus",
        "\\land", "\\lor",
        "\\oplus", "\\otimes", "\\odot", "\\ominus", "\\circ", "\\star", "\\bullet", "\\diamond", "\\wr"
    )

    val REL_OPS = setOf(
        "\\neq", "\\leq", "\\geq", "\\approx", "\\equiv", "\\sim", "\\cong", "\\propto",
        "\\to", "\\rightarrow", "\\leftarrow", "\\leftrightarrow",
        "\\Rightarrow", "\\Leftarrow", "\\Leftrightarrow", "\\mapsto",
        "\\in", "\\notin", "\\subset", "\\subseteq", "\\supset", "\\supseteq",
        "\\lt", "\\gt", "\\le", "\\ge", "\\ne", "\\ll", "\\gg", "\\leqslant", "\\geqslant",
        "\\nless", "\\ngtr", "\\nleq", "\\ngeq", "\\triangleq", "\\doteq", "\\simeq", "\\asymp",
        "\\prec", "\\succ", "\\preceq", "\\succeq", "\\mid", "\\nmid",
        "\\ni", "\\subsetneq", "\\supsetneq", "\\nsubseteq", "\\vdash", "\\models",
        "\\implies", "\\iff", "\\impliedby", "\\rightleftharpoons",
        "\\longrightarrow", "\\longleftarrow", "\\longleftrightarrow",
        "\\Longrightarrow", "\\Longleftarrow", "\\Longleftrightarrow", "\\longmapsto", "\\hookrightarrow"
    )

    /** 不可包裹在 \htmlData 内、必须保持完整结构或原生布局的命令。 */
    val STRUCTURAL_CMDS = setOf(
        "\\frac", "\\dfrac", "\\tfrac", "\\binom", "\\sqrt",
        "\\vec", "\\hat", "\\bar", "\\tilde", "\\dot", "\\ddot",
        "\\overline", "\\underline", "\\overbrace", "\\underbrace",
        "\\overset", "\\underset", "\\xrightarrow", "\\boxed", "\\cancel",
        "\\text", "\\textbf", "\\mathrm", "\\mathbf", "\\mathbb", "\\mathcal", "\\mathfrak",
        "\\operatorname", "\\pmod", "\\begin", "\\end",
        "\\left", "\\right", "\\big", "\\Big", "\\bigg", "\\Bigg",
        "\\bigl", "\\bigr", "\\Bigl", "\\Bigr", "\\biggl", "\\biggr",
        "\\tbinom", "\\dbinom", "\\widetilde", "\\widehat", "\\overrightarrow", "\\overleftarrow",
        "\\stackrel", "\\xleftarrow", "\\color", "\\textcolor", "\\boldsymbol",
        "\\mathsf", "\\mathtt", "\\mathscr", "\\mathit", "\\hspace"
    )

    /** 首个花括号参数为纯字面量（颜色名或长度单位），严禁拆包包裹 `\htmlData` 或投放空槽。 */
    val RAW_FIRST_ARG_CMDS = setOf("\\color", "\\textcolor", "\\hspace")

    /** 不可作为“被分式/根号吞入前项”的独立大算子、运算符、关系符、箭头、逻辑与结构关键字。 */
    val NON_WRAPPABLE_COMMANDS = setOf(
        "\\sum", "\\prod", "\\int", "\\iint", "\\iiint", "\\oint", "\\lim", "\\limsup", "\\liminf",
        "\\bigcup", "\\bigcap", "\\bigoplus", "\\bigotimes", "\\bigvee", "\\bigwedge", "\\bigsqcup",
        "\\max", "\\min", "\\sup", "\\inf",
        "\\times", "\\div", "\\cdot", "\\pm", "\\mp", "\\ast", "\\star", "\\bullet", "\\diamond",
        "\\circ", "\\wr", "\\cup", "\\cap", "\\setminus", "\\land", "\\lor",
        "\\oplus", "\\otimes", "\\odot", "\\ominus",
        "\\neq", "\\ne", "\\leq", "\\le", "\\geq", "\\ge", "\\lt", "\\gt", "\\ll", "\\gg",
        "\\leqslant", "\\geqslant", "\\nless", "\\ngtr", "\\nleq", "\\ngeq",
        "\\approx", "\\equiv", "\\sim", "\\simeq", "\\cong", "\\propto",
        "\\triangleq", "\\doteq", "\\asymp", "\\prec", "\\succ", "\\preceq", "\\succeq",
        "\\mid", "\\nmid",
        "\\to", "\\rightarrow", "\\leftarrow", "\\leftrightarrow",
        "\\Rightarrow", "\\Leftarrow", "\\Leftrightarrow", "\\implies", "\\iff", "\\impliedby",
        "\\mapsto", "\\longmapsto", "\\longrightarrow", "\\longleftarrow", "\\longleftrightarrow",
        "\\Longrightarrow", "\\Longleftarrow", "\\Longleftrightarrow",
        "\\rightleftharpoons", "\\hookrightarrow",
        "\\uparrow", "\\downarrow", "\\updownarrow", "\\Uparrow", "\\Downarrow",
        "\\nearrow", "\\searrow", "\\swarrow", "\\nwarrow",
        "\\in", "\\notin", "\\ni", "\\subset", "\\subseteq", "\\supset", "\\supseteq",
        "\\subsetneq", "\\supsetneq", "\\nsubseteq",
        "\\forall", "\\exists", "\\nexists", "\\neg", "\\vdash", "\\models",
        "\\therefore", "\\because", "\\bmod", "\\mod",
        "\\left", "\\right", "\\langle", "\\lfloor", "\\lceil",
        "\\quad", "\\qquad", "\\enspace", "\\begin", "\\end"
    )

    fun isAsciiLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

    fun isEscaped(s: CharSequence, index: Int): Boolean {
        var count = 0
        var k = index - 1
        while (k >= 0 && s[k] == '\\') {
            count++
            k--
        }
        return count % 2 == 1
    }

    fun matchesCommandAt(text: CharSequence, index: Int, command: String): Boolean {
        if (index < 0 || index + command.length > text.length) return false
        if (!text.startsWith(command, index) || isEscaped(text, index)) return false
        val end = index + command.length
        return end >= text.length || !isAsciiLetter(text[end])
    }
}
