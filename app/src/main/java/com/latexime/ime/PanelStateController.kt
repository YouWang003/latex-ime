package com.latexime.ime

/**
 * 键盘主面板状态机：统一管理当前面板模式、符号/历史面板锁定状态及当前符号分类索引。
 *
 * 所有状态切换均为纯内存操作（不依赖 Android Context），便于直接由 JVM 单测覆盖。
 */
class PanelStateController {

    enum class PanelMode {
        LETTERS,
        NUMPAD,
        SYMBOLS,
        HISTORY
    }

    var mode: PanelMode = PanelMode.LETTERS
        private set

    /** 符号面板锁定开关：默认解锁（插完一个符号后自动返回字母键盘）。 */
    var symbolLocked: Boolean = false
        private set

    /** 历史面板锁定开关：默认锁定（点选历史公式后停留在历史页便于直接输出/转图）。 */
    var historyLocked: Boolean = true
        private set

    /** 左侧符号分类当前选中的下标。 */
    var selectedSymbolCategory: Int = 0
        private set

    /**
     * 切换主面板模式；保留各面板锁定状态与分类记忆，不重置锁开关。
     */
    fun selectMode(next: PanelMode): Boolean {
        if (mode == next) return false
        mode = next
        return true
    }

    /** 切换符号面板锁定状态并返回最新值。 */
    fun toggleSymbolLock(): Boolean {
        symbolLocked = !symbolLocked
        return symbolLocked
    }

    /** 切换历史面板锁定状态并返回最新值。 */
    fun toggleHistoryLock(): Boolean {
        historyLocked = !historyLocked
        return historyLocked
    }

    /**
     * 更新左侧符号分类下标；切换分类不会重置 [symbolLocked]。
     */
    fun selectSymbolCategory(index: Int, categoryCount: Int): Int {
        if (categoryCount <= 0) {
            selectedSymbolCategory = 0
            return 0
        }
        val safe = index.coerceIn(0, categoryCount - 1)
        selectedSymbolCategory = safe
        return safe
    }

    /**
     * 符号插入完成后的模式决策：
     * - 未锁定且处于符号页时自动跳回字母键盘；
     * - 已锁定时留在符号页，允许继续输入更多符号或切换分类。
     */
    fun onSymbolInserted(): PanelMode {
        if (mode == PanelMode.SYMBOLS && !symbolLocked) {
            mode = PanelMode.LETTERS
        }
        return mode
    }

    /** 点击符号面板左下角「返回」按钮：切回字母键盘并保留锁定及分类记忆。 */
    fun onReturnFromSymbols(): PanelMode {
        mode = PanelMode.LETTERS
        return mode
    }

    /**
     * 历史记录公式选中后的模式决策：
     * - 默认锁定停留在历史页，方便直接点击「输出」或导图；
     * - 若手动解锁则自动跳回字母键盘。
     */
    fun onHistoryFormulaPicked(): PanelMode {
        if (mode == PanelMode.HISTORY && !historyLocked) {
            mode = PanelMode.LETTERS
        }
        return mode
    }
}
