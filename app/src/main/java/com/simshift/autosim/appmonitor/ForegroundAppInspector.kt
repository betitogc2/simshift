package com.simshift.autosim.appmonitor

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Process

data class InstalledAppInfo(
    val packageName: String,
    val label: String
)

/**
 * Play-Protect-safe foreground app & VoIP call inspector backed by Android UsageStatsManager
 * and AudioManager (zero AccessibilityService and zero QUERY_ALL_PACKAGES).
 */
object ForegroundAppInspector {

    /**
     * System overlays/keyboards/panels that should not count as "leaving" the user's active app.
     */
    private val IGNORED_TRANSIENT_PACKAGES = setOf(
        "com.android.systemui",
        "com.samsung.android.honeyboard",
        "com.google.android.inputmethod.latin",
        "com.samsung.android.app.cocktailbarservice",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.samsung.android.app.smartcapture",
        "com.samsung.android.biometrics.app.setting"
    )

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Returns the latest foreground app package name seen via UsageEvents within [lookbackMs],
     * or [fallbackPackage] if no new app transition occurred in that window.
     */
    fun detectForegroundPackage(
        context: Context,
        fallbackPackage: String? = null,
        lookbackMs: Long = 15_000L
    ): String? {
        if (!hasUsageStatsPermission(context)) return fallbackPackage
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return fallbackPackage

        val now = System.currentTimeMillis()
        val events = runCatching { usm.queryEvents(now - lookbackMs, now) }.getOrNull()
            ?: return fallbackPackage

        val event = UsageEvents.Event()
        var latestPkg: String? = null
        var latestTime = 0L

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val isForegroundEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                @Suppress("DEPRECATION")
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            }
            if (!isForegroundEvent) continue
            val pkg = event.packageName ?: continue
            if (pkg in IGNORED_TRANSIENT_PACKAGES) continue
            if (event.timeStamp >= latestTime) {
                latestTime = event.timeStamp
                latestPkg = pkg
            }
        }
        return latestPkg ?: fallbackPackage
    }

    /**
     * Returns true when an active VoIP meeting (Teams/Zoom/WhatsApp) or cellular voice call is in progress.
     */
    fun isVoipOrVoiceCallActive(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return when (am.mode) {
            AudioManager.MODE_IN_COMMUNICATION,
            AudioManager.MODE_IN_CALL,
            AudioManager.MODE_RINGTONE -> true
            else -> false
        }
    }

    /**
     * Lists user-launchable installed apps via ACTION_MAIN + CATEGORY_LAUNCHER (no QUERY_ALL_PACKAGES needed).
     */
    fun listLaunchableApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val byPackage = LinkedHashMap<String, InstalledAppInfo>()
        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == context.packageName) continue
            if (byPackage.containsKey(pkg)) continue
            val label = runCatching { info.loadLabel(pm)?.toString()?.trim() }.getOrNull()
                ?.takeIf { it.isNotEmpty() } ?: pkg
            byPackage[pkg] = InstalledAppInfo(packageName = pkg, label = label)
        }

        return byPackage.values.sortedWith(
            compareBy<InstalledAppInfo> {
                // Surface common work/chat/navigation apps gently only when searching; default alphabetical
                it.label.lowercase()
            }
        )
    }
}
