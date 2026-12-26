package com.simshift.autosim.domain

import java.util.Calendar
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin decision engine that determines whether the device should use
 * the Work SIM (physical SIM) or Personal SIM (eSIM) based on:
 * - Manual override
 * - Geofence GPS distance
 * - Work Wi-Fi (connected or nearby scan results)
 * - Optional work schedule
 * Plus anti-bounce debounce tracking to avoid GPS drift flapping.
 */
object ZoneDecisionEngine {

    /**
     * Haversine great-circle distance in meters between two WGS84 coordinates.
     */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val earthRadiusMeters = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val radLat1 = Math.toRadians(lat1)
        val radLat2 = Math.toRadians(lat2)

        val a = sin(dLat / 2.0).pow(2) +
            cos(radLat1) * cos(radLat2) * sin(dLon / 2.0).pow(2)
        val c = 2.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        return (earthRadiusMeters * c).toFloat()
    }

    /**
     * Evaluates whether [nowCalendar] falls inside the configured work schedule.
     * Supports normal daytime schedules (e.g. 08:00-19:00) and overnight shifts (e.g. 22:00-06:00).
     */
    fun isWithinSchedule(schedule: ScheduleConfig, nowCalendar: Calendar): Boolean {
        if (!schedule.enabled) return true
        val isoDay = calendarDayToIso(nowCalendar.get(Calendar.DAY_OF_WEEK))
        val minutesNow = nowCalendar.get(Calendar.HOUR_OF_DAY) * 60 + nowCalendar.get(Calendar.MINUTE)
        val start = schedule.startMinutes.coerceIn(0, 24 * 60 - 1)
        val end = schedule.endMinutes.coerceIn(0, 24 * 60 - 1)

        return if (start <= end) {
            isoDay in schedule.daysOfWeek && minutesNow in start until end
        } else {
            // Overnight shift (e.g. 22:00 -> 06:00)
            val prevIsoDay = if (isoDay == 1) 7 else isoDay - 1
            (isoDay in schedule.daysOfWeek && minutesNow >= start) ||
                (prevIsoDay in schedule.daysOfWeek && minutesNow < end)
        }
    }

    fun calendarDayToIso(calendarDayOfWeek: Int): Int = when (calendarDayOfWeek) {
        Calendar.MONDAY -> 1
        Calendar.TUESDAY -> 2
        Calendar.WEDNESDAY -> 3
        Calendar.THURSDAY -> 4
        Calendar.FRIDAY -> 5
        Calendar.SATURDAY -> 6
        Calendar.SUNDAY -> 7
        else -> 1
    }

    fun normalizeSsid(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.trim().removeSurrounding("\"")
        if (trimmed.equals("<unknown ssid>", ignoreCase = true)) return ""
        return trimmed
    }

    fun findMatchedWorkWifi(zone: WorkZoneConfig, wifi: WifiSnapshot): String? {
        if (!zone.wifiTriggerEnabled || zone.workWifiSsids.isEmpty()) return null
        val configured = zone.workWifiSsids
            .map { normalizeSsid(it) }
            .filter { it.isNotEmpty() }
        if (configured.isEmpty()) return null

        val connected = normalizeSsid(wifi.connectedSsid)
        if (connected.isNotEmpty()) {
            configured.firstOrNull { it.equals(connected, ignoreCase = true) }?.let { return it }
        }

        if (zone.wifiMatchNearby && wifi.nearbySsids.isNotEmpty()) {
            val nearbyNormalized = wifi.nearbySsids.map { normalizeSsid(it) }.filter { it.isNotEmpty() }
            for (target in configured) {
                if (nearbyNormalized.any { it.equals(target, ignoreCase = true) }) {
                    return target
                }
            }
        }
        return null
    }

    fun evaluate(
        config: SimShiftConfig,
        location: LocationSnapshot?,
        wifi: WifiSnapshot,
        currentDataSubId: Int,
        nowMs: Long = System.currentTimeMillis(),
        nowCalendar: Calendar = Calendar.getInstance().apply { timeInMillis = nowMs },
        geofenceHintInside: Boolean? = null
    ): ZoneEvaluation {
        val zone = config.workZone
        val distance: Float? = if (zone.hasCoordinates && location != null) {
            distanceMeters(zone.latitude!!, zone.longitude!!, location.latitude, location.longitude)
        } else {
            null
        }
        val matchedWifi = findMatchedWorkWifi(zone, wifi)
        val inSchedule = isWithinSchedule(config.schedule, nowCalendar)

        // 1. Check manual override first
        if (config.isOverrideActive(nowMs)) {
            val ctx = if (config.manualOverrideMode == ManualOverrideMode.FORCE_WORK) {
                TargetContext.WORK
            } else {
                TargetContext.PERSONAL
            }
            val targetSub = if (ctx == TargetContext.WORK) config.workSimSubId else config.personalSimSubId
            return ZoneEvaluation(
                desiredContext = ctx,
                targetSubId = targetSub,
                currentDataSubId = currentDataSubId,
                shouldSwitch = targetSub > 0 && currentDataSubId != targetSub,
                reason = "Anulación manual activa (${config.manualOverrideMode.label})",
                distanceMeters = distance,
                matchedWifiSsid = matchedWifi,
                isInSchedule = inSchedule,
                isManualOverride = true
            )
        }

        // 2. Evaluate physical presence at work via GPS geofence and/or Wi-Fi
        val insideByGps: Boolean? = when {
            !zone.geofenceEnabled || !zone.hasCoordinates -> null
            distance != null -> distance <= zone.radiusMeters
            geofenceHintInside != null -> geofenceHintInside
            else -> null
        }
        val insideByWifi: Boolean = matchedWifi != null
        val physicallyAtWork: Boolean = (insideByGps == true) || insideByWifi

        // 3. Apply optional schedule rules
        val desiredContext: TargetContext
        val reason: String

        if (config.schedule.enabled) {
            when (config.schedule.behavior) {
                ScheduleBehavior.RESTRICT_WORK_DETECTION -> {
                    if (!inSchedule) {
                        desiredContext = TargetContext.PERSONAL
                        reason = "Fuera del horario laboral → eSIM personal"
                    } else if (physicallyAtWork) {
                        desiredContext = TargetContext.WORK
                        reason = buildWorkReason(zone.name, distance, matchedWifi)
                    } else {
                        desiredContext = TargetContext.PERSONAL
                        reason = buildPersonalReason(zone.name, distance, zone.geofenceEnabled && zone.hasCoordinates, zone.wifiTriggerEnabled)
                    }
                }
                ScheduleBehavior.FORCE_WORK_SIM_IN_SCHEDULE -> {
                    if (physicallyAtWork) {
                        desiredContext = TargetContext.WORK
                        reason = buildWorkReason(zone.name, distance, matchedWifi)
                    } else if (inSchedule) {
                        desiredContext = TargetContext.WORK
                        reason = "Dentro del horario laboral → SIM de trabajo"
                    } else {
                        desiredContext = TargetContext.PERSONAL
                        reason = buildPersonalReason(zone.name, distance, zone.geofenceEnabled && zone.hasCoordinates, zone.wifiTriggerEnabled)
                    }
                }
            }
        } else {
            if (physicallyAtWork) {
                desiredContext = TargetContext.WORK
                reason = buildWorkReason(zone.name, distance, matchedWifi)
            } else {
                desiredContext = TargetContext.PERSONAL
                reason = buildPersonalReason(zone.name, distance, zone.geofenceEnabled && zone.hasCoordinates, zone.wifiTriggerEnabled)
            }
        }

        val targetSub = if (desiredContext == TargetContext.WORK) {
            config.workSimSubId
        } else {
            config.personalSimSubId
        }
        val shouldSwitch = config.masterEnabled &&
            config.hasValidSimPair() &&
            targetSub > 0 &&
            currentDataSubId != targetSub

        return ZoneEvaluation(
            desiredContext = desiredContext,
            targetSubId = targetSub,
            currentDataSubId = currentDataSubId,
            shouldSwitch = shouldSwitch,
            reason = reason,
            distanceMeters = distance,
            matchedWifiSsid = matchedWifi,
            isInSchedule = inSchedule,
            isManualOverride = false
        )
    }

    private fun buildWorkReason(zoneName: String, distance: Float?, matchedWifi: String?): String {
        val label = zoneName.ifBlank { "Trabajo" }
        return when {
            distance != null && matchedWifi != null ->
                "En $label (${distance.toInt()} m) y Wi-Fi \"$matchedWifi\""
            matchedWifi != null ->
                "Wi-Fi de trabajo \"$matchedWifi\" detectado"
            distance != null ->
                "Dentro de $label (${distance.toInt()} m)"
            else ->
                "Dentro de la geocerca $label"
        }
    }

    private fun buildPersonalReason(
        zoneName: String,
        distance: Float?,
        hasGeo: Boolean,
        hasWifi: Boolean
    ): String {
        val label = zoneName.ifBlank { "Trabajo" }
        return when {
            distance != null -> "Fuera de $label (${formatDistance(distance)})"
            hasGeo -> "Fuera de la geocerca $label"
            hasWifi -> "Sin Wi-Fi de trabajo en alcance"
            else -> "Zona de trabajo aún sin configurar"
        }
    }

    fun formatDistance(meters: Float): String {
        return if (meters >= 1000f) {
            String.format(java.util.Locale.US, "%.1f km", meters / 1000f)
        } else {
            "${meters.toInt()} m"
        }
    }
}

