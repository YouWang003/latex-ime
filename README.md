# LaTeX 输入法

**简体中文** | [English](README_EN.md)

[![License: MIT](https://img.shields.io/badge/License-MIT-3482FF.svg)](LICENSE)
![Platform: Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84.svg)
![Offline: KaTeX 0.16.47](https://img.shields.io/badge/Offline-KaTeX%200.16.47-1B1C1E.svg)

一款专为数学公式录入设计的离线 Android 输入法：输入 LaTeX 源码，实时渲染排版预览，支持一键发送源码或高清公式图片到当前应用。

- **纯原生实现**：Kotlin 编写，零第三方运行时依赖
- **双色主题**：采用 Miuix 浅色珍珠灰与 OLED 纯黑深色主题，跟随系统自适应切换
- **完全离线**：内置 KaTeX 0.16.47 与全套数学字体，不申请网络权限

---

## 1. 核心功能

### 顶部工作区（实时预览 + 输出 / 转图 / 分享）

- **实时预览与光标定位**：内置离线 KaTeX 渲染，公式等比自适应缩放（超宽支持横向滑动）；支持显示可视化光标与虚线空槽，点击公式区域即可直接移动光标。
- **平滑容错降级**：命令尚未敲完或括号未闭合时柔和保留上一帧公式并提示输入状态，避免闪烁红字报错。
- **多行源码与结构辅助**：自适应 1–3 行等宽源码栏支持括号高亮与点击定位；光标位于矩阵、分段函数、积分、求和、极限或根号内时，自动展开增删行列、换括号、上下限、微分及根次等快捷操作条。
- **一键输出**：点击「输出」将公式提交至当前输入框，长按切换行内 `$...$`、行间 `$$...$$` 或纯源码三种格式。
- **高清转图与分享**：点击「转图」复制高清 PNG 到剪贴板，或通过「分享」调用系统分享面板；支持自动裁边留白与长按切换白底 / 透明底，可在设置页调节 `1.0x–8.0x` 分辨率倍率。

### 键盘面板

- **字母与数字盘**：4 行舒展 QWERTY 布局（首行带 `1–0` 上标长按速输，高频标点支持长按副字符），支持三态 Shift、长按加速退格以及输入 `\命令` 触发离线补全；左下角一键零跳动切换 `123` 九宫格数字运算盘。
- **数学符号面板**：左侧 `70dp` 分类竖栏（9 类共 212 枚常用符号与模板）+ 右侧 4 列滚动卡片网格，支持面板锁定与智能包裹前一项（如先输入 `x` 再点分式/根号自动生成 `\frac{x}{}` / `\sqrt{x}`）。
- **历史与收藏**：自动记录最近输出或导出的公式，支持星标收藏与面板锁定。
- **常驻底行**：提供输入法切换、数字盘切换、左右光标键、空格滑动移光标及情境回车键。

---

## 2. 目录结构

```text
latex-ime/
├─ build.gradle.kts                     # AGP 9.4.1 与 Kotlin 版本对齐配置
├─ settings.gradle.kts
├─ gradle.properties
├─ LICENSE / THIRD_PARTY_NOTICES.md
└─ app/
   ├─ build.gradle.kts                  # 构建与 Release R8 压缩配置
   ├─ proguard-rules.pro
   └─ src/main/
      ├─ AndroidManifest.xml            # IME 服务、设置/关于页与只读图片 Provider
      ├─ assets/katex/                  # 离线 KaTeX 资源、字体（.woff2）与预览页
      ├─ java/com/latexime/ime/
      │  ├─ LaTeXImeService.kt          # 输入法主服务与生命周期调度
      │  ├─ LatexBuffer.kt              # 内部缓冲区、光标、Undo/Redo 与槽位跳转
      │  ├─ LatexRegistry.kt            # 矩阵环境、大算子与结构命令注册表
      │  ├─ LatexPreviewProjector.kt    # 预览标记投影、空槽与点击坐标映射
      │  ├─ LatexStructureHelper.kt     # 上下文结构识别与智能包裹前项
      │  ├─ LatexCompleter.kt           # 离线 LaTeX 命令补全引擎
      │  ├─ LatexSymbols.kt             # 数学符号分类与模板定义
      │  ├─ PanelStateController.kt     # 面板切换与锁定状态机
      │  ├─ ContextBarController.kt     # 结构上下文操作条与矩阵维度选择器
      │  ├─ CompletionBarController.kt  # 命令补全条控制器
      │  ├─ HintBarController.kt        # 多行源码栏渲染与点击定位
      │  ├─ SymbolPanelController.kt    # 数学符号面板控制器
      │  ├─ HistoryPanelController.kt   # 历史与收藏面板控制器
      │  ├─ KeyPopupController.kt / RepeatController.kt
      │  ├─ KeyButtonView.kt / MaxHeightScrollView.kt / PreviewContainerView.kt
      │  ├─ FormulaRenderer.kt          # 离线预览 WebView 调度
      │  ├─ FormulaExportCapturer.kt    # 按需懒加载独立导出截屏
      │  ├─ KatexWebViewHelper.kt       # WebView 安全配置与离线资源拦截
      │  ├─ FormulaExporter.kt / FormulaImageStore.kt / FormulaImageProvider.kt
      │  ├─ FormulaHistoryStore.kt / Prefs.kt
      │  └─ SettingsActivity.kt / AboutActivity.kt / AboutDetailActivity.kt / AboutContent.kt
      └─ res/                           # XML 布局、双色主题配色与矢量图标
```

---

## 3. 构建与测试

环境要求：JDK 17、Android SDK（`compileSdk 36`）、Gradle 9.7.1（Windows PowerShell 可将 `./gradlew` 替换为 `.\gradlew.bat`）。

```bash
# 运行单元测试
./gradlew :app:testDebugUnitTest

# 构建调试包
./gradlew :app:assembleDebug

# 构建发布包（已开启 R8 代码与资源压缩；若根目录存在 keystore.properties 则使用正式签名，否则回退 debug 签名）
./gradlew :app:assembleRelease
```

---

## 4. 安装与启用

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

1. 打开桌面「LaTeX 输入法」，点击「打开输入法设置」并启用 **LaTeX 输入法**；
2. 点击「选择输入法」切换，或在使用其他输入法时点击底栏 `⌨` 切换过来；
3. 输入公式后，点击右侧「输出」发送源码（长按切换定界符格式），或点击「转图」/「分享」导出高清 PNG。

---

## 5. License

本项目原创源代码与界面资源基于 **[MIT License](LICENSE)** 开源；随仓库打包的 KaTeX 资源（MIT）、数学字体（SIL OFL-1.1）及上游开源参考各自适用其原始许可协议，详见 **[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)**。


---

感谢Gemini4-Neon的大力支持喵~
