package com.simshift.autosim.switcher

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.telephony.SubscriptionInfo
import android.telephony.TelephonyManager
import com.simshift.autosim.domain.ShizukuStatus
import com.simshift.autosim.domain.SimSlotInfo
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.lang.reflect.InvocationTargetException

/**
 * Silent background mobile-data SIM switcher backed by Shizuku (non-root shell UID 2000 or root UID 0).
 *
 * Mirrors AOSP Settings' SimDialogActivity data picker:
 * 1. ISub.setDefaultDataSubId(targetSubId)
 * 2. ITelephony.setDataEnabledForReason(targetSubId, DATA_ENABLED_REASON_USER, true, callingPackage)
 * 3. Read-back verification via ISub.getDefaultDataSubId()
 */
object ShizukuSimSwitcher {

    private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val SHELL_PACKAGE = "com.android.shell"
    private const val SUBSCRIPTION_SERVICE = "isub"
    private const val SUBSCRIPTION_INTERFACE = "com.android.internal.telephony.ISub"
    private const val TELEPHONY_SERVICE = "phone"
    private const val TELEPHONY_INTERFACE = "com.android.internal.telephony.ITelephony"
    private const val ROOT_UID = 0
    private const val SHELL_UID = 2000
    const val PERMISSION_REQUEST_CODE = 4201

    @Volatile
    private var hiddenApisExempted = false

    data class SwitchAttemptResult(
        val success: Boolean,
        val verifiedSubId: Int,
        val detail: String
    )

    fun isShizukuInstalled(context: Context): Boolean = getInstalledVersionName(context) != null

