package com.latexime.ime

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutContentTest {

    @Test
    fun legalDocsContainAllRequiredSectionsAndValidDates() {
        val dateRegex = Regex("""\d{4}年\d{1,2}月\d{1,2}日""")
        assertTrue(dateRegex.matches(AboutContent.LEGAL_UPDATED_DATE))

        val ids = AboutContent.legalDocs.map { it.id }
        assertEquals(listOf("user_agreement", "disclaimer", "privacy_policy"), ids)

        for (doc in AboutContent.legalDocs) {
            assertTrue("文档 ${doc.id} 标题不能为空", doc.title.isNotBlank())
            assertTrue("文档 ${doc.id} 摘要不能为空", doc.subtitle.isNotBlank())
            assertTrue("文档 ${doc.id} 缺少更新与生效日期", dateRegex.matches(doc.updatedDate))
            assertTrue("文档 ${doc.id} 正文不能为空", doc.body.isNotBlank())
            assertEquals(doc, AboutContent.findLegalDoc(doc.id))
        }

        val privacy = AboutContent.findLegalDoc("privacy_policy")!!
        assertTrue(privacy.body.contains("INTERNET") && privacy.body.contains("本地"))
        assertNull(AboutContent.findLegalDoc("unknown_doc"))
    }

    @Test
    fun licenseItemsMatchRuntimeAndReferenceComponentsOnly() {
        val ids = AboutContent.licenseItems.map { it.id }
        assertEquals(listOf("katex", "katex_fonts", "kotlin", "aosp", "miuix"), ids)

        for (item in AboutContent.licenseItems) {
            assertTrue("开源项 ${item.id} 名称不能为空", item.name.isNotBlank())
            assertTrue("开源项 ${item.id} 许可证标识不能为空", item.licenseSpdx.isNotBlank())
            assertTrue("开源项 ${item.id} 简介不能为空", item.summary.isNotBlank())
            assertTrue("开源项 ${item.id} URL 格式非法", item.url.startsWith("https://"))
            assertTrue("开源项 ${item.id} 说明不能为空", item.licenseText.isNotBlank())
            assertTrue("开源项 ${item.id} 缺少标准 SPDX 标识", item.licenseText.contains("SPDX-License-Identifier:"))
            assertTrue("开源项 ${item.id} 缺少上游协议链接", item.licenseText.contains("License URL:"))
            assertFalse("开源项 ${item.id} 不应包含测试框架 JUnit", item.name.contains("JUnit", ignoreCase = true))
            assertNotNull(AboutContent.findLicense(item.id))
        }

        assertNull(AboutContent.findLicense("junit"))
    }

    @Test
    fun repositoryLicenseFilesArePresentAndConsistent() {
        val licenseFile = listOf(File("../LICENSE"), File("LICENSE")).firstOrNull { it.isFile }
        assertNotNull("仓库根目录缺少 LICENSE 文件", licenseFile)
        val licenseText = licenseFile!!.readText()
        assertTrue(licenseText.contains("MIT License"))
        assertTrue(licenseText.contains("LaTeX IME Contributors"))

        val noticesFile = listOf(File("../THIRD_PARTY_NOTICES.md"), File("THIRD_PARTY_NOTICES.md"))
            .firstOrNull { it.isFile }
        assertNotNull("仓库根目录缺少 THIRD_PARTY_NOTICES.md 文件", noticesFile)
        val noticesText = noticesFile!!.readText()
        assertTrue(noticesText.contains("KaTeX"))
        assertTrue(noticesText.contains("OFL-1.1"))
        assertTrue(noticesText.contains("Apache-2.0"))
        assertTrue(noticesText.contains("EPL-1.0"))
    }
}
