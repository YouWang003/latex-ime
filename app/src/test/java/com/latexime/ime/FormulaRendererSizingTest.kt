package com.latexime.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormulaRendererSizingTest {

    @Test
    fun parseMeasureJsonHandlesQuotedUnquotedAndInvalidPayloads() {
        assertNull(FormulaExportCapturer.parseMeasureJson(null))
        assertNull(FormulaExportCapturer.parseMeasureJson(""))
        assertNull(FormulaExportCapturer.parseMeasureJson("null"))
        assertNull(FormulaExportCapturer.parseMeasureJson("\"\""))
        assertNull(FormulaExportCapturer.parseMeasureJson("{\"w\":0,\"h\":100}"))

        val plain = FormulaExportCapturer.parseMeasureJson("""{"w":320,"h":140}""")
        assertNotNull(plain)
        assertEquals(320f, plain!!.first, 0.01f)
        assertEquals(140f, plain.second, 0.01f)

        val quoted = FormulaExportCapturer.parseMeasureJson(""""{\"w\":245.5,\"h\":88.25}"""")
        assertNotNull(quoted)
        assertEquals(245.5f, quoted!!.first, 0.01f)
        assertEquals(88.25f, quoted.second, 0.01f)
    }

    @Test
    fun computeExportSizingEnforcesMinimumFloorAndProportionalCap() {
        // 小公式：触发 160dp × 64dp 最小画布保底（3.0x 密度下为 480×192）
        val small = FormulaExportCapturer.computeExportSizing(
            rawJsResult = """{"w":60,"h":30}""",
            baseW = 800,
            baseH = 240,
            exportFontPx = 52f,
            density = 3.0f
        )
        assertEquals(480, small.targetW)
        assertEquals(192, small.targetH)
        assertEquals(52f, small.adjustedFontPx, 0.01f)

        // 超宽公式：等比限幅在 MAX_EXPORT_EDGE 与 MAX_EXPORT_PIXELS 内，字号按同一比例同步缩小
        val huge = FormulaExportCapturer.computeExportSizing(
            rawJsResult = """{"w":3000,"h":1200}""",
            baseW = 800,
            baseH = 240,
            exportFontPx = 52f,
            density = 2.0f
        )
        assertTrue(huge.targetW <= FormulaExportCapturer.MAX_EXPORT_EDGE)
        assertTrue(huge.targetH <= FormulaExportCapturer.MAX_EXPORT_EDGE)
        assertTrue(huge.targetW.toLong() * huge.targetH.toLong() <= FormulaExportCapturer.MAX_EXPORT_PIXELS)
        assertTrue(huge.adjustedFontPx < 52f)
        assertEquals(2.5f, huge.targetW.toFloat() / huge.targetH.toFloat(), 0.05f)
    }

    @Test
    fun computeRemainingTimeoutMsEnforcesSingleDeadlineBudget() {
        assertEquals(
            3200L,
            FormulaExportCapturer.computeRemainingTimeoutMs(
                deadlineUptimeMs = 10_000L,
                nowUptimeMs = 6_800L,
                maxDelayMs = 5_000L
            )
        )
        assertEquals(
            4000L,
            FormulaExportCapturer.computeRemainingTimeoutMs(
                deadlineUptimeMs = 10_000L,
                nowUptimeMs = 5_000L,
                maxDelayMs = 4_000L
            )
        )
        assertEquals(
            0L,
            FormulaExportCapturer.computeRemainingTimeoutMs(
                deadlineUptimeMs = 10_000L,
                nowUptimeMs = 10_000L,
                maxDelayMs = 5_000L
            )
        )
        assertEquals(
            0L,
            FormulaExportCapturer.computeRemainingTimeoutMs(
                deadlineUptimeMs = 10_000L,
                nowUptimeMs = 11_200L,
                maxDelayMs = 5_000L
            )
        )
    }
}
