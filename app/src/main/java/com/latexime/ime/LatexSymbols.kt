package com.latexime.ime

/**
 * 一个符号按键。
 *
 * @param label 键帽上显示的中文短文本
 * @param insert 写入缓冲区的 LaTeX 片段；[LatexBuffer.ANCHOR] 表示插入后光标停留的位置
 * @param enLabel 英文界面下键帽显示的短文本（默认与 [label] 相同）
 */
data class SymbolKey(val label: String, val insert: String, val enLabel: String = label) {
    fun displayLabel(english: Boolean): String = if (english) enLabel else label
}

/** 一组符号分类（对应符号面板左侧的一个标签页）。 */
data class SymbolCategory(val title: String, val keys: List<SymbolKey>, val enTitle: String = title) {
    fun displayTitle(english: Boolean): String = if (english) enTitle else title
}

/**
 * 数学符号面板数据。
 *
 * 左侧采用 2 字精简分类，右侧为 4 列垂直滚动网格；每个分类按键数量均为 4 的倍数，
 * 保证排版工整且单键高度充裕。
 */
object LatexSymbols {

    /** 模板锚点快捷写法（不可见字符，见 [LatexBuffer.ANCHOR]）。 */
    private const val A = "\u00A6"

    private val common = listOf(
        SymbolKey("+", "+"),
        SymbolKey("−", "-"),
        SymbolKey("×", """\times """),
        SymbolKey("÷", """\div """),
        SymbolKey("=", "="),
        SymbolKey("<", "<"),
        SymbolKey(">", ">"),
        SymbolKey("≠", """\neq """),
        SymbolKey("≤", """\leq """),
        SymbolKey("≥", """\geq """),
        SymbolKey("≈", """\approx """),
        SymbolKey("≡", """\equiv """),
        SymbolKey("±", """\pm """),
        SymbolKey("∓", """\mp """),
        SymbolKey("·", """\cdot """),
        SymbolKey("∗", """\ast """),
        SymbolKey("/", "/"),
        SymbolKey("!", "!"),
        SymbolKey("%", """\%"""),
        SymbolKey(":", ":"),
        SymbolKey(";", ";"),
        SymbolKey("(", "("),
        SymbolKey(")", ")"),
        SymbolKey("[", "["),
        SymbolKey("]", "]"),
        SymbolKey("°", """^{\circ}"""),
        SymbolKey("′", "'"),
        SymbolKey("″", "''")
    )

    private val greek = listOf(
        SymbolKey("α", """\alpha """),
        SymbolKey("β", """\beta """),
        SymbolKey("γ", """\gamma """),
        SymbolKey("δ", """\delta """),
        SymbolKey("ε", """\varepsilon """),
        SymbolKey("ζ", """\zeta """),
        SymbolKey("η", """\eta """),
        SymbolKey("θ", """\theta """),
        SymbolKey("ι", """\iota """),
        SymbolKey("κ", """\kappa """),
        SymbolKey("λ", """\lambda """),
        SymbolKey("μ", """\mu """),
        SymbolKey("ν", """\nu """),
        SymbolKey("ξ", """\xi """),
        SymbolKey("ο", "o"),
        SymbolKey("π", """\pi """),
        SymbolKey("ρ", """\rho """),
        SymbolKey("σ", """\sigma """),
        SymbolKey("τ", """\tau """),
        SymbolKey("υ", """\upsilon """),
        SymbolKey("φ", """\varphi """),
        SymbolKey("χ", """\chi """),
        SymbolKey("ψ", """\psi """),
        SymbolKey("ω", """\omega """),
        SymbolKey("Γ", """\Gamma """),
        SymbolKey("Δ", """\Delta """),
        SymbolKey("Θ", """\Theta """),
        SymbolKey("Λ", """\Lambda """),
        SymbolKey("Ξ", """\Xi """),
        SymbolKey("Π", """\Pi """),
        SymbolKey("Σ", """\Sigma """),
        SymbolKey("Υ", """\Upsilon """),
        SymbolKey("Φ", """\Phi """),
        SymbolKey("Ψ", """\Psi """),
        SymbolKey("Ω", """\Omega """),
        SymbolKey("ℏ", """\hbar """)
    )