/**
 * Stateful anti-bounce gate so transient GPS drift does not cause rapid SIM flips.
 * Immediate triggers (manual override, explicit hardware geofence DWELL/EXIT, Wi-Fi match)
 * can pass bypassDebounce = true.
 */
class TransitionDebouncer {
    private var pendingContext: TargetContext? = null
    private var pendingSinceMs: Long = 0L

    data class DebounceResult(
        val readyToSwitch: Boolean,
        val remainingSeconds: Int,
        val pendingContext: TargetContext?,
        val pendingSinceMs: Long
    )

    fun check(
        evaluation: ZoneEvaluation,
        config: SimShiftConfig,
        nowMs: Long,
        bypassDebounce: Boolean = false
    ): DebounceResult {
        if (!evaluation.shouldSwitch) {
            reset()
            return DebounceResult(false, 0, null, 0L)
        }

        if (bypassDebounce || evaluation.isManualOverride) {
            reset()
            return DebounceResult(true, 0, null, 0L)
        }

        val requiredSeconds = if (evaluation.desiredContext == TargetContext.WORK) {
            config.enterDebounceSeconds.coerceAtLeast(0)
        } else {
            config.exitDebounceSeconds.coerceAtLeast(0)
        }

        if (requiredSeconds == 0) {
            reset()
            return DebounceResult(true, 0, null, 0L)
        }

        if (pendingContext != evaluation.desiredContext) {
            pendingContext = evaluation.desiredContext
            pendingSinceMs = nowMs
            return DebounceResult(false, requiredSeconds, pendingContext, pendingSinceMs)
        }

        val elapsedSec = ((nowMs - pendingSinceMs) / 1000L).toInt().coerceAtLeast(0)
        return if (elapsedSec >= requiredSeconds) {
            reset()
            DebounceResult(true, 0, null, 0L)
        } else {
            DebounceResult(
                readyToSwitch = false,
                remainingSeconds = (requiredSeconds - elapsedSec).coerceAtLeast(1),
                pendingContext = pendingContext,
                pendingSinceMs = pendingSinceMs
            )
        }
    }

    fun reset() {
        pendingContext = null
        pendingSinceMs = 0L
    }
}
