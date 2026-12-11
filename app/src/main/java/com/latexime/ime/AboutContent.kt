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
            subtitle = "适用范围、离线功能与本地数据说明",
            body = """
                一、服务说明
                LaTeX 输入法是一款面向数学公式录入的 Android 本地输入法应用，提供离线 LaTeX 源码编辑、本地公式实时预览、LaTeX 源码输出以及公式高清图片导出与分享功能。
                本应用客户端原创源代码依据 MIT License 开源（详见代码仓库 LICENSE 与 THIRD_PARTY_NOTICES.md）。

                二、使用规范
                1. 本应用作为系统输入法服务运行，仅在您主动切换并启用后响应当前输入框的编辑请求。
                2. 您通过本应用输入、渲染、导出及分享的全部内容均由您自行编辑并承担相应责任，请遵守所在地区的法律法规及目标平台的使用规则。

                三、本地存储与历史记录
                1. 您的偏好设置（输出定界符、渲染预览模式、按键震动、导图背景与倍率）以及公式历史、收藏列表均保存在本机应用私有存储中。
                2. 导出公式图片时，应用会按需生成 PNG 文件并写入系统相册缓存或通过只读临时文件提供给系统剪贴板与分享面板；在默认设置下会自动清理早期临时相册导出图。

                四、版本更新与变更
                本协议内容可能随功能调整同步更新，更新后的条款将在应用内本页面直接展示。
            """.trimIndent()
        ),
        LegalDoc(
            id = "disclaimer",
            title = "免责声明",
            iconRes = R.drawable.ic_warning,
            subtitle = "兼容性、渲染差异与按现状提供说明",
            body = """
                一、按现状提供
                本应用按“现状”（AS IS）提供，不对其在所有设备型号、系统版本或第三方宿主应用中的绝对兼容性作明示或暗示的担保。

                二、公式渲染与语法边界
                1. 应用内预览与导图采用本地打包的 KaTeX 引擎渲染，其支持的宏命令与排版效果以当前内置 KaTeX 版本为准，可能与桌面端完整 TeX/LaTeX 发行版存在细微差异。
                2. 预览区光标与空槽提示框仅作编辑辅助，最终输出的源码与导出图片均基于纯净的 LaTeX 缓冲区内容生成。

                三、宿主应用适配差异
                不同目标应用对剪贴板图片、富文本分享或输入法连接（InputConnection）的支持程度不同；若部分输入框不支持直接粘贴公式图片或删除已提交内容，属于宿主应用能力限制。

                四、数据备份提示
                收藏公式与最近历史仅存于本地应用数据目录中，卸载应用或清除应用数据将导致记录一并删除，重要公式请及时保存到外部文档。
            """.trimIndent()
        ),
        LegalDoc(
            id = "privacy_policy",
            title = "隐私政策",
            iconRes = R.drawable.ic_shield,
            subtitle = "零网络权限、纯本地离线数据处理说明",
            body = """
                一、核心承诺：不联网、不收集、不上传
                LaTeX 输入法未在应用清单中申请任何网络访问权限（无 INTERNET 权限），不包含任何第三方统计、广告或崩溃上报组件。您在键盘内敲击的所有公式、补全记录与导图操作全部在设备本地完成，绝不会向任何外部服务器传输数据。

                二、本地权限与数据使用说明
                1. 震动权限（VIBRATE）：仅在您开启“按键震动反馈”后用于提供短促触感反馈。
                2. 本地配置与历史记录：设置项及历史/收藏公式仅保存在本机 SharedPreferences 中，您可随时在键盘“历史”面板清空记录。
                3. 剪贴板与相册写入：仅在您主动点击“输出”、“转图”或“分享”时，将当前公式文本提交至宿主输入框，或将生成的 PNG 图片写入本地相册及只读临时 Provider（未开启外部导出访问）供目标应用读取。
                4. 外部链接跳转：仅当您在“开源许可证”详情页主动点击“浏览器打开”时，系统才会调用您设备上的浏览器访问对应开源项目主页。

                三、您的控制权
                您可随时在系统“设置 → 应用管理”中清除本应用数据，或通过系统输入法设置停用、卸载本应用，所有本地存储的数据将随之彻底移除。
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
                Project: KaTeX (Built-in v0.16.47)
                SPDX-License-Identifier: MIT
                Copyright: Copyright (c) 2013-2020 Khan Academy and other contributors
                License URL: https://github.com/KaTeX/KaTeX/blob/main/LICENSE

                用途说明：
                本应用在本地 assets 目录内置了离线 KaTeX 脚本与样式资源，用于顶部实时公式预览以及高清 PNG 公式图片的离屏渲染，全程不依赖网络加载。

                Notice (MIT License):
                Bundled in app/src/main/assets/katex/ (katex.min.js, katex.min.css). The MIT License grants permission to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, subject to preserving the original copyright and permission notices. Provided "AS IS", without warranty of any kind.
            """.trimIndent()
        ),
        LicenseItem(
            id = "katex_fonts",
            name = "KaTeX Fonts",
            licenseSpdx = "SIL OFL-1.1",
            summary = "Computer Modern / AMS 衍生数学排版字体",
            url = "https://github.com/KaTeX/KaTeX",
            licenseText = """
                Project: KaTeX Web Fonts (20 bundled .woff2 files)
                SPDX-License-Identifier: OFL-1.1
                Attribution: KaTeX / AMS / Computer Modern derivative mathematical fonts
                License URL: https://scripts.sil.org/OFL

                用途说明：
                本应用打包了 KaTeX 配套的数学符号、罗马体、斜体、黑板粗体、花体、哥特体及大尺寸定界符字体（.woff2），以确保在无网络环境下同样具备印刷级数学公式排版效果。

                Notice (SIL Open Font License 1.1):
                Bundled solely to support offline mathematical rendering. Under SIL OFL-1.1, the font files may be bundled and redistributed with this software, must not be sold by themselves, modified derivatives may not use Reserved Font Names, and original copyright and OFL notices must remain intact.
            """.trimIndent()
        ),
        LicenseItem(
            id = "kotlin",
            name = "Kotlin",
            licenseSpdx = "Apache-2.0",
            summary = "应用开发语言与标准库",
            url = "https://kotlinlang.org",
            licenseText = """
                Project: Kotlin & Kotlin Standard Library
                SPDX-License-Identifier: Apache-2.0
                Copyright: Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors
                License URL: https://www.apache.org/licenses/LICENSE-2.0

                用途说明：
                本应用全部输入法服务逻辑、LaTeX 缓冲区与结构化编辑引擎、命令补全、导图裁边管线及设置界面均基于 Kotlin 编写。

                Notice (Apache License 2.0):
                Licensed under the Apache License, Version 2.0. Redistribution and use in source and binary forms are permitted provided that original copyright, license, and NOTICE attributions are preserved, together with the patent license grant under Apache-2.0. Provided on an "AS IS" basis without warranties.
            """.trimIndent()
        ),
        LicenseItem(
            id = "aosp",
            name = "Android Open Source Project (AOSP)",
            licenseSpdx = "Apache-2.0",
            summary = "InputMethodService 与原生界面框架",
            url = "https://source.android.com",
            licenseText = """
                Project: Android Open Source Project (AOSP)
                SPDX-License-Identifier: Apache-2.0
                Copyright: Copyright (C) The Android Open Source Project
                License URL: https://www.apache.org/licenses/LICENSE-2.0

                用途说明：
                本应用直接基于 Android 系统原生 InputMethodService、WebView、ContentProvider、MediaStore 及原生 XML/Drawable 视图体系构建，未引入任何第三方运行时 UI 依赖库。

                Notice (Apache License 2.0):
                Built against Android platform SDK and framework APIs licensed under the Apache License, Version 2.0. Provided on an "AS IS" basis without warranties or conditions of any kind.
            """.trimIndent()
        ),
        LicenseItem(
            id = "miuix",
            name = "Miuix",
            licenseSpdx = "Apache-2.0",
            summary = "HyperOS / Miuix 视觉语言与卡片风格参考",
            url = "https://github.com/compose-miuix-ui/miuix",
            licenseText = """
                Project: Miuix (Visual Design Reference Only)
                SPDX-License-Identifier: Apache-2.0
                Attribution: Miuix open-source HyperOS UI exploration project
                License URL: https://www.apache.org/licenses/LICENSE-2.0

                用途说明：
                为保持极轻量体积与零第三方运行时依赖，本应用使用原生 Android XML 与自定义视图实现界面，并在视觉层级、珍珠灰浅色/OLED 纯黑深色配色体系、大圆角卡片与电光蓝交互反馈上参考了 Miuix 的设计语言。

                Notice (Apache License 2.0):
                No Miuix source code or binary library is bundled in this application. Acknowledged here with thanks under Apache License 2.0 attribution practices for visual style inspiration.
            """.trimIndent()
        )
    )

    fun findLegalDoc(id: String?): LegalDoc? = legalDocs.firstOrNull { it.id == id }

    fun findLicense(id: String?): LicenseItem? = licenseItems.firstOrNull { it.id == id }
}
