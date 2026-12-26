package com.simshift.autosim.domain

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
        label = "Híbrido (Recomendado)",
        description = "Shizuku silencioso incluso con pantalla apagada; si se detiene al reiniciar, usa Accesibilidad y notificación rápida."
    ),
    SHIZUKU_ONLY(
        label = "Solo Shizuku",
        description = "Cambio directo y silencioso en segundo plano. Si Shizuku no está activo, envía notificación de aviso."
    ),
    ACCESSIBILITY_ONLY(
        label = "Solo Accesibilidad",
        description = "Sin Shizuku: abre el Administrador de SIM de Samsung y cambia al desbloquear la pantalla."
    )
}

enum class ScheduleBehavior(val label: String, val description: String) {
    RESTRICT_WORK_DETECTION(
        label = "Solo cambiar dentro del horario",
        description = "Fuera del horario laboral mantiene siempre tu eSIM personal, incluso si sigues cerca del trabajo."
    ),
    FORCE_WORK_SIM_IN_SCHEDULE(
        label = "Zona O horario laboral",
        description = "Usa la SIM física si estás en la zona de trabajo o dentro de tu horario laboral."
    )
}

enum class ManualOverrideMode(val label: String) {
    NONE("Automático"),
    FORCE_WORK("Forzar SIM trabajo"),
    FORCE_PERSONAL("Forzar eSIM personal")
}

enum class TargetContext(val label: String) {
    WORK("En el trabajo"),
    PERSONAL("Fuera del trabajo")
}

data class WorkZoneConfig(
    val name: String = "Trabajo",
    val addressLabel: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radiusMeters: Float = 200f,
    val geofenceEnabled: Boolean = true,
    val workWifiSsids: List<String> = emptyList(),
    val wifiTriggerEnabled: Boolean = false,
    val wifiMatchNearby: Boolean = true
) {
    val hasCoordinates: Boolean
        get() = latitude != null && longitude != null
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

data class SimShiftConfig(
    val masterEnabled: Boolean = true,
    val workSimSubId: Int = -1,
    val personalSimSubId: Int = -1,
    val workZone: WorkZoneConfig = WorkZoneConfig(),
    val schedule: ScheduleConfig = ScheduleConfig(),
    val enginePreference: SwitchEnginePreference = SwitchEnginePreference.HYBRID_AUTO,
    val enterDebounceSeconds: Int = 15,
    val exitDebounceSeconds: Int = 90,
    val manualOverrideMode: ManualOverrideMode = ManualOverrideMode.NONE,
    val manualOverrideUntilMs: Long = 0L,
    val notifyOnSwitch: Boolean = true,
    val notifyIfShizukuStopped: Boolean = true,
    val periodicCheckMinutes: Int = 5
) {
    fun hasValidSimPair(): Boolean =
        workSimSubId > 0 && personalSimSubId > 0 && workSimSubId != personalSimSubId

    fun isOverrideActive(nowMs: Long): Boolean {
        if (manualOverrideMode == ManualOverrideMode.NONE) return false
        return manualOverrideUntilMs == 0L || nowMs < manualOverrideUntilMs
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

data class ZoneEvaluation(
    val desiredContext: TargetContext,
    val targetSubId: Int,
    val currentDataSubId: Int,
    val shouldSwitch: Boolean,
    val reason: String,
    val distanceMeters: Float?,
    val matchedWifiSsid: String?,
    val isInSchedule: Boolean,
    val isManualOverride: Boolean
)

data class SwitchLogEntry(
    val id: Long,
    val timestampMs: Long,
    val fromSimLabel: String,
    val toSimLabel: String,
    val toSubId: Int,
    val targetContext: TargetContext,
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
    val accessibilityEnabled: Boolean = false,
    val hasPhonePermission: Boolean = false,
    val hasFineLocation: Boolean = false,
    val hasBackgroundLocation: Boolean = false,
    val hasNotificationsPermission: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = false,
    val monitorServiceRunning: Boolean = false
)

data class LiveRuntimeState(
    val activeSims: List<SimSlotInfo> = emptyList(),
    val currentDefaultDataSubId: Int = -1,
    val lastLocation: LocationSnapshot? = null,
    val lastWifi: WifiSnapshot = WifiSnapshot(),
    val lastEvaluation: ZoneEvaluation? = null,
    val pendingTransitionContext: TargetContext? = null,
    val pendingTransitionSinceMs: Long = 0L,
    val pendingAccessibilityTargetLabel: String? = null,
    val health: EngineHealthState = EngineHealthState()
)
