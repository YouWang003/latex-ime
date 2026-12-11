# Keep manifest entry points and reflective callbacks.
-keep public class com.latexime.ime.LaTeXImeService
-keep public class com.latexime.ime.SettingsActivity
-keep public class com.latexime.ime.AboutActivity
-keep public class com.latexime.ime.AboutDetailActivity
-keep public class com.latexime.ime.FormulaImageProvider

-keepclassmembers class * extends android.inputmethodservice.InputMethodService {
    public <init>(...);
    public void onInitializeInterface();
    public void onStartInput(...);
    public void onFinishInput();
    public android.view.View onCreateInputView();
    public android.view.View onCreateCandidatesView();
    public boolean onEvaluateFullscreenMode();
}

# Custom views inflated from XML layouts.
-keep public class com.latexime.ime.KeyButtonView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep public class com.latexime.ime.MaxHeightScrollView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}
-keep public class com.latexime.ime.PreviewContainerView {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
    public <init>(android.content.Context, android.util.AttributeSet, int);
}

# WebView JS bridge class and methods.
-keepattributes *Annotation*
-keep class com.latexime.ime.FormulaRenderer$CursorBridge {
    @android.webkit.JavascriptInterface <methods>;
}
-keepclassmembers class com.latexime.ime.** {
    @android.webkit.JavascriptInterface <methods>;
}

-keepattributes SourceFile,LineNumberTable
-dontwarn org.jetbrains.annotations.**
