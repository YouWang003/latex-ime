# LaTeX 专用 Android 输入法

一个面向数学公式输入的 Android IME：键盘上敲的是 LaTeX，看到的是排版好的公式，一键把标准 LaTeX 或高清公式图片送到当前应用。

- **语言**：Kotlin（零第三方运行时依赖）
- **UI**：传统 Android XML Layouts + 原生自定义视图，采用 Miuix 浅色珍珠灰 / OLED 纯黑深浅双主题
- **公式引擎**：本地离线 KaTeX 0.16.47（`assets/katex/`，20 个 `.woff2` 字体），无任何网络请求

---

## 1. 核心功能

### 顶部工作区（实时预览 + 输出 / 转图 / 分享）

| 功能 | 实现 |
| --- | --- |
| 内部缓冲区 | `LatexBuffer`：`StringBuilder` + 光标 + Undo/Redo（700ms 连续单字符合并，上限 128 步） |
| 实时渲染 | 顶部 `previewWebView` 载入 `https://latexime.local/preview.html`，KaTeX 等比自适应缩放（最低 0.52x），超宽可横向滚动 |
| 可视化光标与空槽 | 零宽高锚点 `\htmlId{ime-caret-anchor}{}` + 独立覆盖层 `#caretOverlay`；`{}` 与矩阵空格投影为虚线空槽，支持点击公式调整光标 |
| 优雅降级 | 未完成命令或未闭合括号期间柔化保留上一帧合法公式并显示状态胶囊，绝不闪烁红字报错 |
| 多行源码栏 | `MaxHeightScrollView` 自适应 1–3 行等宽源码，高亮光标位置与成对括号，支持点击源码定位 |
| 结构上下文条 | 光标进入矩阵/分段函数、积分/求和/极限或 `\sqrt` 时自动展开上下文快捷操作（增删行列、换括号、预设上下限、`dx/dt`、根次） |
| 一键输出 | 右侧「输出」按钮 → `currentInputConnection.commitText()`；长按切换行内 `$...$` / 行间 `$$...$$` / 纯源码三态 |
| 高清转图与分享 | 「转图」/「分享」按需懒加载独立 `exportWebView` 渲染，后台按行扫描墨迹裁边 + 20dp 留白，默认不透明纯白 PNG（长按切透明底） |

### 键盘面板

- **字母盘**：4 行舒展 QWERTY 布局（首行 `q–p` 带 `1–0` 右上角标与长按速输），高频 LaTeX 标点支持长按副字符，三态 Shift，`⌫` 支持长按加速连删（空缓冲自动退化删宿主内容），输入 `\命令` 主动触发离线补全栏。
- **数字九宫格**：左下角 `123` / `ABC` 零跳动切换 4×6 九宫格数字与运算盘。
- **数学符号面板**：左侧 `70dp` 竖栏（9 个 2 字分类：`常用`、`希腊`、`微积`、`结构`、`关系`、`箭头`、`修饰`、`集合`、`数集`）+ 右侧 4 列垂直滚动圆角卡片网格，支持面板锁定与智能包裹前一项（如先敲 `x` 再点分式/根号自动变成 `\frac{x}{}` / `\sqrt{x}`）。
- **历史与收藏面板**：自动记录最近输出/导图公式，支持收藏星标与独立面板锁定。
- **常驻底行**：`⌨`（切输入法）/ `123` / `←` / 空格（左右滑动控光标）/ `→` / 情境 `⏎`（缓冲非空输入 `\\`，缓冲空时适配发送/搜索/完成等动作）。

---

## 2. 目录结构

