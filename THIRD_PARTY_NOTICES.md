# Third-Party Notices and Licenses

Original source code and Android UI resources in this repository are licensed under the
[MIT License](LICENSE). Bundled third-party components, font files, and referenced works
listed below remain subject to their respective upstream licenses and are not relicensed
under this project's MIT copyright.

---

## 1. Bundled Runtime Assets

### KaTeX (v0.16.47)
- **Location**: `app/src/main/assets/katex/katex.min.js`, `app/src/main/assets/katex/katex.min.css`
- **SPDX-License-Identifier**: `MIT`
- **Copyright**: Copyright (c) 2013-2020 Khan Academy and other contributors
- **Homepage**: https://katex.org
- **Upstream License**: https://github.com/KaTeX/KaTeX/blob/main/LICENSE
- **Notes**: Used offline for real-time formula preview and PNG export rendering.

### KaTeX Fonts
- **Location**: `app/src/main/assets/katex/fonts/*.woff2` (20 WOFF2 font files)
- **SPDX-License-Identifier**: `OFL-1.1` (SIL Open Font License 1.1)
- **Upstream Source**: https://github.com/KaTeX/KaTeX
- **License Text**: https://scripts.sil.org/OFL
- **Notes**: Bundled solely to render mathematical typography offline. Under SIL OFL 1.1,
  the font files may be bundled and redistributed with this software, may not be sold by
  themselves, modified versions may not use Reserved Font Names, and original copyright
  and OFL notices must remain intact.

---

## 2. Language, Platform SDK & Design References

### Kotlin & Kotlin Standard Library
- **SPDX-License-Identifier**: `Apache-2.0`
- **Copyright**: Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors
- **Homepage**: https://kotlinlang.org
- **License Text**: https://www.apache.org/licenses/LICENSE-2.0

### Android Open Source Project (AOSP)
- **SPDX-License-Identifier**: `Apache-2.0`
- **Copyright**: Copyright (C) The Android Open Source Project
- **Homepage**: https://source.android.com
- **License Text**: https://www.apache.org/licenses/LICENSE-2.0
- **Notes**: Built directly on native Android `InputMethodService`, `WebView`, `ContentProvider`,
  and Android framework UI APIs with zero third-party runtime libraries.

### Miuix (Visual Design Reference Only)
- **SPDX-License-Identifier**: `Apache-2.0`
- **Homepage**: https://github.com/compose-miuix-ui/miuix
- **License Text**: https://www.apache.org/licenses/LICENSE-2.0
- **Notes**: No Miuix source code or binary dependency is bundled in this repository.
  Referenced solely for HyperOS / Miuix visual styling principles (color tokens, rounded
  cards, and list hierarchy), reimplemented independently using native Android XML and Views.

---

## 3. Development & Test-Only Dependencies (Not Bundled in APK)

### JUnit 4 (4.13.2)
- **Declaration**: `testImplementation("junit:junit:4.13.2")` in `app/build.gradle.kts`
- **SPDX-License-Identifier**: `EPL-1.0`
- **Homepage**: https://junit.org/junit4/
- **License Text**: https://www.eclipse.org/legal/epl-v10.html
- **Notes**: Used strictly for local JVM unit testing during development; not packaged
  into Debug or Release APK artifacts.
