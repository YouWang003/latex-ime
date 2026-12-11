package com.latexime.ime

/**
 * 离线 LaTeX 命令自动补全引擎。
 *
 * 当用户在内部缓冲区输入反斜杠前缀（如 `\fr`、`\al`、`\su`）时提供高优先级候选，
 * 选中后直接将当前命令前缀替换为完整符号或带锚点的结构模板。
 */
object LatexCompleter {

    data class CompletionItem(
        val command: String,
        val label: String,
        val insert: String,
        val priority: Int = 0
    )

    private const val A = LatexBuffer.ANCHOR

    private val entries: List<CompletionItem> = listOf(
        // 高频结构模板
        CompletionItem("\\frac", "\\frac{ }{ }", "\\frac{$A}{}", 100),
        CompletionItem("\\dfrac", "\\dfrac{ }{ }", "\\dfrac{$A}{}", 85),
        CompletionItem("\\tfrac", "\\tfrac{ }{ }", "\\tfrac{$A}{}", 75),
        CompletionItem("\\sqrt", "\\sqrt{ }", "\\sqrt{$A}", 98),
        CompletionItem("\\binom", "\\binom{ }{ }", "\\binom{$A}{}", 82),
        CompletionItem("\\sum", "\\sum_{ }^{ }", "\\sum_{$A}^{}", 96),
        CompletionItem("\\prod", "\\prod_{ }^{ }", "\\prod_{$A}^{}", 86),
        CompletionItem("\\int", "\\int", "\\int ", 95),
        CompletionItem("\\iint", "\\iint", "\\iint ", 72),
        CompletionItem("\\iiint", "\\iiint", "\\iiint ", 66),
        CompletionItem("\\oint", "\\oint", "\\oint ", 70),
        CompletionItem("\\lim", "\\lim_{ }", "\\lim_{$A \\to }", 94),
        CompletionItem("\\text", "\\text{ }", "\\text{$A}", 92),
        CompletionItem("\\textbf", "\\textbf{ }", "\\textbf{$A}", 72),
        CompletionItem("\\mathrm", "\\mathrm{ }", "\\mathrm{$A}", 76),
        CompletionItem("\\mathbf", "\\mathbf{ }", "\\mathbf{$A}", 78),
        CompletionItem("\\mathbb", "\\mathbb{ }", "\\mathbb{$A}", 82),
        CompletionItem("\\mathcal", "\\mathcal{ }", "\\mathcal{$A}", 72),
        CompletionItem("\\mathfrak", "\\mathfrak{ }", "\\mathfrak{$A}", 60),
        CompletionItem("\\operatorname", "\\operatorname{ }", "\\operatorname{$A}", 74),
        CompletionItem("\\vec", "\\vec{ }", "\\vec{$A}", 88),
        CompletionItem("\\hat", "\\hat{ }", "\\hat{$A}", 84),
        CompletionItem("\\bar", "\\bar{ }", "\\bar{$A}", 82),
        CompletionItem("\\tilde", "\\tilde{ }", "\\tilde{$A}", 78),
        CompletionItem("\\dot", "\\dot{ }", "\\dot{$A}", 76),
        CompletionItem("\\ddot", "\\ddot{ }", "\\ddot{$A}", 72),
        CompletionItem("\\overline", "\\overline{ }", "\\overline{$A}", 84),
        CompletionItem("\\underline", "\\underline{ }", "\\underline{$A}", 80),
        CompletionItem("\\overbrace", "\\overbrace{ }", "\\overbrace{$A}^{}", 68),
        CompletionItem("\\underbrace", "\\underbrace{ }", "\\underbrace{$A}_{}", 68),
        CompletionItem("\\overset", "\\overset{ }{ }", "\\overset{$A}{}", 70),
        CompletionItem("\\underset", "\\underset{ }{ }", "\\underset{$A}{}", 70),
        CompletionItem("\\xrightarrow", "\\xrightarrow{ }", "\\xrightarrow{$A}", 68),
        CompletionItem("\\boxed", "\\boxed{ }", "\\boxed{$A}", 80),
        CompletionItem("\\cancel", "\\cancel{ }", "\\cancel{$A}", 72),
        CompletionItem("\\left", "\\left( \\right)", "\\left( $A \\right)", 88),
        CompletionItem("\\right", "\\right)", "\\right)", 70),

        // 常见环境
        CompletionItem("\\pmatrix", "pmatrix ( )", "\\begin{pmatrix} $A & \\\\ & \\end{pmatrix}", 88),
        CompletionItem("\\bmatrix", "bmatrix [ ]", "\\begin{bmatrix} $A & \\\\ & \\end{bmatrix}", 86),
        CompletionItem("\\vmatrix", "vmatrix | |", "\\begin{vmatrix} $A & \\\\ & \\end{vmatrix}", 80),
        CompletionItem("\\cases", "cases { }", "\\begin{cases} $A & \\\\ & \\end{cases}", 86),
        CompletionItem("\\aligned", "aligned", "\\begin{aligned} $A &= \\\\ &= \\end{aligned}", 82),
        CompletionItem("\\matrix", "matrix", "\\begin{matrix} $A & \\\\ & \\end{matrix}", 76),
        CompletionItem("\\begin", "\\begin{ }", "\\begin{$A}\\end{}", 80),

        // 初等函数与算子
        CompletionItem("\\sin", "\\sin", "\\sin ", 90),
        CompletionItem("\\cos", "\\cos", "\\cos ", 90),
        CompletionItem("\\tan", "\\tan", "\\tan ", 88),
        CompletionItem("\\cot", "\\cot", "\\cot ", 76),
        CompletionItem("\\sec", "\\sec", "\\sec ", 74),
        CompletionItem("\\csc", "\\csc", "\\csc ", 72),
        CompletionItem("\\arcsin", "\\arcsin", "\\arcsin ", 76),
        CompletionItem("\\arccos", "\\arccos", "\\arccos ", 76),
        CompletionItem("\\arctan", "\\arctan", "\\arctan ", 76),
        CompletionItem("\\sinh", "\\sinh", "\\sinh ", 72),
        CompletionItem("\\cosh", "\\cosh", "\\cosh ", 72),
        CompletionItem("\\tanh", "\\tanh", "\\tanh ", 72),
        CompletionItem("\\ln", "\\ln", "\\ln ", 90),
        CompletionItem("\\log", "\\log", "\\log ", 90),
        CompletionItem("\\lg", "\\lg", "\\lg ", 82),
        CompletionItem("\\exp", "\\exp", "\\exp ", 84),
        CompletionItem("\\max", "\\max", "\\max ", 84),
        CompletionItem("\\min", "\\min", "\\min ", 84),
        CompletionItem("\\sup", "\\sup", "\\sup ", 76),
        CompletionItem("\\inf", "\\inf", "\\inf ", 76),
        CompletionItem("\\det", "\\det", "\\det ", 80),
        CompletionItem("\\gcd", "\\gcd", "\\gcd ", 74),
        CompletionItem("\\arg", "\\arg", "\\arg ", 72),
        CompletionItem("\\deg", "\\deg", "\\deg ", 72),
        CompletionItem("\\dim", "\\dim", "\\dim ", 74),
        CompletionItem("\\ker", "\\ker", "\\ker ", 72),
        CompletionItem("\\bmod", "\\bmod", "\\bmod ", 70),
        CompletionItem("\\pmod", "\\pmod{ }", "\\pmod{$A}", 70),

        // 常用希腊字母
        CompletionItem("\\alpha", "\\alpha α", "\\alpha ", 94),
        CompletionItem("\\beta", "\\beta β", "\\beta ", 92),
        CompletionItem("\\gamma", "\\gamma γ", "\\gamma ", 90),
        CompletionItem("\\delta", "\\delta δ", "\\delta ", 90),
        CompletionItem("\\epsilon", "\\epsilon ϵ", "\\epsilon ", 84),
        CompletionItem("\\varepsilon", "\\varepsilon ε", "\\varepsilon ", 86),
        CompletionItem("\\zeta", "\\zeta ζ", "\\zeta ", 78),
        CompletionItem("\\eta", "\\eta η", "\\eta ", 82),
        CompletionItem("\\theta", "\\theta θ", "\\theta ", 90),
        CompletionItem("\\vartheta", "\\vartheta ϑ", "\\vartheta ", 72),
        CompletionItem("\\iota", "\\iota ι", "\\iota ", 74),
        CompletionItem("\\kappa", "\\kappa κ", "\\kappa ", 78),
        CompletionItem("\\lambda", "\\lambda λ", "\\lambda ", 90),
        CompletionItem("\\mu", "\\mu μ", "\\mu ", 88),
        CompletionItem("\\nu", "\\nu ν", "\\nu ", 82),
        CompletionItem("\\xi", "\\xi ξ", "\\xi ", 80),
        CompletionItem("\\pi", "\\pi π", "\\pi ", 94),
        CompletionItem("\\rho", "\\rho ρ", "\\rho ", 84),
        CompletionItem("\\sigma", "\\sigma σ", "\\sigma ", 88),
        CompletionItem("\\tau", "\\tau τ", "\\tau ", 84),
        CompletionItem("\\upsilon", "\\upsilon υ", "\\upsilon ", 74),
        CompletionItem("\\phi", "\\phi ϕ", "\\phi ", 86),
        CompletionItem("\\varphi", "\\varphi φ", "\\varphi ", 88),
        CompletionItem("\\chi", "\\chi χ", "\\chi ", 80),
        CompletionItem("\\psi", "\\psi ψ", "\\psi ", 84),
        CompletionItem("\\omega", "\\omega ω", "\\omega ", 90),
        CompletionItem("\\Gamma", "\\Gamma Γ", "\\Gamma ", 78),
        CompletionItem("\\Delta", "\\Delta Δ", "\\Delta ", 86),
        CompletionItem("\\Theta", "\\Theta Θ", "\\Theta ", 78),
        CompletionItem("\\Lambda", "\\Lambda Λ", "\\Lambda ", 78),
        CompletionItem("\\Xi", "\\Xi Ξ", "\\Xi ", 74),
        CompletionItem("\\Pi", "\\Pi Π", "\\Pi ", 80),
        CompletionItem("\\Sigma", "\\Sigma Σ", "\\Sigma ", 86),
        CompletionItem("\\Phi", "\\Phi Φ", "\\Phi ", 82),
        CompletionItem("\\Psi", "\\Psi Ψ", "\\Psi ", 78),
        CompletionItem("\\Omega", "\\Omega Ω", "\\Omega ", 86),

        // 运算、关系、集合、箭头、省略号
        CompletionItem("\\times", "\\times ×", "\\times ", 90),
        CompletionItem("\\div", "\\div ÷", "\\div ", 86),
        CompletionItem("\\cdot", "\\cdot ·", "\\cdot ", 92),
        CompletionItem("\\cdots", "\\cdots ⋯", "\\cdots ", 84),
        CompletionItem("\\ldots", "\\ldots …", "\\ldots ", 84),
        CompletionItem("\\vdots", "\\vdots ⋮", "\\vdots ", 76),
        CompletionItem("\\ddots", "\\ddots ⋱", "\\ddots ", 76),
        CompletionItem("\\pm", "\\pm ±", "\\pm ", 88),
        CompletionItem("\\mp", "\\mp ∓", "\\mp ", 76),
        CompletionItem("\\neq", "\\neq ≠", "\\neq ", 90),
        CompletionItem("\\leq", "\\leq ≤", "\\leq ", 90),
        CompletionItem("\\geq", "\\geq ≥", "\\geq ", 90),
        CompletionItem("\\approx", "\\approx ≈", "\\approx ", 88),
        CompletionItem("\\equiv", "\\equiv ≡", "\\equiv ", 86),
        CompletionItem("\\sim", "\\sim ∼", "\\sim ", 80),
        CompletionItem("\\cong", "\\cong ≅", "\\cong ", 78),
        CompletionItem("\\propto", "\\propto ∝", "\\propto ", 76),
        CompletionItem("\\infty", "\\infty ∞", "\\infty ", 94),
        CompletionItem("\\partial", "\\partial ∂", "\\partial ", 90),
        CompletionItem("\\nabla", "\\nabla ∇", "\\nabla ", 88),
        CompletionItem("\\forall", "\\forall ∀", "\\forall ", 86),
        CompletionItem("\\exists", "\\exists ∃", "\\exists ", 86),
        CompletionItem("\\in", "\\in ∈", "\\in ", 90),
        CompletionItem("\\notin", "\\notin ∉", "\\notin ", 82),
        CompletionItem("\\subset", "\\subset ⊂", "\\subset ", 84),
        CompletionItem("\\subseteq", "\\subseteq ⊆", "\\subseteq ", 84),
        CompletionItem("\\supset", "\\supset ⊃", "\\supset ", 78),
        CompletionItem("\\supseteq", "\\supseteq ⊇", "\\supseteq ", 78),
        CompletionItem("\\cup", "\\cup ∪", "\\cup ", 86),
        CompletionItem("\\cap", "\\cap ∩", "\\cap ", 86),
        CompletionItem("\\setminus", "\\setminus ∖", "\\setminus ", 76),
        CompletionItem("\\emptyset", "\\emptyset ∅", "\\emptyset ", 82),
        CompletionItem("\\varnothing", "\\varnothing ∅", "\\varnothing ", 76),
        CompletionItem("\\neg", "\\neg ¬", "\\neg ", 78),
        CompletionItem("\\land", "\\land ∧", "\\land ", 80),
        CompletionItem("\\lor", "\\lor ∨", "\\lor ", 80),
        CompletionItem("\\to", "\\to →", "\\to ", 92),
        CompletionItem("\\rightarrow", "\\rightarrow →", "\\rightarrow ", 82),
        CompletionItem("\\leftarrow", "\\leftarrow ←", "\\leftarrow ", 80),
        CompletionItem("\\leftrightarrow", "\\leftrightarrow ↔", "\\leftrightarrow ", 78),
        CompletionItem("\\Rightarrow", "\\Rightarrow ⇒", "\\Rightarrow ", 86),
        CompletionItem("\\Leftarrow", "\\Leftarrow ⇐", "\\Leftarrow ", 78),
        CompletionItem("\\Leftrightarrow", "\\Leftrightarrow ⇔", "\\Leftrightarrow ", 84),
        CompletionItem("\\mapsto", "\\mapsto ↦", "\\mapsto ", 80),
        CompletionItem("\\perp", "\\perp ⊥", "\\perp ", 80),
        CompletionItem("\\parallel", "\\parallel ∥", "\\parallel ", 78),
        CompletionItem("\\therefore", "\\therefore ∴", "\\therefore ", 76),
        CompletionItem("\\because", "\\because ∵", "\\because ", 76),
        CompletionItem("\\circ", "\\circ °", "\\circ ", 78),
        CompletionItem("\\angle", "\\angle ∠", "\\angle ", 76),
        CompletionItem("\\triangle", "\\triangle △", "\\triangle ", 76),

        // 基础比较与扩展关系
        CompletionItem("\\lt", "\\lt <", "<", 94),
        CompletionItem("\\gt", "\\gt >", ">", 94),
        CompletionItem("\\le", "\\le ≤", "\\le ", 92),
        CompletionItem("\\ge", "\\ge ≥", "\\ge ", 92),
        CompletionItem("\\ne", "\\ne ≠", "\\ne ", 92),
        CompletionItem("\\ll", "\\ll ≪", "\\ll ", 82),
        CompletionItem("\\gg", "\\gg ≫", "\\gg ", 82),
        CompletionItem("\\leqslant", "\\leqslant ⩽", "\\leqslant ", 78),
        CompletionItem("\\geqslant", "\\geqslant ⩾", "\\geqslant ", 78),
        CompletionItem("\\nless", "\\nless ≮", "\\nless ", 72),
        CompletionItem("\\ngtr", "\\ngtr ≯", "\\ngtr ", 72),
        CompletionItem("\\nleq", "\\nleq ≰", "\\nleq ", 74),
        CompletionItem("\\ngeq", "\\ngeq ≱", "\\ngeq ", 74),
        CompletionItem("\\triangleq", "\\triangleq ≜", "\\triangleq ", 78),
        CompletionItem("\\doteq", "\\doteq ≐", "\\doteq ", 74),
        CompletionItem("\\simeq", "\\simeq ≃", "\\simeq ", 78),
        CompletionItem("\\asymp", "\\asymp ≍", "\\asymp ", 70),
        CompletionItem("\\prec", "\\prec ≺", "\\prec ", 72),
        CompletionItem("\\succ", "\\succ ≻", "\\succ ", 72),
        CompletionItem("\\preceq", "\\preceq ≼", "\\preceq ", 70),
        CompletionItem("\\succeq", "\\succeq ≽", "\\succeq ", 70),
        CompletionItem("\\mid", "\\mid ∣", "\\mid ", 82),
        CompletionItem("\\nmid", "\\nmid ∤", "\\nmid ", 74),

        // 集合、逻辑与代数运算
        CompletionItem("\\ni", "\\ni ∋", "\\ni ", 76),
        CompletionItem("\\subsetneq", "\\subsetneq ⊊", "\\subsetneq ", 74),
        CompletionItem("\\supsetneq", "\\supsetneq ⊋", "\\supsetneq ", 70),
        CompletionItem("\\nsubseteq", "\\nsubseteq ⊈", "\\nsubseteq ", 72),
        CompletionItem("\\nexists", "\\nexists ∄", "\\nexists ", 78),
        CompletionItem("\\vdash", "\\vdash ⊢", "\\vdash ", 76),
        CompletionItem("\\models", "\\models ⊨", "\\models ", 74),
        CompletionItem("\\top", "\\top ⊤", "\\top ", 74),
        CompletionItem("\\bot", "\\bot ⊥", "\\bot ", 74),
        CompletionItem("\\oplus", "\\oplus ⊕", "\\oplus ", 84),
        CompletionItem("\\otimes", "\\otimes ⊗", "\\otimes ", 84),
        CompletionItem("\\odot", "\\odot ⊙", "\\odot ", 76),
        CompletionItem("\\ominus", "\\ominus ⊖", "\\ominus ", 72),
        CompletionItem("\\bigcup", "\\bigcup_{ }^{ }", "\\bigcup_{$A}^{}", 80),
        CompletionItem("\\bigcap", "\\bigcap_{ }^{ }", "\\bigcap_{$A}^{}", 80),
        CompletionItem("\\bigoplus", "\\bigoplus_{ }^{ }", "\\bigoplus_{$A}^{}", 76),
        CompletionItem("\\bigotimes", "\\bigotimes_{ }^{ }", "\\bigotimes_{$A}^{}", 76),
        CompletionItem("\\bigvee", "\\bigvee", "\\bigvee ", 70),
        CompletionItem("\\bigwedge", "\\bigwedge", "\\bigwedge ", 70),
        CompletionItem("\\bigsqcup", "\\bigsqcup", "\\bigsqcup ", 68),
        CompletionItem("\\ast", "\\ast ∗", "\\ast ", 78),
        CompletionItem("\\star", "\\star ⋆", "\\star ", 74),
        CompletionItem("\\bullet", "\\bullet •", "\\bullet ", 76),
        CompletionItem("\\diamond", "\\diamond ⋄", "\\diamond ", 72),
        CompletionItem("\\dagger", "\\dagger †", "\\dagger ", 72),
        CompletionItem("\\wr", "\\wr ≀", "\\wr ", 66),

        // 定界符、修饰、字体与结构
        CompletionItem("\\langle", "\\langle  \\rangle", "\\langle $A \\rangle", 84),
        CompletionItem("\\rangle", "\\rangle ⟩", "\\rangle ", 70),
        CompletionItem("\\lfloor", "\\lfloor  \\rfloor", "\\lfloor $A \\rfloor", 82),
        CompletionItem("\\rfloor", "\\rfloor ⌋", "\\rfloor ", 68),
        CompletionItem("\\lceil", "\\lceil  \\rceil", "\\lceil $A \\rceil", 82),
        CompletionItem("\\rceil", "\\rceil ⌉", "\\rceil ", 68),
        CompletionItem("\\lvert", "\\lvert |", "\\lvert ", 72),
        CompletionItem("\\rvert", "\\rvert |", "\\rvert ", 70),
        CompletionItem("\\lVert", "\\lVert ‖", "\\lVert ", 72),
        CompletionItem("\\rVert", "\\rVert ‖", "\\rVert ", 70),
        CompletionItem("\\widetilde", "\\widetilde{ }", "\\widetilde{$A}", 76),
        CompletionItem("\\widehat", "\\widehat{ }", "\\widehat{$A}", 78),
        CompletionItem("\\overrightarrow", "\\overrightarrow{ }", "\\overrightarrow{$A}", 78),
        CompletionItem("\\overleftarrow", "\\overleftarrow{ }", "\\overleftarrow{$A}", 72),
        CompletionItem("\\stackrel", "\\stackrel{ }{ }", "\\stackrel{$A}{}", 72),
        CompletionItem("\\xleftarrow", "\\xleftarrow{ }", "\\xleftarrow{$A}", 68),
        CompletionItem("\\tbinom", "\\tbinom{ }{ }", "\\tbinom{$A}{}", 70),
        CompletionItem("\\dbinom", "\\dbinom{ }{ }", "\\dbinom{$A}{}", 72),
        CompletionItem("\\color", "\\color{ }", "\\color{$A}", 74),
        CompletionItem("\\textcolor", "\\textcolor{ }{ }", "\\textcolor{$A}{}", 76),
        CompletionItem("\\boldsymbol", "\\boldsymbol{ }", "\\boldsymbol{$A}", 80),
        CompletionItem("\\mathsf", "\\mathsf{ }", "\\mathsf{$A}", 72),
        CompletionItem("\\mathtt", "\\mathtt{ }", "\\mathtt{$A}", 70),
        CompletionItem("\\mathscr", "\\mathscr{ }", "\\mathscr{$A}", 74),
        CompletionItem("\\mathit", "\\mathit{ }", "\\mathit{$A}", 70),

        // 更多环境、算子与间距
        CompletionItem("\\Bmatrix", "Bmatrix { }", "\\begin{Bmatrix} $A & \\\\ & \\end{Bmatrix}", 74),
        CompletionItem("\\Vmatrix", "Vmatrix ‖ ‖", "\\begin{Vmatrix} $A & \\\\ & \\end{Vmatrix}", 74),
        CompletionItem("\\smallmatrix", "smallmatrix", "\\begin{smallmatrix} $A & \\\\ & \\end{smallmatrix}", 68),
        CompletionItem("\\gathered", "gathered", "\\begin{gathered} $A \\\\ \\end{gathered}", 74),
        CompletionItem("\\rcases", "rcases }", "\\begin{rcases} $A & \\\\ & \\end{rcases}", 72),
        CompletionItem("\\split", "split", "\\begin{split} $A &= \\\\ &= \\end{split}", 72),
        CompletionItem("\\limsup", "\\limsup", "\\limsup ", 78),
        CompletionItem("\\liminf", "\\liminf", "\\liminf ", 78),
        CompletionItem("\\argmax", "arg max", "\\operatorname{arg\\,max}_{$A}", 80),
        CompletionItem("\\argmin", "arg min", "\\operatorname{arg\\,min}_{$A}", 80),
        CompletionItem("\\Pr", "\\Pr", "\\Pr ", 76),
        CompletionItem("\\hom", "\\hom", "\\hom ", 70),
        CompletionItem("\\coth", "\\coth", "\\coth ", 72),
        CompletionItem("\\mod", "\\mod", "\\mod ", 74),
        CompletionItem("\\quad", "\\quad ␣", "\\quad ", 78),
        CompletionItem("\\qquad", "\\qquad ␣␣", "\\qquad ", 74),
        CompletionItem("\\enspace", "\\enspace", "\\enspace ", 68),
        CompletionItem("\\hspace", "\\hspace{ }", "\\hspace{$A}", 68),

        // 箭头、希腊变体与物理/几何符号
        CompletionItem("\\implies", "\\implies ⟹", "\\implies ", 88),
        CompletionItem("\\iff", "\\iff ⟺", "\\iff ", 88),
        CompletionItem("\\impliedby", "\\impliedby ⟸", "\\impliedby ", 74),
        CompletionItem("\\uparrow", "\\uparrow ↑", "\\uparrow ", 78),
        CompletionItem("\\downarrow", "\\downarrow ↓", "\\downarrow ", 78),
        CompletionItem("\\updownarrow", "\\updownarrow ↕", "\\updownarrow ", 72),
        CompletionItem("\\Uparrow", "\\Uparrow ⇑", "\\Uparrow ", 72),
        CompletionItem("\\Downarrow", "\\Downarrow ⇓", "\\Downarrow ", 72),
        CompletionItem("\\nearrow", "\\nearrow ↗", "\\nearrow ", 74),
        CompletionItem("\\searrow", "\\searrow ↘", "\\searrow ", 74),
        CompletionItem("\\swarrow", "\\swarrow ↙", "\\swarrow ", 68),
        CompletionItem("\\nwarrow", "\\nwarrow ↖", "\\nwarrow ", 68),
        CompletionItem("\\hookrightarrow", "\\hookrightarrow ↪", "\\hookrightarrow ", 74),
        CompletionItem("\\rightleftharpoons", "\\rightleftharpoons ⇌", "\\rightleftharpoons ", 78),
        CompletionItem("\\longrightarrow", "\\longrightarrow ⟶", "\\longrightarrow ", 76),
        CompletionItem("\\longleftarrow", "\\longleftarrow ⟵", "\\longleftarrow ", 72),
        CompletionItem("\\longleftrightarrow", "\\longleftrightarrow ⟷", "\\longleftrightarrow ", 70),
        CompletionItem("\\Longrightarrow", "\\Longrightarrow ⟹", "\\Longrightarrow ", 76),
        CompletionItem("\\Longleftarrow", "\\Longleftarrow ⟸", "\\Longleftarrow ", 72),
        CompletionItem("\\Longleftrightarrow", "\\Longleftrightarrow ⟺", "\\Longleftrightarrow ", 74),
        CompletionItem("\\longmapsto", "\\longmapsto ⟼", "\\longmapsto ", 70),
        CompletionItem("\\Upsilon", "\\Upsilon Υ", "\\Upsilon ", 72),
        CompletionItem("\\varpi", "\\varpi ϖ", "\\varpi ", 68),
        CompletionItem("\\varrho", "\\varrho ϱ", "\\varrho ", 68),
        CompletionItem("\\varsigma", "\\varsigma ς", "\\varsigma ", 68),
        CompletionItem("\\hbar", "\\hbar ℏ", "\\hbar ", 82),
        CompletionItem("\\ell", "\\ell ℓ", "\\ell ", 82),
        CompletionItem("\\Re", "\\Re ℜ", "\\Re ", 76),
        CompletionItem("\\Im", "\\Im ℑ", "\\Im ", 76),
        CompletionItem("\\wp", "\\wp ℘", "\\wp ", 68),
        CompletionItem("\\aleph", "\\aleph ℵ", "\\aleph ", 72),
        CompletionItem("\\square", "\\square □", "\\square ", 76),
        CompletionItem("\\blacksquare", "\\blacksquare ■", "\\blacksquare ", 72),
        CompletionItem("\\checkmark", "\\checkmark ✓", "\\checkmark ", 72),
        CompletionItem("\\prime", "\\prime ′", "\\prime ", 74)
    )

