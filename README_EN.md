# LaTeX IME

[简体中文](README.md) | **English**

[![License: MIT](https://img.shields.io/badge/License-MIT-3482FF.svg)](LICENSE)
![Platform: Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84.svg)
![Offline: KaTeX 0.16.47](https://img.shields.io/badge/Offline-KaTeX%200.16.47-1B1C1E.svg)

An offline Android input method tailored for mathematical formula entry: type LaTeX source with live rendered preview, then send clean LaTeX or high-resolution PNG formula images to any app with one tap.

- **Pure Native**: Written in Kotlin with zero third-party runtime dependencies
- **Dual Themes**: Miuix-inspired light pearl gray and OLED pure black themes that adapt to the system appearance
- **100% Offline**: Bundled KaTeX 0.16.47 and full math fonts with zero network permissions

---

## 1. Features

### Top Workspace (Live Preview + Output / Image / Share)

- **Live Preview & Tap-to-Move Cursor**: Powered by bundled KaTeX with proportional auto-scaling (and horizontal scrolling for wide formulas). Displays a live caret and dashed empty slots; tap directly on the rendered formula to move the cursor.
- **Smooth Syntax Fallback**: While a command is incomplete or braces are unclosed, the previous valid formula stays softly visible with a status pill instead of flashing parse errors.
- **Multi-line Source & Context Bar**: Auto-sizing 1–3 line monospace source bar with matching-brace highlights and tap-to-seek. When the cursor enters a matrix, piecewise function, integral, sum, limit, or root, a contextual bar expands quick actions (insert/delete rows & columns, switch delimiters, limits, differentials, root degree).
- **One-Tap Output**: Tap **Output** to commit the formula to the target input field; long-press to cycle between inline `$...$`, display `$$...$$`, and raw LaTeX modes.
- **HD PNG Export & Share**: Tap **Image** to copy a crisp, auto-trimmed PNG to the clipboard, or **Share** to open the system share sheet. Long-press **Image** to toggle opaque white vs. transparent background; export scale (`1.0x–8.0x`) is configurable in Settings.

### Keyboard Panels

- **Letters & Numpad**: Spacious 4-row QWERTY layout (top row with `1–0` sub-labels for long-press entry, plus punctuation alternates), three-state Shift, accelerated long-press backspace, and offline `\command` auto-completion. Toggle cleanly to a 4×6 `123` numpad with zero height jump.
- **Math Symbols Panel**: `70dp` left category rail (9 categories, 212 symbols and templates) paired with a 4-column scrollable card grid, panel lock toggle, and smart preceding-atom wrapping (e.g. typing `x` then tapping fraction or square root produces `\frac{x}{}` or `\sqrt{x}`).
- **History & Favorites**: Automatically records recently committed or exported formulas, with star favorites and panel lock support.
- **Persistent Bottom Row**: IME switcher (`⌨`), numpad toggle, left/right cursor keys, spacebar swipe-to-move-cursor, and context-aware Enter key.

---

## 2. Project Structure

```text
latex-ime/
├─ build.gradle.kts                     # AGP 9.4.1 & Kotlin version alignment
├─ settings.gradle.kts
├─ gradle.properties
├─ LICENSE / THIRD_PARTY_NOTICES.md
└─ app/
   ├─ build.gradle.kts                  # App config & Release R8 shrinking
   ├─ proguard-rules.pro
   └─ src/main/
      ├─ AndroidManifest.xml            # IME service, Settings/About & read-only image Provider
      ├─ assets/katex/                  # Offline KaTeX bundle, .woff2 fonts & preview.html
      ├─ java/com/latexime/ime/
      │  ├─ LaTeXImeService.kt          # Main IME service & lifecycle orchestration
      │  ├─ LatexBuffer.kt              # Internal buffer, cursor, Undo/Redo & slot jumping
      │  ├─ LatexRegistry.kt            # Matrix envs, big operators & structure command registry
      │  ├─ LatexPreviewProjector.kt    # Preview markup projection, empty slots & hit mapping
      │  ├─ LatexStructureHelper.kt     # Contextual structure detection & smart atom wrapping
      │  ├─ LatexCompleter.kt           # Offline LaTeX command auto-completion engine
      │  ├─ LatexSymbols.kt             # Symbol categories & template definitions
      │  ├─ PanelStateController.kt     # Panel switching & lock state machine
      │  ├─ ContextBarController.kt     # Structure context bar & matrix dimension picker
      │  ├─ CompletionBarController.kt  # Command completion bar controller
      │  ├─ HintBarController.kt        # Multi-line source bar rendering & tap-to-seek
      │  ├─ SymbolPanelController.kt    # Math symbols panel controller
      │  ├─ HistoryPanelController.kt   # History & favorites panel controller
      │  ├─ KeyPopupController.kt / RepeatController.kt
      │  ├─ KeyButtonView.kt / MaxHeightScrollView.kt / PreviewContainerView.kt
      │  ├─ FormulaRenderer.kt          # Offline preview WebView scheduler
      │  ├─ FormulaExportCapturer.kt    # Lazy-loaded dedicated export WebView capturer
      │  ├─ KatexWebViewHelper.kt       # WebView security config & offline asset interceptor
      │  ├─ FormulaExporter.kt / FormulaImageStore.kt / FormulaImageProvider.kt
      │  ├─ FormulaHistoryStore.kt / Prefs.kt
      │  └─ SettingsActivity.kt / AboutActivity.kt / AboutDetailActivity.kt / AboutContent.kt
      └─ res/                           # XML layouts, light/dark colors & vector drawables
```

---

## 3. Build & Test

Requirements: JDK 17, Android SDK (`compileSdk 36`), Gradle 9.7.1 (on Windows PowerShell, use `.\gradlew.bat` instead of `./gradlew`).

```bash
# Run unit tests
./gradlew :app:testDebugUnitTest

# Build Debug APK
./gradlew :app:assembleDebug

# Build Release APK (R8 enabled; uses keystore.properties at repo root if present, otherwise falls back to debug signing)
./gradlew :app:assembleRelease
```

---

## 4. Installation & Setup

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
```

1. Open **LaTeX 输入法** from the launcher, tap **Open Input Method Settings**, and enable it;
2. Tap **Switch Input Method** (or tap `⌨` on the bottom-left key of another keyboard) to select it;
3. Enter a formula, tap **Output** to commit source text (long-press to switch delimiter mode), or tap **Image** / **Share** to export a high-resolution PNG.

---

## 5. License

Original source code and UI resources are licensed under the **[MIT License](LICENSE)**. Bundled KaTeX assets (`MIT`), math fonts (`SIL OFL-1.1`), and upstream references remain under their respective licenses as listed in **[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)**.


---

Special thanks to Gemini4-Neon for the great support, meow~
