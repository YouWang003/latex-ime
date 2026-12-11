package com.latexime.ime

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LatexConsistencyTest {

    private val beginRegex = Regex("""\\begin\{([a-zA-Z]+)\}""")

    @Test
    fun completerAndSymbolEnvsAreAllRegisteredInMatrixEnvs() {
        for (item in LatexCompleter.allEntries) {
            for (m in beginRegex.findAll(item.insert)) {
                val env = m.groupValues[1]
                assertTrue(
                    "补全项 ${item.command} 使用的环境 $env 未注册到 LatexRegistry.MATRIX_ENVS",
                    env in LatexRegistry.MATRIX_ENVS
                )
            }
        }
        for (cat in LatexSymbols.categories) {
            for (key in cat.keys) {
                for (m in beginRegex.findAll(key.insert)) {
                    val env = m.groupValues[1]
                    assertTrue(
                        "符号 ${key.label} 使用的环境 $env 未注册到 LatexRegistry.MATRIX_ENVS",
                        env in LatexRegistry.MATRIX_ENVS
                    )
                }
            }
        }
    }

    @Test
    fun editableBigOpsSubsetIsFullyContainedInBigOps() {
        for (op in LatexRegistry.EDITABLE_BIG_OPS_DESC) {
            assertTrue(
                "EDITABLE_BIG_OPS_DESC 中的 $op 缺失于 LatexRegistry.BIG_OPS",
                op in LatexRegistry.BIG_OPS
            )
        }
        for (op in LatexRegistry.INTEGRAL_OPS) {
            assertTrue(
                "INTEGRAL_OPS 中的 $op 缺失于 EDITABLE_BIG_OPS_DESC",
                op in LatexRegistry.EDITABLE_BIG_OPS_DESC
            )
        }
        for (op in LatexRegistry.BIG_OPS) {
            assertTrue(
                "大算子 $op 应包含在 NON_WRAPPABLE_COMMANDS 中避免被分式吞入",
                op in LatexRegistry.NON_WRAPPABLE_COMMANDS
            )
        }
    }

    @Test
    fun previewStaleStyleAvoidsSoftwareLayerOpacityTransition() {
        val previewHtml = listOf(
            File("src/main/assets/katex/preview.html"),
            File("app/src/main/assets/katex/preview.html")
        ).firstOrNull { it.isFile }
        assertNotNull("未找到 preview.html 资源文件", previewHtml)

        val content = previewHtml!!.readText()
        val match = Regex("""#out\.is-stale\s*\{([^}]*)\}""").find(content)
        assertNotNull("preview.html 中缺少 #out.is-stale 样式块", match)

        val block = match!!.groupValues[1]
        assertFalse(
            "#out.is-stale 不应使用 transition（软件层下会触发临时合成层扁平化）",
            block.contains("transition", ignoreCase = true)
        )
        assertFalse(
            "#out.is-stale 不应使用 opacity（软件层下会触发离屏 saveLayer）",
            block.contains("opacity", ignoreCase = true)
        )
        assertTrue(
            "#out.is-stale 应使用 var(--stale-ink) 柔化前景色",
            block.contains("var(--stale-ink)")
        )
    }
}
