package com.simshift.autosim.domain

import java.util.Calendar
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin multi-zone decision engine that evaluates all enabled [ZoneRule] entries
 * (each with its own GPS geofence, Wi-Fi list, schedule, and target SIM) and falls back
 * to [SimShiftConfig.defaultSimSubId] when outside all configured areas.
 */
object ZoneDecisionEngine {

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

    fun isWithinSchedule(schedule: ScheduleConfig, nowCalendar: Calendar): Boolean {
        if (!schedule.enabled) return true
        val isoDay = calendarDayToIso(nowCalendar.get(Calendar.DAY_OF_WEEK))
        val minutesNow = nowCalendar.get(Calendar.HOUR_OF_DAY) * 60 + nowCalendar.get(Calendar.MINUTE)
        val start = schedule.startMinutes.coerceIn(0, 24 * 60 - 1)
        val end = schedule.endMinutes.coerceIn(0, 24 * 60 - 1)

        return if (start <= end) {
            isoDay in schedule.daysOfWeek && minutesNow in start until end
        } else {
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

    fun findMatchedWifi(zone: ZoneRule, wifi: WifiSnapshot): String? {
        if (!zone.wifiTriggerEnabled || zone.wifiSsids.isEmpty()) return null
        val configured = zone.wifiSsids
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
        geofenceHintZoneId: String? = null,
        geofenceHintInside: Boolean? = null,
        activeApp: ActiveAppSnapshot? = null
    ): ZoneEvaluation {
        // Compute telemetry for all enabled zones first
        val details = config.zones.filter { it.enabled }.map { zone ->
            val distance: Float? = if (zone.hasCoordinates && location != null) {
                distanceMeters(zone.latitude!!, zone.longitude!!, location.latitude, location.longitude)
            } else {
                null
            }
            val matchedWifi = findMatchedWifi(zone, wifi)
            val inSchedule = isWithinSchedule(zone.schedule, nowCalendar)

            val insideByGps: Boolean = when {
                !zone.geofenceEnabled || !zone.hasCoordinates -> false
                distance != null -> distance <= zone.radiusMeters
                geofenceHintZoneId == zone.id && geofenceHintInside != null -> geofenceHintInside
                else -> false
            }
            val insideByWifi: Boolean = matchedWifi != null
            val physicallyInZone: Boolean = insideByGps || insideByWifi

            val isMatched: Boolean = if (zone.schedule.enabled) {
                when (zone.schedule.behavior) {
                    ScheduleBehavior.RESTRICT_WORK_DETECTION -> inSchedule && physicallyInZone
                    ScheduleBehavior.FORCE_WORK_SIM_IN_SCHEDULE -> physicallyInZone || inSchedule
                }
            } else {
                physicallyInZone
            }

            ZoneMatchDetail(
                zoneId = zone.id,
                zoneName = zone.name.ifBlank { "Zona" },
                distanceMeters = distance,
                matchedWifiSsid = matchedWifi,
                isInSchedule = inSchedule,
                isMatched = isMatched,
                targetSimSubId = zone.targetSimSubId
            )
        }

        val nearest = details.filter { it.distanceMeters != null }.minByOrNull { it.distanceMeters!! }

        // 1. Check manual override first
        if (config.isOverrideActive(nowMs)) {
            val targetSub = config.manualOverrideSubId
            return ZoneEvaluation(
                matchedZoneId = null,
                matchedZoneName = null,
                targetSubId = targetSub,
                currentDataSubId = currentDataSubId,
                shouldSwitch = targetSub > 0 && currentDataSubId != targetSub,
                reason = "Anulación manual activa",
                nearestDistanceMeters = nearest?.distanceMeters,
                nearestZoneName = nearest?.zoneName,
                matchedWifiSsid = details.firstOrNull { it.matchedWifiSsid != null }?.matchedWifiSsid,
                isManualOverride = true,
                zoneDetails = details
            )
        }

        // 2. Check per-app rule (takes precedence over location zones while active, within exit hold, or in VoIP call)
        if (config.appRulesEnabled && activeApp != null) {
            val fgPkg = activeApp.foregroundPackage
            val directRule = if (!fgPkg.isNullOrBlank()) {
                config.appRules.firstOrNull {
                    it.enabled && it.targetSimSubId > 0 && it.packageName.equals(fgPkg, ignoreCase = true)
                }
            } else {
                null
            }

            if (directRule != null) {
                val label = directRule.appLabel.ifBlank { directRule.packageName }
                val shouldSwitch = config.masterEnabled &&
                    directRule.targetSimSubId > 0 &&
                    currentDataSubId != directRule.targetSimSubId
                return ZoneEvaluation(
                    matchedZoneId = null,
                    matchedZoneName = null,
                    targetSubId = directRule.targetSimSubId,
                    currentDataSubId = currentDataSubId,
                    shouldSwitch = shouldSwitch,
                    reason = "App abierta: $label",
                    nearestDistanceMeters = nearest?.distanceMeters,
                    nearestZoneName = nearest?.zoneName,
                    matchedWifiSsid = details.firstOrNull { it.matchedWifiSsid != null }?.matchedWifiSsid,
                    isManualOverride = false,
                    zoneDetails = details,
                    matchedAppPackage = directRule.packageName,
                    matchedAppLabel = label,
                    isAppRuleMatch = true
                )
            }

            // Check if we should hold the previously matched app's SIM (exit grace period or active VoIP call)
            val heldRule = if (!activeApp.activeAppPackage.isNullOrBlank() && activeApp.lastSeenMatchedMs > 0L) {
                config.appRules.firstOrNull {
                    it.enabled && it.targetSimSubId > 0 &&
                        it.packageName.equals(activeApp.activeAppPackage, ignoreCase = true)
                }
            } else {
                null
            }

            if (heldRule != null) {
                val elapsedSinceSeenSec = ((nowMs - activeApp.lastSeenMatchedMs) / 1000L).coerceAtLeast(0L)
                val withinHold = elapsedSinceSeenSec < config.appExitHoldSeconds.coerceAtLeast(0)
                val heldByVoip = config.protectVoipCalls && activeApp.isVoipCallActive

                if (withinHold || heldByVoip) {
                    val label = heldRule.appLabel.ifBlank { heldRule.packageName }
                    val reason = if (heldByVoip) {
                        "Manteniendo SIM por llamada activa ($label)"
                    } else {
                        val rem = (config.appExitHoldSeconds - elapsedSinceSeenSec).coerceAtLeast(1L)
                        "Manteniendo SIM de $label (${rem}s tras salir)"
                    }
                    val shouldSwitch = config.masterEnabled &&
                        heldRule.targetSimSubId > 0 &&
                        currentDataSubId != heldRule.targetSimSubId
                    return ZoneEvaluation(
                        matchedZoneId = null,
                        matchedZoneName = null,
                        targetSubId = heldRule.targetSimSubId,
                        currentDataSubId = currentDataSubId,
                        shouldSwitch = shouldSwitch,
                        reason = reason,
                        nearestDistanceMeters = nearest?.distanceMeters,
                        nearestZoneName = nearest?.zoneName,
                        matchedWifiSsid = details.firstOrNull { it.matchedWifiSsid != null }?.matchedWifiSsid,
                        isManualOverride = false,
                        zoneDetails = details,
                        matchedAppPackage = heldRule.packageName,
                        matchedAppLabel = label,
                        isAppRuleMatch = true
                    )
                }
            }
        }

        // 3. Protect active VoIP/voice call from being interrupted by a background zone switch
        if (config.protectVoipCalls && activeApp?.isVoipCallActive == true && currentDataSubId > 0) {
            return ZoneEvaluation(
                matchedZoneId = null,
                matchedZoneName = null,
                targetSubId = currentDataSubId,
                currentDataSubId = currentDataSubId,
                shouldSwitch = false,
                reason = "Llamada activa: cambio de SIM pausado para evitar cortes",
                nearestDistanceMeters = nearest?.distanceMeters,
                nearestZoneName = nearest?.zoneName,
                matchedWifiSsid = details.firstOrNull { it.matchedWifiSsid != null }?.matchedWifiSsid,
                isManualOverride = false,
                zoneDetails = details
            )
        }

        // 4. Pick winning matched zone (list priority order)
        val matchedZones = details.filter { it.isMatched && it.targetSimSubId > 0 }
        val winner: ZoneMatchDetail? = matchedZones.firstOrNull()

        if (winner != null) {
            val winningRule = config.zones.first { it.id == winner.zoneId }
            val reason = buildZoneMatchedReason(winningRule, winner)
            val shouldSwitch = config.masterEnabled &&
                winner.targetSimSubId > 0 &&
                currentDataSubId != winner.targetSimSubId
            return ZoneEvaluation(
                matchedZoneId = winner.zoneId,
                matchedZoneName = winner.zoneName,
                targetSubId = winner.targetSimSubId,
                currentDataSubId = currentDataSubId,
                shouldSwitch = shouldSwitch,
                reason = reason,
                nearestDistanceMeters = winner.distanceMeters ?: nearest?.distanceMeters,
                nearestZoneName = winner.zoneName,
                matchedWifiSsid = winner.matchedWifiSsid,
                isManualOverride = false,
                zoneDetails = details
            )
        }

        // 5. Outside all configured zones -> fall back to default SIM (e.g. Personal eSIM)
        val defaultSub = config.defaultSimSubId
        val shouldSwitch = config.masterEnabled &&
            defaultSub > 0 &&
            currentDataSubId != defaultSub
        val reason = buildDefaultReason(config, nearest)

        return ZoneEvaluation(
            matchedZoneId = null,
            matchedZoneName = null,
            targetSubId = defaultSub,
            currentDataSubId = currentDataSubId,
            shouldSwitch = shouldSwitch,
            reason = reason,
            nearestDistanceMeters = nearest?.distanceMeters,
            nearestZoneName = nearest?.zoneName,
            matchedWifiSsid = null,
            isManualOverride = false,
            zoneDetails = details
        )
    }

    private fun buildZoneMatchedReason(rule: ZoneRule, detail: ZoneMatchDetail): String {
        val label = detail.zoneName
        return when {
            detail.distanceMeters != null && detail.distanceMeters <= rule.radiusMeters && detail.matchedWifiSsid != null ->
                "En $label (${detail.distanceMeters.toInt()} m) y Wi-Fi \"${detail.matchedWifiSsid}\""
            detail.matchedWifiSsid != null ->
                "Wi-Fi de $label (\"${detail.matchedWifiSsid}\") detectado"
            detail.distanceMeters != null && detail.distanceMeters <= rule.radiusMeters ->
                "Dentro de $label (${detail.distanceMeters.toInt()} m)"
            rule.schedule.enabled && rule.schedule.behavior == ScheduleBehavior.FORCE_WORK_SIM_IN_SCHEDULE && detail.isInSchedule ->
                "Dentro del horario de $label"
            else ->
                "Dentro de la geocerca $label"
        }
    }

    private fun buildDefaultReason(config: SimShiftConfig, nearest: ZoneMatchDetail?): String {
        val hasTriggers = config.hasAnyZoneTrigger()
        return when {
            !config.masterEnabled -> "Automatización pausada"
            !hasTriggers && config.hasActiveAppRules() -> "Esperando app configurada → SIM por defecto"
            !hasTriggers -> "Sin zonas con ubicación o Wi-Fi configuradas"
            nearest != null && nearest.distanceMeters != null ->
                "Fuera de zonas (más cercana: ${nearest.zoneName} a ${formatDistance(nearest.distanceMeters)})"
            else ->
                "Fuera de todas las zonas configuradas → SIM por defecto"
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
 * Stateful anti-bounce gate keyed on target subscriptionId so GPS jitter does not cause rapid SIM flips.
 */
class TransitionDebouncer {
    private var pendingTargetSubId: Int = -1
    private var pendingContextLabel: String? = null
    private var pendingSinceMs: Long = 0L

    data class DebounceResult(
        val readyToSwitch: Boolean,
        val remainingSeconds: Int,
        val pendingTargetSubId: Int,
        val pendingContextLabel: String?,
        val pendingSinceMs: Long
    )

    fun check(
        evaluation: ZoneEvaluation,
        config: SimShiftConfig,
        nowMs: Long,
        bypassDebounce: Boolean = false
    ): DebounceResult {
        if (!evaluation.shouldSwitch || evaluation.targetSubId <= 0) {
            reset()
            return DebounceResult(false, 0, -1, null, 0L)
        }

        if (bypassDebounce || evaluation.isManualOverride || evaluation.isAppRuleMatch) {
            reset()
            return DebounceResult(true, 0, -1, null, 0L)
        }

        val requiredSeconds = if (evaluation.isInsideAnyZone) {
            config.enterDebounceSeconds.coerceAtLeast(0)
        } else {
            config.exitDebounceSeconds.coerceAtLeast(0)
        }

        if (requiredSeconds == 0) {
            reset()
            return DebounceResult(true, 0, -1, null, 0L)
        }

        if (pendingTargetSubId != evaluation.targetSubId) {
            pendingTargetSubId = evaluation.targetSubId
            pendingContextLabel = evaluation.contextLabel
            pendingSinceMs = nowMs
            return DebounceResult(false, requiredSeconds, pendingTargetSubId, pendingContextLabel, pendingSinceMs)
        }

        val elapsedSec = ((nowMs - pendingSinceMs) / 1000L).toInt().coerceAtLeast(0)
        return if (elapsedSec >= requiredSeconds) {
            reset()
            DebounceResult(true, 0, -1, null, 0L)
        } else {
            DebounceResult(
                readyToSwitch = false,
                remainingSeconds = (requiredSeconds - elapsedSec).coerceAtLeast(1),
                pendingTargetSubId = pendingTargetSubId,
                pendingContextLabel = pendingContextLabel,
                pendingSinceMs = pendingSinceMs
            )
        }
    }

    fun reset() {
        pendingTargetSubId = -1
        pendingContextLabel = null
        pendingSinceMs = 0L
    }
}
