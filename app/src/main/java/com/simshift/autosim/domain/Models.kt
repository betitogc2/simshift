package com.simshift.autosim.domain

import java.util.UUID

data class SimSlotInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String,
    val isEmbedded: Boolean,
    val isDefaultData: Boolean = false,
    val phoneNumber: String? = null
) {
    val typeLabel: String
        get() = if (isEmbedded) "eSIM" else "SIM física"

    val shortTitle: String
        get() {
            val base = displayName.ifBlank { carrierName }.ifBlank { "SIM ${slotIndex + 1}" }
            return "$base ($typeLabel)"
        }

    val compactLabel: String
        get() {
            val base = displayName.ifBlank { carrierName }.ifBlank { "SIM ${slotIndex + 1}" }
            return base
        }
}

enum class SwitchEnginePreference(val label: String, val description: String) {
    HYBRID_AUTO(
        label = "Shizuku + Notificación rápida (Recomendado)",
        description = "Cambio silencioso con pantalla apagada mediante Shizuku; si se detiene al reiniciar, envía notificación en 1 toque al Administrador de SIM."
    ),
    SHIZUKU_ONLY(
        label = "Solo Shizuku (silencioso)",
        description = "Solo cambia automáticamente cuando Shizuku está activo y avisa si Shizuku se detiene al reiniciar."
    )
}

enum class ScheduleBehavior(val label: String, val description: String) {
    RESTRICT_WORK_DETECTION(
        label = "Solo activar dentro del horario",
        description = "Fuera del horario configurado esta zona se ignora y aplica la SIM por defecto."
    ),
    FORCE_WORK_SIM_IN_SCHEDULE(
        label = "Ubicación O horario",
        description = "Aplica la SIM de esta regla si estás en la zona o dentro de su horario."
    )
}

enum class ManualOverrideMode(val label: String) {
    NONE("Automático"),
    FORCE_SIM("Manual")
}

data class ScheduleConfig(
    val enabled: Boolean = false,
    /** ISO day of week: 1 = Lunes .. 7 = Domingo */
    val daysOfWeek: Set<Int> = setOf(1, 2, 3, 4, 5),
    /** Minutes since midnight (e.g. 8*60 = 480 -> 08:00) */
    val startMinutes: Int = 8 * 60,
    val endMinutes: Int = 19 * 60,
    val behavior: ScheduleBehavior = ScheduleBehavior.RESTRICT_WORK_DETECTION
)

/**
 * Independent geographic/Wi-Fi/schedule area with its own target mobile-data SIM.
 */
data class ZoneRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Trabajo",
    val enabled: Boolean = true,
    /** Target subscriptionId when inside this area. -1 means auto-resolve to physical SIM. */
    val targetSimSubId: Int = -1,
    val addressLabel: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusMeters: Float = 200f,
    val geofenceEnabled: Boolean = true,
    val wifiSsids: List<String> = emptyList(),
    val wifiTriggerEnabled: Boolean = false,
    val wifiMatchNearby: Boolean = true,
    val schedule: ScheduleConfig = ScheduleConfig()
) {
    val hasCoordinates: Boolean
        get() = latitude != null && longitude != null

    val hasAnyTrigger: Boolean
        get() = (geofenceEnabled && hasCoordinates) ||
            (wifiTriggerEnabled && wifiSsids.isNotEmpty()) ||
            (schedule.enabled && schedule.behavior == ScheduleBehavior.FORCE_WORK_SIM_IN_SCHEDULE)
}