    fun getInstalledVersionName(context: Context): String? {
        return try {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    SHIZUKU_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            }
            pkgInfo.versionName ?: "instalado"
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Applies non-root Samsung stability optimizations using the active Shizuku Binder session:
     * 1. Grants WRITE_SECURE_SETTINGS to Shizuku so Shizuku-Next / thedjchi fork can auto-start on boot & run Watchdog.
     * 2. Adds Shizuku and SimShift to Android's Doze power-save whitelist (IDeviceIdleController).
     */
    fun applySamsungStabilityTweaks(context: Context): Pair<Boolean, String> {
        if (getStatus(context) != ShizukuStatus.READY) {
            return false to "Inicia y autoriza Shizuku primero para optimizar."
        }
        val notes = mutableListOf<String>()
        var anySuccess = false

        // 1. Grant WRITE_SECURE_SETTINGS to Shizuku package for non-root autostart & watchdog
        runCatching {
            val pm = getService("package", "android.content.pm.IPackageManager")
            invoke(
                pm,
                "android.content.pm.IPackageManager",
                "grantRuntimePermission",
                arrayOf(String::class.java, String::class.java, Int::class.javaPrimitiveType!!),
                SHIZUKU_PACKAGE,
                "android.permission.WRITE_SECURE_SETTINGS",
                0
            )
            anySuccess = true
            notes.add("WRITE_SECURE_SETTINGS concedido a Shizuku")
        }.onFailure {
            // Try PermissionManager on Android 11+ (API 30+)
            runCatching {
                val permMgr = getService("permissionmgr", "android.permission.IPermissionManager")
                invoke(
                    permMgr,
                    "android.permission.IPermissionManager",
                    "grantRuntimePermission",
                    arrayOf(String::class.java, String::class.java, Int::class.javaPrimitiveType!!),
                    SHIZUKU_PACKAGE,
                    "android.permission.WRITE_SECURE_SETTINGS",
                    0
                )
                anySuccess = true
                notes.add("WRITE_SECURE_SETTINGS concedido a Shizuku")
            }
        }

        // 2. Whitelist Shizuku & SimShift from Doze / battery sleep
        runCatching {
            val idle = getService("deviceidle", "android.os.IDeviceIdleController")
            invoke(
                idle,
                "android.os.IDeviceIdleController",
                "addPowerSaveWhitelistApp",
                arrayOf(String::class.java),
                SHIZUKU_PACKAGE
            )
            invoke(
                idle,
                "android.os.IDeviceIdleController",
                "addPowerSaveWhitelistApp",
                arrayOf(String::class.java),
                context.packageName
            )
            anySuccess = true
            notes.add("Shizuku y SimShift excluidos de Doze")
        }

        val summary = if (notes.isNotEmpty()) {
            notes.joinToString(" • ")
        } else {
            "One UI restringió el ajuste automático; revisa Batería → Sin restricciones y Opciones de desarrollador."
        }
        return anySuccess to summary
    }

    /**
     * Grants PACKAGE_USAGE_STATS (OP_GET_USAGE_STATS = 43) to SimShift directly via Shizuku's
     * IAppOpsService so per-app rules work in 1 tap without digging into Android Settings.
     */
    fun grantUsageStatsPermission(context: Context): Pair<Boolean, String> {
        if (getStatus(context) != ShizukuStatus.READY) {
            return false to "Shizuku no está activo."
        }
        return try {
            val appOps = getService("appops", "com.android.internal.app.IAppOpsService")
            val uid = context.applicationInfo.uid
            val opGetUsageStats = 43 // AppOpsManager.OP_GET_USAGE_STATS
            val modeAllowed = 0 // AppOpsManager.MODE_ALLOWED
            invoke(
                appOps,
                "com.android.internal.app.IAppOpsService",
                "setMode",
                arrayOf(
                    Int::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                    String::class.java,
                    Int::class.javaPrimitiveType!!
                ),
                opGetUsageStats,
                uid,
                context.packageName,
                modeAllowed
            )
            true to "Permiso «Acceso de uso» concedido automáticamente vía Shizuku."
        } catch (e: Exception) {
            false to "No se pudo conceder vía Shizuku (${e.message ?: e.javaClass.simpleName}); ábrelo en Ajustes."
        }
    }

    fun getStatus(context: Context): ShizukuStatus {
        val installed = isShizukuInstalled(context)
        val binderAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!binderAlive) {
            return if (installed) ShizukuStatus.NOT_RUNNING else ShizukuStatus.NOT_INSTALLED
        }
        val granted = runCatching {
            !Shizuku.isPreV11() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (granted) return ShizukuStatus.READY
        // If Shizuku Manager APK was uninstalled while daemon stayed alive in RAM,
        // requestPermission() cannot open any UI -> report NOT_INSTALLED so user installs Shizuku-Next.
        return if (installed) ShizukuStatus.NEEDS_PERMISSION else ShizukuStatus.NOT_INSTALLED
    }

    fun getUidOrMinusOne(): Int {
        return runCatching {
            if (Shizuku.pingBinder()) Shizuku.getUid() else -1
        }.getOrDefault(-1)
    }

    enum class PermissionRequestOutcome {
        ALREADY_GRANTED,
        DIALOG_REQUESTED,
        OPEN_SHIZUKU_MANUALLY,
        NOT_INSTALLED,
        NOT_RUNNING
    }

    fun requestPermission(context: Context): PermissionRequestOutcome {
        if (!isShizukuInstalled(context)) return PermissionRequestOutcome.NOT_INSTALLED
        val alive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        if (!alive) return PermissionRequestOutcome.NOT_RUNNING
        return try {
            if (Shizuku.isPreV11()) return PermissionRequestOutcome.OPEN_SHIZUKU_MANUALLY
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                return PermissionRequestOutcome.ALREADY_GRANTED
            }
            if (Shizuku.shouldShowRequestPermissionRationale()) {
                return PermissionRequestOutcome.OPEN_SHIZUKU_MANUALLY
            }
            Shizuku.requestPermission(PERMISSION_REQUEST_CODE)
            PermissionRequestOutcome.DIALOG_REQUESTED
        } catch (_: Exception) {
            PermissionRequestOutcome.OPEN_SHIZUKU_MANUALLY
        }
    }

    fun readDefaultDataSubIdOrNull(context: Context): Int? {
        if (getStatus(context) != ShizukuStatus.READY) return null
        return try {
            val isub = getService(SUBSCRIPTION_SERVICE, SUBSCRIPTION_INTERFACE)
            invoke(isub, SUBSCRIPTION_INTERFACE, "getDefaultDataSubId", emptyArray()) as? Int
        } catch (_: Exception) {
            null
        }
    }

