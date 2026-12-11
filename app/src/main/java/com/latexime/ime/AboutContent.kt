package com.latexime.ime

/**
 * 「关于」二级页面（协议与声明、开源许可证）的静态离线内容定义。
 */
internal object AboutContent {

    const val LEGAL_UPDATED_DATE = "2026年12月11日"

    data class LegalDoc(
        val id: String,
        val title: String,
        val iconRes: Int,
        val subtitle: String,
        val updatedDate: String = LEGAL_UPDATED_DATE,
        val body: String
    )

    data class LicenseItem(
        val id: String,
        val name: String,
        val licenseSpdx: String,
        val summary: String,
        val url: String,
        val licenseText: String
    ) {
        val subtitle: String get() = "$licenseSpdx · $summary"
    }

    val legalDocs: List<LegalDoc> = listOf(
        LegalDoc(
            id = "user_agreement",
            title = "用户协议",
            iconRes = R.drawable.ic_doc,
            subtitle = "适用范围、开源授权与本地存储说明",
            body = """
                一、服务说明
                LaTeX 输入法是一款面向数学公式输入的 Android 本地输入法应用，提供离线 LaTeX 编辑、实时公式预览、源码输出以及高清公式图片导出与分享功能。本应用客户端原创代码基于 MIT License 开源。

                二、使用规范
                1. 本应用作为系统输入法服务运行，仅在您启用并切换到本输入法时响应当前输入框的编辑操作。
                2. 您通过本应用输入、导出或分享的内容均由您自行编辑并承担相应责任，请遵守相关法律法规及目标平台的使用规则。

                三、本地存储
                1. 您的偏好设置以及历史、收藏公式仅保存在本机应用私有目录中。
                2. 导出公式图片时，应用会按需生成 PNG 图片用于剪贴板复制、系统分享或相册保存；未开启“相册保留全部导出图”时会自动清理早期临时相册记录。

                四、协议更新
                本协议内容可能随版本迭代同步调整，更新后的条款将在应用内本页面直接展示。
            """.trimIndent()
        ),
        LegalDoc(
            id = "disclaimer",
            title = "免责声明",
            iconRes = R.drawable.ic_warning,
            subtitle = "兼容性、渲染边界与按现状提供说明",
            body = """
                一、按现状提供
                本应用按“现状”（AS IS）提供，不对其在所有机型、系统版本或第三方应用中的兼容性作明示或暗示的担保。

                二、公式渲染边界
                1. 预览与导图基于内置的离线 KaTeX 引擎渲染，所支持的命令及排版效果以内置 KaTeX 版本为准，可能与桌面端完整 TeX 发行版存在细微差异。
                2. 预览区光标与空槽提示框仅作编辑辅助，最终输出与导出内容均以实际源码为准。

                三、目标应用差异
                不同应用对剪贴板图片、系统分享或输入法编辑接口的支持程度不同；部分应用无法直接粘贴图片或回删已输出文本时，属于目标应用自身的限制。

                四、数据备份提示
                历史记录与收藏仅存放在本机应用数据中，清除应用数据或卸载将导致记录移除，重要公式请及时保存到外部文档。
            """.trimIndent()
        ),
        LegalDoc(
            id = "privacy_policy",
            title = "隐私政策",
            iconRes = R.drawable.ic_shield,
            subtitle = "零网络权限、纯本地数据处理说明",
            body = """
                一、不联网、不收集、不上传
                LaTeX 输入法未在应用清单中申请任何网络权限（无 INTERNET 权限），也不包含任何统计分析、广告或崩溃上报组件。您的公式编辑、命令补全、历史管理与图片生成全部在设备本地完成，不会向任何外部服务器传输数据。

                二、权限与本地数据用途
                1. 震动权限（VIBRATE）：仅在开启“按键震动反馈”后用于提供短促触感反馈。
                2. 本地配置与记录：偏好设置及历史/收藏公式仅保存在设备本地，您可随时在键盘“历史”面板清空记录。
                3. 输出、转图与分享：仅在您主动触发对应按钮时，向当前输入框提交文本，或将生成的 PNG 图片写入本地相册及系统剪贴板 / 分享接口。
                4. 外部链接跳转：仅当您在“开源许可证”详情页主动点击“浏览器打开”时，才会由系统浏览器打开对应开源项目主页。

                三、数据清除
                您可随时在系统应用设置中清除本应用数据，或停用、卸载本应用，所有本地数据将随之彻底删除。
            """.trimIndent()
        )
    )