data class SimShiftConfig(
    val masterEnabled: Boolean = true,
    /** Default mobile-data SIM used outside all configured zones (typically Personal eSIM). */
    val defaultSimSubId: Int = -1,
    /** Ordered list of custom areas/zones with independent rules (higher index = lower priority on overlap). */
    val zones: List<ZoneRule> = listOf(ZoneRule(id = DEFAULT_WORK_ZONE_ID, name = "Trabajo")),
    val enginePreference: SwitchEnginePreference = SwitchEnginePreference.HYBRID_AUTO,
    val enterDebounceSeconds: Int = 15,
    val exitDebounceSeconds: Int = 90,
    val manualOverrideMode: ManualOverrideMode = ManualOverrideMode.NONE,
    val manualOverrideSubId: Int = -1,
    val manualOverrideUntilMs: Long = 0L,
    val notifyOnSwitch: Boolean = true,
    val notifyIfShizukuStopped: Boolean = true,
    val periodicCheckMinutes: Int = 5
) {
    fun isOverrideActive(nowMs: Long): Boolean {
        if (manualOverrideMode == ManualOverrideMode.NONE || manualOverrideSubId <= 0) return false
        return manualOverrideUntilMs == 0L || nowMs < manualOverrideUntilMs
    }

    fun hasAnyConfiguredTrigger(): Boolean =
        zones.any { it.enabled && it.hasAnyTrigger }

    companion object {
        const val DEFAULT_WORK_ZONE_ID = "zone_work_default"
    }
}

data class LocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val timestampMs: Long
)

data class WifiSnapshot(
    val connectedSsid: String? = null,
    val nearbySsids: Set<String> = emptySet(),
    val timestampMs: Long = 0L
)

data class ZoneMatchDetail(
    val zoneId: String,
    val zoneName: String,
    val distanceMeters: Float?,
    val matchedWifiSsid: String?,
    val isInSchedule: Boolean,
    val isMatched: Boolean,
    val targetSimSubId: Int
)

data class ZoneEvaluation(
    val matchedZoneId: String?,
    val matchedZoneName: String?,
    val targetSubId: Int,
    val currentDataSubId: Int,
    val shouldSwitch: Boolean,
    val reason: String,
    val nearestDistanceMeters: Float?,
    val nearestZoneName: String?,
    val matchedWifiSsid: String?,
    val isManualOverride: Boolean,
    val zoneDetails: List<ZoneMatchDetail> = emptyList()
) {
    val contextLabel: String
        get() = when {
            isManualOverride -> "Manual"
            !matchedZoneName.isNullOrBlank() -> "En: $matchedZoneName"
            else -> "Fuera de zonas"
        }

    val isInsideAnyZone: Boolean
        get() = matchedZoneId != null
}

data class SwitchLogEntry(
    val id: Long,
    val timestampMs: Long,
    val fromSimLabel: String,
    val toSimLabel: String,
    val toSubId: Int,
    val contextLabel: String,
    val triggerSource: String,
    val engineUsed: String,
    val success: Boolean,
    val detail: String
)

enum class ShizukuStatus(val label: String) {
    READY("Conectado y autorizado"),
    NEEDS_PERMISSION("Instalado — falta autorizar"),
    NOT_RUNNING("Detenido (iniciar vía depuración inalámbrica)"),
    NOT_INSTALLED("No instalado")
}

data class EngineHealthState(
    val shizukuStatus: ShizukuStatus = ShizukuStatus.NOT_INSTALLED,
    val shizukuUid: Int = -1,
    val shizukuVersionName: String? = null,
    val usbDebuggingEnabled: Boolean = false,
    val adbTimeoutDisabled: Boolean = false,
    val hasPhonePermission: Boolean = false,
    val hasFineLocation: Boolean = false,
    val hasBackgroundLocation: Boolean = false,
    val hasNotificationsPermission: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = false,
    val monitorServiceRunning: Boolean = false
) {
    val isLegacyPlayStoreShizuku: Boolean
        get() {
            val v = shizukuVersionName ?: return false
            return v.startsWith("13.5") || v.startsWith("13.4") || v.startsWith("13.3") || v.startsWith("12.")
        }
}

data class LiveRuntimeState(
    val activeSims: List<SimSlotInfo> = emptyList(),
    val currentDefaultDataSubId: Int = -1,
    val lastLocation: LocationSnapshot? = null,
    val lastWifi: WifiSnapshot = WifiSnapshot(),
    val lastEvaluation: ZoneEvaluation? = null,
    val pendingTargetSubId: Int = -1,
    val pendingContextLabel: String? = null,
    val pendingTransitionSinceMs: Long = 0L,
    val health: EngineHealthState = EngineHealthState()
)
