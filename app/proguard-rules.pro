# R8 / ProGuard rules for ARROW ESCAPE (PROD release obfuscation & shrinking)

# Preserve ObjectAnimator reflection-invoked property setters
-keepclassmembers class com.sr.arrowescape.ui.SleekProgressView {
    public void setAnimatedProgress(float);
}
-keepclassmembers class com.sr.arrowescape.ui.ToggleSwitchView {
    public void setThumbProgress(float);
}

# Preserve custom View constructors if inflated from XML
-keepclasseswithmembers class com.sr.arrowescape.ui.* extends android.view.View {
    public <init>(android.content.Context);
    public <init>(android.content.Context, android.util.AttributeSet);
}

# Strip verbose/debug logs in release builds
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