    val licenseItems: List<LicenseItem> = listOf(
        LicenseItem(
            id = "katex",
            name = "KaTeX",
            licenseSpdx = "MIT",
            summary = "本地离线 LaTeX 数学公式渲染引擎（0.16.47）",
            url = "https://katex.org",
            licenseText = """
                SPDX-License-Identifier: MIT
                Copyright (c) 2013-2020 Khan Academy and other contributors
                License URL: https://github.com/KaTeX/KaTeX/blob/main/LICENSE

                用于顶部公式实时预览及高清 PNG 图片的离线渲染。

                Permission is hereby granted, free of charge, to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software under the MIT License, subject to preserving the copyright and permission notices. Provided "AS IS", without warranty of any kind.
            """.trimIndent()
        ),
        LicenseItem(
            id = "katex_fonts",
            name = "KaTeX Fonts",
            licenseSpdx = "SIL OFL-1.1",
            summary = "Computer Modern / AMS 衍生数学排版字体",
            url = "https://github.com/KaTeX/KaTeX",
            licenseText = """
                SPDX-License-Identifier: OFL-1.1
                Attribution: KaTeX / AMS / Computer Modern derivative mathematical fonts
                License URL: https://scripts.sil.org/OFL

                内置配套数学排版字体（.woff2），保障离线状态下完整的数学符号与分式/根号排版效果。

                Licensed under the SIL Open Font License 1.1. The font files may be bundled and redistributed with this software, may not be sold by themselves, and modified versions may not use Reserved Font Names.
            """.trimIndent()
        ),
        LicenseItem(
            id = "kotlin",
            name = "Kotlin",
            licenseSpdx = "Apache-2.0",
            summary = "应用开发语言与标准库",
            url = "https://kotlinlang.org",
            licenseText = """
                SPDX-License-Identifier: Apache-2.0
                Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors
                License URL: https://www.apache.org/licenses/LICENSE-2.0

                用于实现输入法服务、LaTeX 缓冲区及结构化编辑、命令补全、导图与设置界面。

                Licensed under the Apache License, Version 2.0. Redistribution in source or binary forms is permitted provided that original copyright, license, and NOTICE attributions remain intact. Provided on an "AS IS" basis without warranties.
            """.trimIndent()
        ),
        LicenseItem(
            id = "aosp",
            name = "Android Open Source Project (AOSP)",
            licenseSpdx = "Apache-2.0",
            summary = "InputMethodService 与原生界面框架",
            url = "https://source.android.com",
            licenseText = """
                SPDX-License-Identifier: Apache-2.0
                Copyright (C) The Android Open Source Project
                License URL: https://www.apache.org/licenses/LICENSE-2.0

                基于 Android 原生 InputMethodService、WebView 及系统 UI 框架构建，未引入第三方运行时界面库。

                Built against Android SDK and framework APIs licensed under the Apache License, Version 2.0. Provided on an "AS IS" basis without warranties or conditions of any kind.
            """.trimIndent()
        ),
        LicenseItem(
            id = "miuix",
            name = "Miuix",
            licenseSpdx = "Apache-2.0",
            summary = "HyperOS / Miuix 视觉语言与卡片风格参考",
            url = "https://github.com/compose-miuix-ui/miuix",
            licenseText = """
                SPDX-License-Identifier: Apache-2.0
                Attribution: Miuix open-source HyperOS UI project
                License URL: https://www.apache.org/licenses/LICENSE-2.0

                在浅/深色配色、圆角卡片与列表层级上参考了 Miuix 设计语言，界面本身由原生 Android XML 与自定义视图独立实现。

                No Miuix source code or binary dependency is bundled in this application. Acknowledged under Apache License 2.0 attribution practices for visual design inspiration.
            """.trimIndent()
        )
    )

    fun findLegalDoc(id: String?): LegalDoc? = legalDocs.firstOrNull { it.id == id }

    fun findLicense(id: String?): LicenseItem? = licenseItems.firstOrNull { it.id == id }
}
