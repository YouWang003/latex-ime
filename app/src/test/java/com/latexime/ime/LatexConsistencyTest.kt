package com.latexime.ime

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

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

    @Test
    fun landscapeLayoutsKeepViewIdsAndCompactHeight() {
        val portInput = resolveProjectFile("src/main/res/layout/input_view.xml")
        val landInput = resolveProjectFile("src/main/res/layout-land/input_view.xml")
        val portSymbols = resolveProjectFile("src/main/res/layout/layout_symbols.xml")
        val landSymbols = resolveProjectFile("src/main/res/layout-land/layout_symbols.xml")
        val landDimens = resolveProjectFile("src/main/res/values-land/dimens.xml")
        val imeService = resolveProjectFile("src/main/java/com/latexime/ime/LaTeXImeService.kt")

        assertEquals(
            "横屏与竖屏 input_view.xml 的视图 ID 集合必须完全一致",
            extractIds(portInput),
            extractIds(landInput)
        )
        assertEquals(
            "横屏与竖屏 layout_symbols.xml 的视图 ID 集合必须完全一致",
            extractIds(portSymbols),
            extractIds(landSymbols)
        )

        val dimens = parseDpDimens(landDimens)
        val staticHeightDp =
            dimens.getValue("kb_vertical_padding") * 2 +
                dimens.getValue("preview_height") +
                dimens.getValue("hint_min_height") +
                dimens.getValue("panel_content_height") +
                dimens.getValue("key_height_bottom") +
                11
        assertTrue(
            "横屏键盘静态总高 ($staticHeightDp dp) 应控制在 280dp 以内以适配 360dp 矮屏",
            staticHeightDp <= 280
        )

        val serviceCode = imeService.readText()
        assertTrue(
            "onConfigurationChanged 应检测 newConfig.orientation 与 lastOrientation 变化",
            serviceCode.contains("newConfig.orientation") && serviceCode.contains("lastOrientation")
        )
    }

    private fun resolveProjectFile(relPath: String): File {
        val file = listOf(File(relPath), File("app/$relPath")).firstOrNull { it.isFile }
        assertNotNull("未找到项目文件: $relPath", file)
        return file!!
    }

    private fun extractIds(xmlFile: File): Set<String> {
        val regex = Regex("""@\+id/([A-Za-z0-9_]+)""")
        return regex.findAll(xmlFile.readText()).map { it.groupValues[1] }.toSet()
    }

    private fun parseDpDimens(xmlFile: File): Map<String, Int> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(xmlFile)
        val nodes = doc.getElementsByTagName("dimen")
        val map = HashMap<String, Int>(nodes.length)
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            val name = el.getAttribute("name")
            val text = el.textContent?.trim().orEmpty()
            if (name.isNotEmpty() && text.endsWith("dp")) {
                text.removeSuffix("dp").toIntOrNull()?.let { map[name] = it }
            }
        }
        return map
    }
}