    private val ENTRY_COMPARATOR = compareByDescending<CompletionItem> { it.priority }
        .thenBy { it.command.length }
        .thenBy { it.command }

    private val sortedEntries: List<CompletionItem> = entries.sortedWith(ENTRY_COMPARATOR)

    internal val allEntries: List<CompletionItem>
        get() = entries

    /**
     * 按命令前缀返回最多 [limit] 条候选；[prefix] 须以 `\` 开头且长度不少于 2。
     * 直接遍历初始化阶段预排序好的 [sortedEntries]，消除查询期排序分配。
     */
    fun suggest(prefix: String, limit: Int = 8): List<CompletionItem> {
        if (limit <= 0 || prefix.length < 2 || !prefix.startsWith('\\')) return emptyList()

        val result = ArrayList<CompletionItem>(limit)
        val seen = HashSet<String>(limit * 2)
        val caseInsensitiveMatches = ArrayList<CompletionItem>()

        for (item in sortedEntries) {
            if (item.command.startsWith(prefix)) {
                if (seen.add(item.command)) {
                    result.add(item)
                    if (result.size >= limit) return result
                }
            } else if (item.command.startsWith(prefix, ignoreCase = true)) {
                caseInsensitiveMatches.add(item)
            }
        }

        for (item in caseInsensitiveMatches) {
            if (seen.add(item.command)) {
                result.add(item)
                if (result.size >= limit) return result
            }
        }
        return result
    }

    /**
     * 根据光标右侧已有上下文决定最终插入模板：
     * - 若右侧紧跟 `{` 且模板以 `command{` 开头，则仅替换命令名避免重复插入 `{}{}`；
     * - 若右侧紧跟空格且无锚点模板自带尾随空格，则去掉尾随空格避免产生双空格。
     */
    fun resolveInsertTemplate(item: CompletionItem, text: String, cmdRange: IntRange): String {
        val nextChar = text.getOrNull(cmdRange.last + 1)
        if (nextChar == '{' && item.insert.startsWith("${item.command}{")) {
            return item.command
        }
        if (nextChar == ' ' && item.insert.endsWith(" ") && !item.insert.contains(LatexBuffer.ANCHOR)) {
            return item.insert.trimEnd()
        }
        return item.insert
    }
}
