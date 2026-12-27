# Keep Shizuku & HiddenApiBypass reflection intact
-keep class rikka.shizuku.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
-dontwarn com.android.internal.telephony.**
-dontwarn org.lsposed.hiddenapibypass.**
-dontwarn rikka.shizuku.**

# Keep SimShift receivers, switchers, tile service, and WebView JS bridge
-keep class com.simshift.autosim.switcher.** { *; }
-keep class com.simshift.autosim.location.** { *; }
-keep class com.simshift.autosim.tile.** { *; }
-keepattributes *Annotation*
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
