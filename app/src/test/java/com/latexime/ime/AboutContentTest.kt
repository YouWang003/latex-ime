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
        val zhDateRegex = Regex("""\d{4}年\d{1,2}月\d{1,2}日""")
        assertTrue(zhDateRegex.matches(AboutContent.LEGAL_UPDATED_DATE))
        assertTrue(AboutContent.LEGAL_UPDATED_DATE_EN.isNotBlank())

        val ids = listOf("user_agreement", "disclaimer", "privacy_policy")
        assertEquals(ids, AboutContent.legalDocs(english = false).map { it.id })
        assertEquals(ids, AboutContent.legalDocs(english = true).map { it.id })

        for (doc in AboutContent.legalDocs(english = false)) {
            assertTrue("文档 ${doc.id} 标题不能为空", doc.title.isNotBlank())
            assertTrue("文档 ${doc.id} 摘要不能为空", doc.subtitle.isNotBlank())
            assertTrue("文档 ${doc.id} 缺少更新与生效日期", zhDateRegex.matches(doc.updatedDate))
            assertTrue("文档 ${doc.id} 正文不能为空", doc.body.isNotBlank())
            assertEquals(doc, AboutContent.findLegalDoc(doc.id, english = false))
        }

        for (doc in AboutContent.legalDocs(english = true)) {
            assertTrue("English doc ${doc.id} title missing", doc.title.isNotBlank())
            assertTrue("English doc ${doc.id} subtitle missing", doc.subtitle.isNotBlank())
            assertEquals(AboutContent.LEGAL_UPDATED_DATE_EN, doc.updatedDate)
            assertTrue("English doc ${doc.id} body missing", doc.body.isNotBlank())
            assertEquals(doc, AboutContent.findLegalDoc(doc.id, english = true))
        }

        val privacyZh = AboutContent.findLegalDoc("privacy_policy", english = false)!!
        assertTrue(privacyZh.body.contains("INTERNET") && privacyZh.body.contains("本地"))
        val privacyEn = AboutContent.findLegalDoc("privacy_policy", english = true)!!
        assertTrue(privacyEn.body.contains("INTERNET") && privacyEn.body.contains("device"))
        assertNull(AboutContent.findLegalDoc("unknown_doc"))
    }

    @Test
    fun licenseItemsMatchRuntimeAndReferenceComponentsOnly() {
        val ids = listOf("katex", "katex_fonts", "kotlin", "aosp", "miuix")
        assertEquals(ids, AboutContent.licenseItems(english = false).map { it.id })
        assertEquals(ids, AboutContent.licenseItems(english = true).map { it.id })

        for (english in listOf(false, true)) {
            for (item in AboutContent.licenseItems(english)) {
                assertTrue("开源项 ${item.id} 名称不能为空", item.name.isNotBlank())
                assertTrue("开源项 ${item.id} 许可证标识不能为空", item.licenseSpdx.isNotBlank())
                assertTrue("开源项 ${item.id} 简介不能为空", item.summary.isNotBlank())
                assertTrue("开源项 ${item.id} URL 格式非法", item.url.startsWith("https://"))
                assertTrue("开源项 ${item.id} 说明不能为空", item.licenseText.isNotBlank())
                assertTrue("开源项 ${item.id} 缺少标准 SPDX 标识", item.licenseText.contains("SPDX-License-Identifier:"))
                assertTrue("开源项 ${item.id} 缺少上游协议链接", item.licenseText.contains("License URL:"))
                assertFalse("开源项 ${item.id} 不应包含测试框架 JUnit", item.name.contains("JUnit", ignoreCase = true))
                assertNotNull(AboutContent.findLicense(item.id, english))
            }
        }

        assertNull(AboutContent.findLicense("junit"))
    }

    @Test
    fun repositoryLicenseFilesArePresentAndConsistent() {
        val licenseFile = listOf(File("../LICENSE"), File("LICENSE")).firstOrNull { it.isFile }
        assertNotNull("仓库根目录缺少 LICENSE 文件", licenseFile)
        val licenseText = licenseFile!!.readText()
        assertTrue(licenseText.contains("MIT License"))
        assertTrue(licenseText.contains("YouWang003"))

        val noticesFile = listOf(File("../THIRD_PARTY_NOTICES.md"), File("THIRD_PARTY_NOTICES.md"))
            .firstOrNull { it.isFile }
        assertNotNull("仓库根目录缺少 THIRD_PARTY_NOTICES.md 文件", noticesFile)
        val noticesText = noticesFile!!.readText()
        assertTrue(noticesText.contains("KaTeX"))
        assertTrue(noticesText.contains("OFL-1.1"))
        assertTrue(noticesText.contains("Apache-2.0"))
    }
}
