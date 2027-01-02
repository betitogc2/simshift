package com.simshift.autosim.data

import android.content.Context
import com.simshift.autosim.domain.AppRule
import com.simshift.autosim.domain.ManualOverrideMode
import com.simshift.autosim.domain.ScheduleBehavior
import com.simshift.autosim.domain.ScheduleConfig
import com.simshift.autosim.domain.SimShiftConfig
import com.simshift.autosim.domain.SimSlotInfo
import com.simshift.autosim.domain.SwitchEnginePreference
import com.simshift.autosim.domain.SwitchLogEntry
import com.simshift.autosim.domain.ZoneRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class SimShiftRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<SimShiftConfig> = _config.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<SwitchLogEntry>> = _history.asStateFlow()

    @Synchronized
    fun updateConfig(transform: (SimShiftConfig) -> SimShiftConfig): SimShiftConfig {
        val updated = transform(_config.value)
        saveConfig(updated)
        _config.value = updated
        return updated
    }

    /**
     * Auto-assigns eSIM as the default SIM (outside zones) and Physical SIM for any zone/app rule
     * whose targetSimSubId is unassigned or no longer active.
     */
    @Synchronized
    fun ensureDefaultSimAssignments(activeSims: List<SimSlotInfo>): SimShiftConfig {
        if (activeSims.isEmpty()) return _config.value
        val current = _config.value
        val activeIds = activeSims.map { it.subscriptionId }.toSet()

        val physical = activeSims.firstOrNull { !it.isEmbedded }
            ?: activeSims.minByOrNull { it.slotIndex }
        val embedded = activeSims.firstOrNull { it.isEmbedded && it.subscriptionId != physical?.subscriptionId }
            ?: activeSims.firstOrNull { it.subscriptionId != physical?.subscriptionId }

        val defaultSubId = if (current.defaultSimSubId in activeIds) {
            current.defaultSimSubId
        } else {
            embedded?.subscriptionId ?: physical?.subscriptionId ?: -1
        }

        val fallbackRuleSubId = physical?.subscriptionId ?: defaultSubId
        var zonesChanged = false
        val updatedZones = current.zones.map { zone ->
            if (zone.targetSimSubId in activeIds) {
                zone
            } else {
                zonesChanged = true
                zone.copy(targetSimSubId = fallbackRuleSubId)
            }
        }

        var appsChanged = false
        val updatedAppRules = current.appRules.map { rule ->
            if (rule.targetSimSubId in activeIds) {
                rule
            } else {
                appsChanged = true
                rule.copy(targetSimSubId = fallbackRuleSubId)
            }
        }

        if (defaultSubId != current.defaultSimSubId || zonesChanged || appsChanged) {
            return updateConfig {
                it.copy(
                    defaultSimSubId = defaultSubId,
                    zones = updatedZones,
                    appRules = updatedAppRules
                )
            }
        }
        return current
    }

    @Synchronized
    fun appendHistory(entry: SwitchLogEntry) {
        val updated = (listOf(entry) + _history.value).take(MAX_HISTORY_ITEMS)
        saveHistory(updated)
        _history.value = updated
    }

    @Synchronized
    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY_JSON).apply()
        _history.value = emptyList()
    }

    private fun loadConfig(): SimShiftConfig {
        val raw = prefs.getString(KEY_CONFIG_JSON, null) ?: return SimShiftConfig()
        return parseConfigJson(raw)
    }

    private fun saveConfig(config: SimShiftConfig) {
        val zonesArr = JSONArray()
        for (zone in config.zones) {
            val schedObj = JSONObject().apply {
                put("enabled", zone.schedule.enabled)
                put("daysOfWeek", JSONArray(zone.schedule.daysOfWeek.sorted()))
                put("startMinutes", zone.schedule.startMinutes)
                put("endMinutes", zone.schedule.endMinutes)
                put("behavior", zone.schedule.behavior.name)
            }
            zonesArr.put(
                JSONObject().apply {
                    put("id", zone.id)
                    put("name", zone.name)
                    put("enabled", zone.enabled)
                    put("targetSimSubId", zone.targetSimSubId)
                    put("addressLabel", zone.addressLabel)
                    if (zone.latitude != null) put("latitude", zone.latitude)
                    if (zone.longitude != null) put("longitude", zone.longitude)
                    put("radiusMeters", zone.radiusMeters.toDouble())
                    put("geofenceEnabled", zone.geofenceEnabled)
                    put("wifiSsids", JSONArray(zone.wifiSsids))
                    put("wifiTriggerEnabled", zone.wifiTriggerEnabled)
                    put("wifiMatchNearby", zone.wifiMatchNearby)
                    put("schedule", schedObj)
                }
            )
        }

        val appsArr = JSONArray()
        for (rule in config.appRules) {
            appsArr.put(
                JSONObject().apply {
                    put("id", rule.id)
                    put("packageName", rule.packageName)
                    put("appLabel", rule.appLabel)
                    put("enabled", rule.enabled)
                    put("targetSimSubId", rule.targetSimSubId)
                }
            )
        }

        val root = JSONObject().apply {
            put("schemaVersion", 3)
            put("masterEnabled", config.masterEnabled)
            put("defaultSimSubId", config.defaultSimSubId)
            put("zones", zonesArr)
            put("appRulesEnabled", config.appRulesEnabled)
            put("appRules", appsArr)
            put("appExitHoldSeconds", config.appExitHoldSeconds)
            put("protectVoipCalls", config.protectVoipCalls)
            put("enginePreference", config.enginePreference.name)
            put("enterDebounceSeconds", config.enterDebounceSeconds)
            put("exitDebounceSeconds", config.exitDebounceSeconds)
            put("manualOverrideMode", config.manualOverrideMode.name)
            put("manualOverrideSubId", config.manualOverrideSubId)
            put("manualOverrideUntilMs", config.manualOverrideUntilMs)
            put("notifyOnSwitch", config.notifyOnSwitch)
            put("notifyIfShizukuStopped", config.notifyIfShizukuStopped)
            put("periodicCheckMinutes", config.periodicCheckMinutes)
        }

        prefs.edit().putString(KEY_CONFIG_JSON, root.toString()).apply()
    }

    private fun loadHistory(): List<SwitchLogEntry> {
        val raw = prefs.getString(KEY_HISTORY_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val ctx = o.optString("contextLabel", "").ifBlank {
                        // Backwards compat for v1.0.x entries
                        when (o.optString("targetContext", "")) {
                            "WORK" -> "En: Trabajo"
                            else -> "Fuera de zonas"
                        }
                    }
                    add(
                        SwitchLogEntry(
                            id = o.optLong("id", i.toLong()),
                            timestampMs = o.optLong("timestampMs", 0L),
                            fromSimLabel = o.optString("fromSimLabel", "Desconocida"),
                            toSimLabel = o.optString("toSimLabel", "Desconocida"),
                            toSubId = o.optInt("toSubId", -1),
                            contextLabel = ctx,
                            triggerSource = o.optString("triggerSource", ""),
                            engineUsed = o.optString("engineUsed", ""),
                            success = o.optBoolean("success", false),
                            detail = o.optString("detail", "")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveHistory(entries: List<SwitchLogEntry>) {
        val arr = JSONArray()
        for (entry in entries) {
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("timestampMs", entry.timestampMs)
                    put("fromSimLabel", entry.fromSimLabel)
                    put("toSimLabel", entry.toSimLabel)
                    put("toSubId", entry.toSubId)
                    put("contextLabel", entry.contextLabel)
                    put("triggerSource", entry.triggerSource)
                    put("engineUsed", entry.engineUsed)
                    put("success", entry.success)
                    put("detail", entry.detail)
                }
            )
        }
        prefs.edit().putString(KEY_HISTORY_JSON, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "simshift_prefs_v1"
        private const val KEY_CONFIG_JSON = "config_json"
        private const val KEY_HISTORY_JSON = "history_json"
        private const val MAX_HISTORY_ITEMS = 100

        /**
         * Parses both v2 (multi-zone) and legacy v1 (`workZone` + `schedule`) JSON configs cleanly.
         */
        fun parseConfigJson(raw: String): SimShiftConfig {
            return try {
                val obj = JSONObject(raw)
                val zones: List<ZoneRule>
                val defaultSimSubId: Int

                if (obj.has("zones")) {
                    defaultSimSubId = obj.optInt("defaultSimSubId", -1)
                    val arr = obj.optJSONArray("zones") ?: JSONArray()
                    val parsed = mutableListOf<ZoneRule>()
                    for (i in 0 until arr.length()) {
                        val z = arr.optJSONObject(i) ?: continue
                        parsed.add(parseZoneObject(z))
                    }
                    zones = parsed.ifEmpty {
                        listOf(ZoneRule(id = SimShiftConfig.DEFAULT_WORK_ZONE_ID, name = "Trabajo"))
                    }
                } else {
                    // Legacy v1.0.x migration -> wrap old single workZone + schedule into zones[0]
                    val legacyWorkSub = obj.optInt("workSimSubId", -1)
                    defaultSimSubId = obj.optInt("personalSimSubId", -1)
                    val zoneObj = obj.optJSONObject("workZone") ?: JSONObject()
                    val schedObj = obj.optJSONObject("schedule") ?: JSONObject()
                    zones = listOf(
                        ZoneRule(
                            id = SimShiftConfig.DEFAULT_WORK_ZONE_ID,
                            name = zoneObj.optString("name", "Trabajo"),
                            enabled = true,
                            targetSimSubId = legacyWorkSub,
                            addressLabel = zoneObj.optString("addressLabel", ""),
                            latitude = optNullableDouble(zoneObj, "latitude"),
                            longitude = optNullableDouble(zoneObj, "longitude"),
                            radiusMeters = zoneObj.optDouble("radiusMeters", 200.0).toFloat().coerceIn(80f, 1500f),
                            geofenceEnabled = zoneObj.optBoolean("geofenceEnabled", true),
                            wifiSsids = readStringList(zoneObj.optJSONArray("workWifiSsids")),
                            wifiTriggerEnabled = zoneObj.optBoolean("wifiTriggerEnabled", false),
                            wifiMatchNearby = zoneObj.optBoolean("wifiMatchNearby", true),
                            schedule = parseSchedule(schedObj)
                        )
                    )
                }

                val rawOverrideMode = obj.optString("manualOverrideMode", ManualOverrideMode.NONE.name)
                val overrideMode = when (rawOverrideMode) {
                    "FORCE_SIM", "FORCE_WORK", "FORCE_PERSONAL" -> ManualOverrideMode.FORCE_SIM
                    else -> ManualOverrideMode.NONE
                }
                val overrideSubId = when {
                    obj.has("manualOverrideSubId") -> obj.optInt("manualOverrideSubId", -1)
                    rawOverrideMode == "FORCE_WORK" -> obj.optInt("workSimSubId", -1)
                    rawOverrideMode == "FORCE_PERSONAL" -> obj.optInt("personalSimSubId", -1)
                    else -> -1
                }

                val appRules = mutableListOf<AppRule>()
                val appsArr = obj.optJSONArray("appRules")
                if (appsArr != null) {
                    for (i in 0 until appsArr.length()) {
                        val a = appsArr.optJSONObject(i) ?: continue
                        val pkg = a.optString("packageName", "").trim()
                        if (pkg.isEmpty()) continue
                        appRules.add(
                            AppRule(
                                id = a.optString("id", "").ifBlank { UUID.randomUUID().toString() },
                                packageName = pkg,
                                appLabel = a.optString("appLabel", pkg).ifBlank { pkg },
                                enabled = a.optBoolean("enabled", true),
                                targetSimSubId = a.optInt("targetSimSubId", -1)
                            )
                        )
                    }
                }

                SimShiftConfig(
                    masterEnabled = obj.optBoolean("masterEnabled", true),
                    defaultSimSubId = defaultSimSubId,
                    zones = zones,
                    appRulesEnabled = obj.optBoolean("appRulesEnabled", true),
                    appRules = appRules,
                    appExitHoldSeconds = obj.optInt("appExitHoldSeconds", 120).coerceIn(0, 600),
                    protectVoipCalls = obj.optBoolean("protectVoipCalls", true),
                    enginePreference = runCatching {
                        SwitchEnginePreference.valueOf(obj.optString("enginePreference", SwitchEnginePreference.HYBRID_AUTO.name))
                    }.getOrDefault(SwitchEnginePreference.HYBRID_AUTO),
                    enterDebounceSeconds = obj.optInt("enterDebounceSeconds", 15).coerceIn(0, 300),
                    exitDebounceSeconds = obj.optInt("exitDebounceSeconds", 90).coerceIn(0, 300),
                    manualOverrideMode = overrideMode,
                    manualOverrideSubId = overrideSubId,
                    manualOverrideUntilMs = obj.optLong("manualOverrideUntilMs", 0L),
                    notifyOnSwitch = obj.optBoolean("notifyOnSwitch", true),
                    notifyIfShizukuStopped = obj.optBoolean("notifyIfShizukuStopped", true),
                    periodicCheckMinutes = obj.optInt("periodicCheckMinutes", 5).coerceIn(1, 30)
                )
            } catch (_: Exception) {
                SimShiftConfig()
            }
        }

        private fun parseZoneObject(z: JSONObject): ZoneRule {
            return ZoneRule(
                id = z.optString("id", "").ifBlank { UUID.randomUUID().toString() },
                name = z.optString("name", "Lugar"),
                enabled = z.optBoolean("enabled", true),
                targetSimSubId = z.optInt("targetSimSubId", -1),
                addressLabel = z.optString("addressLabel", ""),
                latitude = optNullableDouble(z, "latitude"),
                longitude = optNullableDouble(z, "longitude"),
                radiusMeters = z.optDouble("radiusMeters", 200.0).toFloat().coerceIn(80f, 1500f),
                geofenceEnabled = z.optBoolean("geofenceEnabled", true),
                wifiSsids = readStringList(z.optJSONArray("wifiSsids")),
                wifiTriggerEnabled = z.optBoolean("wifiTriggerEnabled", false),
                wifiMatchNearby = z.optBoolean("wifiMatchNearby", true),
                schedule = parseSchedule(z.optJSONObject("schedule"))
            )
        }

        private fun parseSchedule(schedObj: JSONObject?): ScheduleConfig {
            if (schedObj == null) return ScheduleConfig()
            val days = mutableSetOf<Int>()
            val daysArr = schedObj.optJSONArray("daysOfWeek")
            if (daysArr != null) {
                for (i in 0 until daysArr.length()) {
                    val d = daysArr.optInt(i, -1)
                    if (d in 1..7) days.add(d)
                }
            } else {
                days.addAll(setOf(1, 2, 3, 4, 5))
            }
            return ScheduleConfig(
                enabled = schedObj.optBoolean("enabled", false),
                daysOfWeek = days,
                startMinutes = schedObj.optInt("startMinutes", 8 * 60),
                endMinutes = schedObj.optInt("endMinutes", 19 * 60),
                behavior = runCatching {
                    ScheduleBehavior.valueOf(
                        schedObj.optString("behavior", ScheduleBehavior.RESTRICT_WORK_DETECTION.name)
                    )
                }.getOrDefault(ScheduleBehavior.RESTRICT_WORK_DETECTION)
            )
        }

        private fun readStringList(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            val list = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val s = arr.optString(i).trim()
                if (s.isNotEmpty()) list.add(s)
            }
            return list
        }

        private fun optNullableDouble(obj: JSONObject, key: String): Double? {
            if (!obj.has(key) || obj.isNull(key)) return null
            return obj.optDouble(key).takeIf { !it.isNaN() }
        }
    }
}