    fun readActiveSimsOrEmpty(context: Context): List<SimSlotInfo> {
        if (getStatus(context) != ShizukuStatus.READY) return emptyList()
        return try {
            val uid = Shizuku.getUid()
            val pkg = resolveCallingPackage(context, uid)
            val isub = getService(SUBSCRIPTION_SERVICE, SUBSCRIPTION_INTERFACE)
            val raw = getActiveSubscriptionInfoList(isub, pkg)
            val defaultSub = (invoke(isub, SUBSCRIPTION_INTERFACE, "getDefaultDataSubId", emptyArray()) as? Int) ?: -1
            raw.sortedWith(compareBy({ it.simSlotIndex }, { it.subscriptionId })).map { info ->
                SimSlotInfo(
                    subscriptionId = info.subscriptionId,
                    slotIndex = info.simSlotIndex,
                    displayName = info.displayName?.toString().orEmpty().trim(),
                    carrierName = info.carrierName?.toString().orEmpty().trim(),
                    isEmbedded = info.isEmbedded,
                    isDefaultData = info.subscriptionId == defaultSub
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Switches the default mobile data SIM to [targetSubId] via Shizuku Binder IPC.
     * Runs safely on any background thread; works with screen OFF and LOCKED.
     */
    fun switchDefaultDataSim(context: Context, targetSubId: Int): SwitchAttemptResult {
        if (targetSubId <= 0) {
            return SwitchAttemptResult(false, -1, "ID de suscripción inválido ($targetSubId).")
        }
        val status = getStatus(context)
        if (status != ShizukuStatus.READY) {
            return SwitchAttemptResult(false, -1, "Shizuku no está listo: ${status.label}.")
        }

        return try {
            val uid = Shizuku.getUid()
            val callingPkg = resolveCallingPackage(context, uid)
            val isub = getService(SUBSCRIPTION_SERVICE, SUBSCRIPTION_INTERFACE)

            // 1. Set default mobile data subscription
            invoke(
                isub,
                SUBSCRIPTION_INTERFACE,
                "setDefaultDataSubId",
                arrayOf(Int::class.javaPrimitiveType!!),
                targetSubId
            )

            // 2. Ensure mobile data is enabled for the newly selected SIM (AOSP Settings parity)
            val dataEnabledNote = runCatching {
                enableUserDataForSub(targetSubId, uid, callingPkg)
                "datos habilitados"
            }.getOrElse { err ->
                "setDefaultDataSubId ok (aviso datos: ${err.message ?: err.javaClass.simpleName})"
            }

            // 3. Brief wait & readback verification
            runCatching { Thread.sleep(280L) }
            val verified = (invoke(
                isub,
                SUBSCRIPTION_INTERFACE,
                "getDefaultDataSubId",
                emptyArray()
            ) as? Int) ?: -1

            if (verified == targetSubId) {
                SwitchAttemptResult(
                    success = true,
                    verifiedSubId = verified,
                    detail = "Cambio verificado vía Shizuku (UID $uid, $dataEnabledNote)."
                )
            } else {
                // Retry once more for Samsung One UI baseband sync
                invoke(
                    isub,
                    SUBSCRIPTION_INTERFACE,
                    "setDefaultDataSubId",
                    arrayOf(Int::class.javaPrimitiveType!!),
                    targetSubId
                )
                runCatching { Thread.sleep(350L) }
                val secondCheck = (invoke(
                    isub,
                    SUBSCRIPTION_INTERFACE,
                    "getDefaultDataSubId",
                    emptyArray()
                ) as? Int) ?: -1

                if (secondCheck == targetSubId) {
                    SwitchAttemptResult(
                        success = true,
                        verifiedSubId = secondCheck,
                        detail = "Cambio verificado en 2º intento vía Shizuku (UID $uid)."
                    )
                } else {
                    SwitchAttemptResult(
                        success = false,
                        verifiedSubId = secondCheck,
                        detail = "ISub respondió subId=$secondCheck en lugar de $targetSubId."
                    )
                }
            }
        } catch (e: SecurityException) {
            SwitchAttemptResult(
                success = false,
                verifiedSubId = -1,
                detail = "Permiso denegado por sistema/OEM: ${e.message ?: "SecurityException"}"
            )
        } catch (e: Exception) {
            SwitchAttemptResult(
                success = false,
                verifiedSubId = -1,
                detail = "Error Shizuku: ${e.message ?: e.javaClass.simpleName}"
            )
        }
    }

    private fun resolveCallingPackage(context: Context, uid: Int): String =
        if (uid == SHELL_UID) SHELL_PACKAGE else context.packageName

    private fun ensureHiddenApisAccessible() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || hiddenApisExempted) return
        if (!HiddenApiBypass.addHiddenApiExemptions("")) {
            throw IllegalStateException("No se pudo habilitar HiddenApiBypass")
        }
        hiddenApisExempted = true
    }

    private fun getService(serviceName: String, interfaceName: String): Any {
        ensureHiddenApisAccessible()
        val binder: IBinder = SystemServiceHelper.getSystemService(serviceName)
            ?: throw IllegalStateException("Servicio del sistema '$serviceName' no disponible")
        val stub = Class.forName("$interfaceName\$Stub")
        val asInterface = stub.getMethod("asInterface", IBinder::class.java)
        return asInterface.invoke(null, ShizukuBinderWrapper(binder))
            ?: throw IllegalStateException("asInterface devolvió null para $interfaceName")
    }

    private fun getActiveSubscriptionInfoList(isub: Any, callingPkg: String): List<SubscriptionInfo> {
        val raw: Any? = try {
            // API 35+
            invoke(
                isub,
                SUBSCRIPTION_INTERFACE,
                "getActiveSubscriptionInfoList",
                arrayOf(String::class.java, String::class.java, Boolean::class.javaPrimitiveType!!),
                callingPkg,
                null,
                true
            )
        } catch (_: NoSuchMethodException) {
            try {
                // API 30-34
                invoke(
                    isub,
                    SUBSCRIPTION_INTERFACE,
                    "getActiveSubscriptionInfoList",
                    arrayOf(String::class.java, String::class.java),
                    callingPkg,
                    null
                )
            } catch (_: NoSuchMethodException) {
                // API 29
                invoke(
                    isub,
                    SUBSCRIPTION_INTERFACE,
                    "getActiveSubscriptionInfoList",
                    arrayOf(String::class.java),
                    callingPkg
                )
            }
        }
        if (raw !is List<*>) return emptyList()
        return raw.filterIsInstance<SubscriptionInfo>()
    }

    private fun enableUserDataForSub(subId: Int, uid: Int, callingPkg: String) {
        val telephony = getService(TELEPHONY_SERVICE, TELEPHONY_INTERFACE)
        val dataPkg: String? = if (uid == ROOT_UID) null else callingPkg
        val reasonUser = TelephonyManager.DATA_ENABLED_REASON_USER
        try {
            // API 33+
            invoke(
                telephony,
                TELEPHONY_INTERFACE,
                "setDataEnabledForReason",
                arrayOf(
                    Int::class.javaPrimitiveType!!,
                    Int::class.javaPrimitiveType!!,
                    Boolean::class.javaPrimitiveType!!,
                    String::class.java
                ),
                subId,
                reasonUser,
                true,
                dataPkg
            )
        } catch (_: NoSuchMethodException) {
            try {
                // API 31-32
                invoke(
                    telephony,
                    TELEPHONY_INTERFACE,
                    "setDataEnabledForReason",
                    arrayOf(
                        Int::class.javaPrimitiveType!!,
                        Int::class.javaPrimitiveType!!,
                        Boolean::class.javaPrimitiveType!!
                    ),
                    subId,
                    reasonUser,
                    true
                )
            } catch (_: NoSuchMethodException) {
                try {
                    // API 29-30
                    invoke(
                        telephony,
                        TELEPHONY_INTERFACE,
                        "setUserDataEnabled",
                        arrayOf(Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!),
                        subId,
                        true
                    )
                } catch (_: NoSuchMethodException) {
                    invoke(
                        telephony,
                        TELEPHONY_INTERFACE,
                        "setDataEnabled",
                        arrayOf(Int::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!),
                        subId,
                        true
                    )
                }
            }
        }
    }

    private fun invoke(
        service: Any,
        interfaceName: String,
        methodName: String,
        parameterTypes: Array<Class<*>>,
        vararg args: Any?
    ): Any? {
        val method = Class.forName(interfaceName).getMethod(methodName, *parameterTypes)
        return try {
            method.invoke(service, *args)
        } catch (e: InvocationTargetException) {
            val cause = e.cause
            if (cause is Exception) throw cause
            if (cause is Error) throw cause
            throw e
        }
    }
}