    private val calculus = listOf(
        SymbolKey("∫", """\int """),
        SymbolKey("∬", """\iint """),
        SymbolKey("∭", """\iiint """),
        SymbolKey("∮", """\oint """),
        SymbolKey("∑", "\\sum_{$A}^{}"),
        SymbolKey("∏", "\\prod_{$A}^{}"),
        SymbolKey("lim", "\\lim_{$A \\to }"),
        SymbolKey("∞", """\infty """),
        SymbolKey("∂", """\partial """),
        SymbolKey("∇", """\nabla """),
        SymbolKey("d/dx", """\frac{d}{dx}"""),
        SymbolKey("∂/∂x", """\frac{\partial}{\partial x}"""),
        SymbolKey("sin", """\sin """),
        SymbolKey("cos", """\cos """),
        SymbolKey("tan", """\tan """),
        SymbolKey("ln", """\ln """),
        SymbolKey("log", """\log """),
        SymbolKey("exp", """\exp """),
        SymbolKey("max", """\max """),
        SymbolKey("min", """\min """),
        SymbolKey("sup", """\sup """),
        SymbolKey("inf", """\inf """),
        SymbolKey("det", """\det """),
        SymbolKey("mod", """\bmod """)
    )

    private val structure = listOf(
        SymbolKey("a/b", "\\frac{$A}{}"),
        SymbolKey("A/B", "\\dfrac{$A}{}"),
        SymbolKey("a⁄b", "\\tfrac{$A}{}"),
        SymbolKey("C(n,k)", "\\binom{$A}{}"),
        SymbolKey("√x", "\\sqrt{$A}"),
        SymbolKey("∛x", "\\sqrt[3]{$A}"),
        SymbolKey("矩阵 ()", "\\begin{pmatrix} $A & \\\\ & \\end{pmatrix}", "Mat ()"),
        SymbolKey("矩阵 []", "\\begin{bmatrix} $A & \\\\ & \\end{bmatrix}", "Mat []"),
        SymbolKey("行列式", "\\begin{vmatrix} $A & \\\\ & \\end{vmatrix}", "det | |"),
        SymbolKey("分段", "\\begin{cases} $A & \\\\ & \\end{cases}", "cases"),
        SymbolKey("对齐", "\\begin{aligned} $A &= \\\\ &= \\end{aligned}", "align"),
        SymbolKey("文本", "\\text{$A}", "text"),
        SymbolKey("( )", "\\left( $A \\right)"),
        SymbolKey("[ ]", "\\left[ $A \\right]"),
        SymbolKey("{ }", "\\left\\{ $A \\right\\}"),
        SymbolKey("| |", "\\left| $A \\right|"),
        SymbolKey("‖ ‖", "\\left\\| $A \\right\\|"),
        SymbolKey("⟨ ⟩", "\\langle $A \\rangle"),
        SymbolKey("⌊ ⌋", "\\lfloor $A \\rfloor"),
        SymbolKey("⌈ ⌉", "\\lceil $A \\rceil")
    )

    private val relations = listOf(
        SymbolKey("≪", """\ll """),
        SymbolKey("≫", """\gg """),
        SymbolKey("≮", """\nless """),
        SymbolKey("≯", """\ngtr """),
        SymbolKey("≰", """\nleq """),
        SymbolKey("≱", """\ngeq """),
        SymbolKey("∼", """\sim """),
        SymbolKey("∝", """\propto """),
        SymbolKey("≅", """\cong """),
        SymbolKey("≜", """\triangleq """),
        SymbolKey("≔", ":="),
        SymbolKey("≕", "=:"),
        SymbolKey("≢", """\not\equiv """),
        SymbolKey("∣", """\mid """),
        SymbolKey("∤", """\nmid """),
        SymbolKey("⊥", """\perp """),
        SymbolKey("∥", """\parallel """),
        SymbolKey("∠", """\angle """),
        SymbolKey("△", """\triangle """),
        SymbolKey("□", """\square """),
        SymbolKey("∴", """\therefore """),
        SymbolKey("∵", """\because """),
        SymbolKey("…", """\ldots """),
        SymbolKey("⋯", """\cdots """)
    )

    private val arrows = listOf(
        SymbolKey("→", """\to """),
        SymbolKey("←", """\leftarrow """),
        SymbolKey("↔", """\leftrightarrow """),
        SymbolKey("↦", """\mapsto """),
        SymbolKey("⇒", """\Rightarrow """),
        SymbolKey("⇐", """\Leftarrow """),
        SymbolKey("⇔", """\Leftrightarrow """),
        SymbolKey("⇌", """\rightleftharpoons """),
        SymbolKey("⟹", """\implies """),
        SymbolKey("⟺", """\iff """),
        SymbolKey("↑", """\uparrow """),
        SymbolKey("↓", """\downarrow """),
        SymbolKey("↗", """\nearrow """),
        SymbolKey("↘", """\searrow """),
        SymbolKey("⋮", """\vdots """),
        SymbolKey("⋱", """\ddots """),
        SymbolKey("⟶", """\longrightarrow """),
        SymbolKey("⟵", """\longleftarrow """),
        SymbolKey("↪", """\hookrightarrow """),
        SymbolKey("⟼", """\longmapsto """)
    )

