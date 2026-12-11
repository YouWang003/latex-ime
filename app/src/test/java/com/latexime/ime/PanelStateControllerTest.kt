package com.latexime.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelStateControllerTest {

    @Test
    fun defaultLockStatesMatchExpectedDefaults() {
        val state = PanelStateController()
        assertEquals(PanelStateController.PanelMode.LETTERS, state.mode)
        assertFalse(state.symbolLocked)
        assertTrue(state.historyLocked)
        assertEquals(0, state.selectedSymbolCategory)
    }

    @Test
    fun unlockedSymbolPanelReturnsToLettersAfterInsert() {
        val state = PanelStateController()
        state.selectMode(PanelStateController.PanelMode.SYMBOLS)
        assertFalse(state.symbolLocked)

        val next = state.onSymbolInserted()
        assertEquals(PanelStateController.PanelMode.LETTERS, next)
        assertEquals(PanelStateController.PanelMode.LETTERS, state.mode)
    }

    @Test
    fun lockedSymbolPanelStaysInSymbolsForMultipleInserts() {
        val state = PanelStateController()
        state.selectMode(PanelStateController.PanelMode.SYMBOLS)
        assertTrue(state.toggleSymbolLock())

        assertEquals(PanelStateController.PanelMode.SYMBOLS, state.onSymbolInserted())
        assertEquals(PanelStateController.PanelMode.SYMBOLS, state.onSymbolInserted())
        assertEquals(PanelStateController.PanelMode.SYMBOLS, state.mode)

        // 解锁后再插入即恢复自动跳回字母键盘
        assertFalse(state.toggleSymbolLock())
        assertEquals(PanelStateController.PanelMode.LETTERS, state.onSymbolInserted())
    }

    @Test
    fun switchingSymbolCategoriesPreservesLockState() {
        val state = PanelStateController()
        state.selectMode(PanelStateController.PanelMode.SYMBOLS)
        state.toggleSymbolLock()

        state.selectSymbolCategory(3, LatexSymbols.categories.size)
        assertTrue(state.symbolLocked)
        assertEquals(3, state.selectedSymbolCategory)

        state.selectSymbolCategory(6, LatexSymbols.categories.size)
        assertTrue(state.symbolLocked)
        assertEquals(6, state.selectedSymbolCategory)

        state.toggleSymbolLock()
        state.selectSymbolCategory(1, LatexSymbols.categories.size)
        assertFalse(state.symbolLocked)
        assertEquals(1, state.selectedSymbolCategory)
    }

    @Test
    fun returningToLettersAndReenteringSymbolsPreservesLockAndCategory() {
        val state = PanelStateController()
        state.selectMode(PanelStateController.PanelMode.SYMBOLS)
        state.toggleSymbolLock()
        state.selectSymbolCategory(4, LatexSymbols.categories.size)

        // 点击「返回」或顶部「字母」Tab
        assertEquals(PanelStateController.PanelMode.LETTERS, state.onReturnFromSymbols())
        assertTrue(state.symbolLocked)

        // 再次切回符号面板，锁状态与上次分类仍然保持
        state.selectMode(PanelStateController.PanelMode.SYMBOLS)
        assertTrue(state.symbolLocked)
        assertEquals(4, state.selectedSymbolCategory)
        assertEquals(PanelStateController.PanelMode.SYMBOLS, state.onSymbolInserted())
    }

    @Test
    fun historyPanelStaysLockedByDefaultAndRespectsUnlock() {
        val state = PanelStateController()
        state.selectMode(PanelStateController.PanelMode.HISTORY)

        // 默认锁定：选中历史公式后停留在历史页便于直接点击输出或导图
        assertEquals(PanelStateController.PanelMode.HISTORY, state.onHistoryFormulaPicked())

        // 手动解锁后：选中历史公式跳回字母键盘
        assertFalse(state.toggleHistoryLock())
        assertEquals(PanelStateController.PanelMode.LETTERS, state.onHistoryFormulaPicked())
    }
}