```
latex-ime/
├─ build.gradle.kts                     # 根：AGP 9.4.1 + 离线 Kotlin 2.4.20 版本对齐
├─ settings.gradle.kts
├─ gradle.properties
├─ gradlew / gradlew.bat                # Gradle 9.7.1 wrapper
└─ app/
   ├─ build.gradle.kts                  # Release 开启 R8 压缩与资源裁剪
   ├─ proguard-rules.pro
   └─ src/main/
      ├─ AndroidManifest.xml            # IME service / 设置页 / 只读剪贴板 provider
      ├─ assets/katex/                  # katex.min.js + katex.min.css + 20 .woff2 字体 + preview.html
      ├─ java/com/latexime/ime/
      │  ├─ LaTeXImeService.kt          # IME 主服务与生命周期调度
      │  ├─ LatexRegistry.kt            # 矩阵环境、大算子与不可包裹命令共享注册表
      │  ├─ LatexBuffer.kt              # 内部缓冲区、光标、锚点、Undo/Redo 与槽位跳转
      │  ├─ LatexPreviewProjector.kt    # 预览富标记投影（零宽高光标/空槽/点击映射）与待定态分析
      │  ├─ LatexStructureHelper.kt     # 最内层结构识别（矩阵/大算子/根号）与智能包裹
      │  ├─ LatexCompleter.kt           # 离线 LaTeX 命令自动补全引擎（预排序）
      │  ├─ LatexSymbols.kt             # 9 分类 × 4 列对齐数学符号与模板数据
      │  ├─ PanelStateController.kt     # 主面板模式与符号/历史锁定状态机
      │  ├─ RepeatController.kt         # 长按连发控制器（退格 / 光标键共用）
      │  ├─ KeyPopupController.kt       # 按键按压放大气泡预览控制器
      │  ├─ ContextBarController.kt     # 结构上下文操作条与矩阵维度选择器
      │  ├─ CompletionBarController.kt  # 命令补全条与门控状态控制器
      │  ├─ HintBarController.kt        # 多行源码栏渲染、括号高亮与点击定位
      │  ├─ SymbolPanelController.kt    # 符号面板竖栏 + GridView 4 列卡片控制器
      │  ├─ HistoryPanelController.kt   # 历史与收藏 ListView 面板控制器
      │  ├─ KeyButtonView.kt            # 带右上角长按角标的自定义按键
      │  ├─ MaxHeightScrollView.kt      # 最大高度受限的源码滚动容器
      │  ├─ FormulaRenderer.kt          # 离线 KaTeX 双 WebView 隔离 + 懒加载高清导图
      │  ├─ FormulaExporter.kt          # 后台按行裁边、白底合成、剪贴板/分享交付
      │  ├─ FormulaImageStore.kt        # PNG 落地：MediaStore（含自动清理）+ 缓存兜底
      │  ├─ FormulaImageProvider.kt     # 只读防穿越 ContentProvider
      │  ├─ FormulaHistoryStore.kt      # 历史与收藏持久化
      │  ├─ Prefs.kt                    # SharedPreferences 配置封装
      │  └─ SettingsActivity.kt         # Miuix 设置页与启用引导
      └─ res/                           # XML 布局、Miuix 浅/深色配色与矢量图标
```

---

## 3. 构建与测试

环境：JDK 17、Android SDK（compileSdk 36 / buildTools 37.0.0）、Gradle 9.7.1。

```bash
# 运行 JVM 单元测试
./gradlew :app:testDebugUnitTest

# 调试包
./gradlew :app:assembleDebug

# 发布包（已开启 R8 代码与资源压缩；若根目录存在 keystore.properties 或共享签名配置则使用正式签名，否则回退 debug 签名）
./gradlew :app:assembleRelease
```

> 本机离线构建说明：AGP 9.4.1 内置 Kotlin，根 `build.gradle.kts` 将 Kotlin 相关依赖统一 force 到缓存中的 `2.4.20`，离线环境下构建需附带 `--offline`。

---

## 4. 安装与启用

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

1. 打开桌面「LaTeX 输入法」设置页，点击「打开输入法设置」并启用 **LaTeX 输入法**；
2. 点击「选择输入法」切换，或在使用其他输入法时点左下角 `⌨` 切换过来；
3. 在任意输入框输入公式，点右侧「输出」发送源码（长按切换 `$...$` / `$$...$$` / 纯源码），或点「转图」/「分享」导出高清 PNG（长按切换白底/透明底，设置页可调 1.0x–8.0x 倍率及相册保留策略）。

---

## 5. 开源协议 / License

- 本项目原创源代码与界面资源采用 **[MIT License](LICENSE)** 开源。
- 随项目打包的第三方离线资源及参考项目保留其各自的原始开源协议（不适用本项目 MIT 版权覆盖）：
  - `assets/katex/`（KaTeX `0.16.47` 脚本与样式）：**MIT**
  - `assets/katex/fonts/`（KaTeX 数学排版字体 `.woff2`）：**SIL OFL-1.1**
- 完整第三方声明与许可证归属请见 **[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)**。

> Original source code in this repository is licensed under the [MIT License](LICENSE). Bundled third-party assets (`app/src/main/assets/katex/` under MIT and `app/src/main/assets/katex/fonts/` under SIL OFL-1.1) and platform references remain subject to their respective upstream licenses as documented in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