    private val modifiers = listOf(
        SymbolKey("xⁿ", "^{$A}"),
        SymbolKey("xₙ", "_{$A}"),
        SymbolKey("x̄", "\\overline{$A}"),
        SymbolKey("x̲", "\\underline{$A}"),
        SymbolKey("x⃗", "\\vec{$A}"),
        SymbolKey("x̂", "\\hat{$A}"),
        SymbolKey("x̃", "\\tilde{$A}"),
        SymbolKey("ẋ", "\\dot{$A}"),
        SymbolKey("ẍ", "\\ddot{$A}"),
        SymbolKey("框", "\\boxed{$A}", "box"),
        SymbolKey("上括", "\\overbrace{$A}^{}", "over"),
        SymbolKey("下括", "\\underbrace{$A}_{}", "under"),
        SymbolKey("划掉", "\\cancel{$A}", "cancel"),
        SymbolKey("宽帽", "\\widehat{$A}", "w-hat"),
        SymbolKey("宽波", "\\widetilde{$A}", "w-til"),
        SymbolKey("加粗", "\\mathbf{$A}", "bold")
    )

    private val setsAndLogic = listOf(
        SymbolKey("∈", """\in """),
        SymbolKey("∉", """\notin """),
        SymbolKey("∋", """\ni """),
        SymbolKey("∅", """\emptyset """),
        SymbolKey("⊂", """\subset """),
        SymbolKey("⊆", """\subseteq """),
        SymbolKey("⊃", """\supset """),
        SymbolKey("⊇", """\supseteq """),
        SymbolKey("⊄", """\not\subset """),
        SymbolKey("⊊", """\subsetneq """),
        SymbolKey("∪", """\cup """),
        SymbolKey("∩", """\cap """),
        SymbolKey("∖", """\setminus """),
        SymbolKey("⋃", "\\bigcup_{$A}^{}"),
        SymbolKey("⋂", "\\bigcap_{$A}^{}"),
        SymbolKey("∀", """\forall """),
        SymbolKey("∃", """\exists """),
        SymbolKey("∄", """\nexists """),
        SymbolKey("¬", """\neg """),
        SymbolKey("∧", """\land """),
        SymbolKey("∨", """\lor """),
        SymbolKey("⊕", """\oplus """),
        SymbolKey("⊗", """\otimes """),
        SymbolKey("∘", """\circ """),
        SymbolKey("⊢", """\vdash """),
        SymbolKey("⊨", """\models """),
        SymbolKey("⊤", """\top """),
        SymbolKey("⊥", """\bot """)
    )

    private val numberSets = listOf(
        SymbolKey("ℝ", """\mathbb{R}"""),
        SymbolKey("ℕ", """\mathbb{N}"""),
        SymbolKey("ℤ", """\mathbb{Z}"""),
        SymbolKey("ℚ", """\mathbb{Q}"""),
        SymbolKey("ℂ", """\mathbb{C}"""),
        SymbolKey("ℙ", """\mathbb{P}"""),
        SymbolKey("𝔼", """\mathbb{E}"""),
        SymbolKey("𝔽", """\mathbb{F}"""),
        SymbolKey("ℒ", """\mathcal{L}"""),
        SymbolKey("ℱ", """\mathcal{F}"""),
        SymbolKey("ℓ", """\ell """),
        SymbolKey("ℏ", """\hbar """),
        SymbolKey("ℜ", """\Re """),
        SymbolKey("ℑ", """\Im """),
        SymbolKey("℘", """\wp """),
        SymbolKey("ℵ", """\aleph """)
    )

    val categories: List<SymbolCategory> = listOf(
        SymbolCategory("常用", common, "Common"),
        SymbolCategory("希腊", greek, "Greek"),
        SymbolCategory("微积", calculus, "Calc"),
        SymbolCategory("结构", structure, "Struct"),
        SymbolCategory("关系", relations, "Rel"),
        SymbolCategory("箭头", arrows, "Arrow"),
        SymbolCategory("修饰", modifiers, "Accent"),
        SymbolCategory("集合", setsAndLogic, "Set"),
        SymbolCategory("数集", numberSets, "Num")
    )

    /** 纯命令（如 `\alpha`）后面补一个空格，避免与后续字母粘连成未定义命令。 */
    private val bareCommand = Regex("^\\\\[a-zA-Z]+$")

    fun normalizeForInsert(insert: String): String =
        if (bareCommand.matches(insert)) "$insert " else insert
}
