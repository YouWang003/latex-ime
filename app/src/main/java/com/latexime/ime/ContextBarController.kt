package com.latexime.ime

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 动态结构上下文操作条控制器（矩阵增删行列、大算子上下限/预设/微分、根次补全及矩阵维度选择）。
 *
 * 通过签名比对跳过无变化重建，并复用子 Chip 视图，避免高频打字期间反复销毁与膨胀 XML。
 */
class ContextBarController(
    private var context: Context,
    private val inflater: LayoutInflater,
    private val scroll: HorizontalScrollView,
    private val bar: LinearLayout,
    private val onHaptic: () -> Unit,
    private val onRequestRefresh: () -> Unit,
    private val onDismissCompletion: () -> Boolean
) {

    private class ChipAction(
        val label: String,
        val onClick: () -> Unit
    )

    var pendingMatrixPickerEnv: String? = null
        private set

    private var lastSignature: String? = null

    fun clearPendingMatrixPicker() {
        pendingMatrixPickerEnv = null
    }

    fun updateLocale(localizedContext: Context) {
        context = localizedContext
        lastSignature = null
    }

    fun openMatrixPicker(env: String, buffer: LatexBuffer) {
        pendingMatrixPickerEnv = env
        onDismissCompletion()
        update(buffer, force = true)
    }

    fun update(buffer: LatexBuffer, force: Boolean = false) {
        val pickerEnv = pendingMatrixPickerEnv
        if (pickerEnv != null) {
            val sig = "picker:$pickerEnv"
            if (!force && sig == lastSignature && scroll.visibility == View.VISIBLE) return
            lastSignature = sig
            val actions = buildPickerActions(pickerEnv, buffer)
            renderChips(actions, scrollToStart = true)
            return
        }

        val ctx = LatexStructureHelper.detectContext(buffer.text, buffer.cursor)
        if (ctx == null) {
            if (lastSignature != null || scroll.visibility != View.GONE) {
                lastSignature = null
                scroll.visibility = View.GONE
            }
            return
        }

        val sig = buildContextSignature(ctx)
        if (!force && sig == lastSignature && scroll.visibility == View.VISIBLE) {
            return
        }
        lastSignature = sig
        val actions = buildContextActions(ctx, buffer)
        renderChips(actions, scrollToStart = false)
    }

    private fun buildContextSignature(ctx: LatexStructureHelper.StructureContext): String = when (ctx) {
        is LatexStructureHelper.StructureContext.MatrixContext ->
            "matrix:${ctx.rowIndex > 0}:${ctx.rowIndex < ctx.rowCount - 1}:" +
                "${ctx.supportsColumnOps}:${ctx.rowCount > 1}:${ctx.colCount > 1}"
        is LatexStructureHelper.StructureContext.BigOpContext ->
            "bigop:${ctx.op}"
        is LatexStructureHelper.StructureContext.SqrtContext ->
            "sqrt:${ctx.indexRange == null}"
    }

    private fun buildPickerActions(env: String, buffer: LatexBuffer): List<ChipAction> {
        val actions = ArrayList<ChipAction>(8)
        if (env == "cases" || env == "aligned") {
            for (rows in listOf(2, 3, 4)) {
                actions.add(ChipAction(context.getString(R.string.ctx_rows_fmt, rows)) {
                    pendingMatrixPickerEnv = null
                    onDismissCompletion()
                    val cols = if (env == "cases") 2 else 1
                    buffer.insertTemplate(LatexStructureHelper.buildMatrixTemplate(env, rows, cols))
                    onRequestRefresh()
                })
            }
        } else {
            for ((r, c) in listOf(2 to 2, 3 to 3, 2 to 3, 3 to 2, 3 to 1, 1 to 3)) {
                actions.add(ChipAction("${r}×${c}") {
                    pendingMatrixPickerEnv = null
                    onDismissCompletion()
                    buffer.insertTemplate(LatexStructureHelper.buildMatrixTemplate(env, r, c))
                    onRequestRefresh()
                })
            }
        }
        actions.add(ChipAction(context.getString(R.string.ctx_cancel)) {
            pendingMatrixPickerEnv = null
            update(buffer, force = true)
        })
        return actions
    }

    private fun buildContextActions(
        ctx: LatexStructureHelper.StructureContext,
        buffer: LatexBuffer
    ): List<ChipAction> {
        val actions = ArrayList<ChipAction>(8)
        when (ctx) {
            is LatexStructureHelper.StructureContext.MatrixContext -> {
                if (ctx.rowIndex > 0) {
                    actions.add(ChipAction(context.getString(R.string.ctx_row_up)) {
                        val hadCompletion = onDismissCompletion()
                        val target = LatexStructureHelper.moveMatrixCellVertical(buffer.text, buffer.cursor, -1)
                        if (target != null && buffer.setCursor(target)) {
                            onRequestRefresh()
                        } else if (hadCompletion) {
                            // 仅收起补全栏由调用方按需处理
                            onRequestRefresh()
                        }
                    })
                }
                if (ctx.rowIndex < ctx.rowCount - 1) {
                    actions.add(ChipAction(context.getString(R.string.ctx_row_down)) {
                        val hadCompletion = onDismissCompletion()
                        val target = LatexStructureHelper.moveMatrixCellVertical(buffer.text, buffer.cursor, 1)
                        if (target != null && buffer.setCursor(target)) {
                            onRequestRefresh()
                        } else if (hadCompletion) {
                            onRequestRefresh()
                        }
                    })
                }
                actions.add(ChipAction(context.getString(R.string.ctx_add_row)) {
                    applyStructureEdit(buffer, LatexStructureHelper.addMatrixRowBelow(buffer.text, buffer.cursor))
                })
                if (ctx.supportsColumnOps) {
                    actions.add(ChipAction(context.getString(R.string.ctx_add_col)) {
                        applyStructureEdit(buffer, LatexStructureHelper.addMatrixColRight(buffer.text, buffer.cursor))
                    })
                }
                if (ctx.rowCount > 1) {
                    actions.add(ChipAction(context.getString(R.string.ctx_del_row)) {
                        applyStructureEdit(buffer, LatexStructureHelper.removeMatrixRow(buffer.text, buffer.cursor))
                    })
                }
                if (ctx.supportsColumnOps && ctx.colCount > 1) {
                    actions.add(ChipAction(context.getString(R.string.ctx_del_col)) {
                        applyStructureEdit(buffer, LatexStructureHelper.removeMatrixCol(buffer.text, buffer.cursor))
                    })
                }
                if (ctx.supportsColumnOps) {
                    actions.add(ChipAction(context.getString(R.string.ctx_cycle_delim)) {
                        applyStructureEdit(buffer, LatexStructureHelper.cycleMatrixEnv(buffer.text, buffer.cursor))
                    })
                }
            }
            is LatexStructureHelper.StructureContext.BigOpContext -> {
                actions.add(ChipAction(context.getString(R.string.ctx_sub)) {
                    applyStructureEdit(buffer, LatexStructureHelper.focusOrAddSub(buffer.text, buffer.cursor))
                })
                if (ctx.op != "\\lim") {
                    actions.add(ChipAction(context.getString(R.string.ctx_sup)) {
                        applyStructureEdit(buffer, LatexStructureHelper.focusOrAddSup(buffer.text, buffer.cursor))
                    })
                }
                when (ctx.op) {
                    "\\int", "\\iint", "\\iiint", "\\oint" -> {
                        actions.add(ChipAction("dx") {
                            applyStructureEdit(buffer, LatexStructureHelper.appendDifferential(buffer.text, buffer.cursor, "x"))
                        })
                        actions.add(ChipAction("dt") {
                            applyStructureEdit(buffer, LatexStructureHelper.appendDifferential(buffer.text, buffer.cursor, "t"))
                        })
                        actions.add(ChipAction("0→∞") {
                            applyStructureEdit(buffer, LatexStructureHelper.applyBigOpPreset(buffer.text, buffer.cursor, "0", "\\infty"))
                        })
                        actions.add(ChipAction("-∞→+∞") {
                            applyStructureEdit(buffer, LatexStructureHelper.applyBigOpPreset(buffer.text, buffer.cursor, "-\\infty", "+\\infty"))
                        })
                    }
                    "\\sum", "\\prod", "\\bigcup", "\\bigcap", "\\bigoplus", "\\bigotimes" -> {
                        actions.add(ChipAction("i=1→n") {
                            applyStructureEdit(buffer, LatexStructureHelper.applyBigOpPreset(buffer.text, buffer.cursor, "i=1", "n"))
                        })
                        actions.add(ChipAction("k=0→∞") {
                            applyStructureEdit(buffer, LatexStructureHelper.applyBigOpPreset(buffer.text, buffer.cursor, "k=0", "\\infty"))
                        })
                    }
                    "\\lim" -> {
                        actions.add(ChipAction("x→0") {
                            applyStructureEdit(buffer, LatexStructureHelper.applyBigOpPreset(buffer.text, buffer.cursor, "x \\to 0", null))
                        })
                        actions.add(ChipAction("x→∞") {
                            applyStructureEdit(buffer, LatexStructureHelper.applyBigOpPreset(buffer.text, buffer.cursor, "x \\to \\infty", null))
                        })
                        actions.add(ChipAction("n→∞") {
                            applyStructureEdit(buffer, LatexStructureHelper.applyBigOpPreset(buffer.text, buffer.cursor, "n \\to \\infty", null))
                        })
                    }
                }
            }
            is LatexStructureHelper.StructureContext.SqrtContext -> {
                val label = context.getString(
                    if (ctx.indexRange == null) R.string.ctx_add_root_index else R.string.ctx_root_index
                )
                actions.add(ChipAction(label) {
                    applyStructureEdit(buffer, LatexStructureHelper.focusOrAddRootIndex(buffer.text, buffer.cursor))
                })
            }
        }
        return actions
    }

    private fun renderChips(actions: List<ChipAction>, scrollToStart: Boolean) {
        while (bar.childCount < actions.size) {
            val chip = inflater.inflate(R.layout.item_completion_chip, bar, false) as TextView
            chip.setOnClickListener { v ->
                val action = v.tag as? ChipAction ?: return@setOnClickListener
                onHaptic()
                action.onClick()
            }
            bar.addView(chip)
        }

        val chipColor = context.resources.getColor(R.color.chip_text, context.theme)
        for (i in 0 until bar.childCount) {
            val child = bar.getChildAt(i) as? TextView ?: continue
            if (i < actions.size) {
                val act = actions[i]
                child.visibility = View.VISIBLE
                child.tag = act
                child.text = act.label
                child.setBackgroundResource(R.drawable.bg_chip)
                child.setTextColor(chipColor)
            } else {
                child.visibility = View.GONE
                child.tag = null
            }
        }

        scroll.visibility = View.VISIBLE
        if (scrollToStart) {
            scroll.scrollTo(0, 0)
        }
    }

    private fun applyStructureEdit(buffer: LatexBuffer, result: LatexStructureHelper.EditResult?) {
        if (result == null) return
        onDismissCompletion()
        buffer.set(result.text, result.cursor, recordUndo = true)
        onRequestRefresh()
    }
}
