# Keep Shizuku & HiddenApiBypass reflection intact
-keep class rikka.shizuku.** { *; }
-keep class org.lsposed.hiddenapibypass.** { *; }
-dontwarn com.android.internal.telephony.**
-dontwarn org.lsposed.hiddenapibypass.**
-dontwarn rikka.shizuku.**

# Keep SimShift accessibility service, receivers, and tile service
-keep class com.simshift.autosim.switcher.** { *; }
-keep class com.simshift.autosim.location.** { *; }
-keep class com.simshift.autosim.tile.** { *; }
