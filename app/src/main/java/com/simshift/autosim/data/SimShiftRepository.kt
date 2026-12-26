package com.simshift.autosim.data

import android.content.Context
import com.simshift.autosim.domain.ManualOverrideMode
import com.simshift.autosim.domain.ScheduleBehavior
import com.simshift.autosim.domain.ScheduleConfig
import com.simshift.autosim.domain.SimShiftConfig
import com.simshift.autosim.domain.SimSlotInfo
import com.simshift.autosim.domain.SwitchEnginePreference
import com.simshift.autosim.domain.SwitchLogEntry
import com.simshift.autosim.domain.TargetContext
import com.simshift.autosim.domain.WorkZoneConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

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
     * Auto-assigns physical SIM as Work SIM and eSIM as Personal SIM on first detection
     * if the user has not chosen custom assignments yet (or if saved subIds no longer exist).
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

        val workSubId = if (current.workSimSubId in activeIds) {
            current.workSimSubId
        } else {
            physical?.subscriptionId ?: -1
        }

        val personalSubId = if (current.personalSimSubId in activeIds && current.personalSimSubId != workSubId) {
            current.personalSimSubId
        } else {
            embedded?.subscriptionId ?: activeSims.firstOrNull { it.subscriptionId != workSubId }?.subscriptionId ?: -1
        }

        if (workSubId != current.workSimSubId || personalSubId != current.personalSimSubId) {
            return updateConfig {
                it.copy(workSimSubId = workSubId, personalSimSubId = personalSubId)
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
        return try {
            val obj = JSONObject(raw)
            val zoneObj = obj.optJSONObject("workZone") ?: JSONObject()
            val schedObj = obj.optJSONObject("schedule") ?: JSONObject()

            val ssids = mutableListOf<String>()
            val ssidArr = zoneObj.optJSONArray("workWifiSsids")
            if (ssidArr != null) {
                for (i in 0 until ssidArr.length()) {
                    val s = ssidArr.optString(i).trim()
                    if (s.isNotEmpty()) ssids.add(s)
                }
            }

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

            val lat = if (zoneObj.has("latitude") && !zoneObj.isNull("latitude")) {
                zoneObj.optDouble("latitude").takeIf { !it.isNaN() }
            } else null
            val lon = if (zoneObj.has("longitude") && !zoneObj.isNull("longitude")) {
                zoneObj.optDouble("longitude").takeIf { !it.isNaN() }
            } else null

            SimShiftConfig(
                masterEnabled = obj.optBoolean("masterEnabled", true),
                workSimSubId = obj.optInt("workSimSubId", -1),
                personalSimSubId = obj.optInt("personalSimSubId", -1),
                workZone = WorkZoneConfig(
                    name = zoneObj.optString("name", "Trabajo"),
                    addressLabel = zoneObj.optString("addressLabel", ""),
                    latitude = lat,
                    longitude = lon,
                    radiusMeters = zoneObj.optDouble("radiusMeters", 200.0).toFloat().coerceIn(80f, 1500f),
                    geofenceEnabled = zoneObj.optBoolean("geofenceEnabled", true),
                    workWifiSsids = ssids,
                    wifiTriggerEnabled = zoneObj.optBoolean("wifiTriggerEnabled", false),
                    wifiMatchNearby = zoneObj.optBoolean("wifiMatchNearby", true)
                ),
                schedule = ScheduleConfig(
                    enabled = schedObj.optBoolean("enabled", false),
                    daysOfWeek = days,
                    startMinutes = schedObj.optInt("startMinutes", 8 * 60),
                    endMinutes = schedObj.optInt("endMinutes", 19 * 60),
                    behavior = runCatching {
                        ScheduleBehavior.valueOf(schedObj.optString("behavior", ScheduleBehavior.RESTRICT_WORK_DETECTION.name))
                    }.getOrDefault(ScheduleBehavior.RESTRICT_WORK_DETECTION)
                ),
                enginePreference = runCatching {
                    SwitchEnginePreference.valueOf(obj.optString("enginePreference", SwitchEnginePreference.HYBRID_AUTO.name))
                }.getOrDefault(SwitchEnginePreference.HYBRID_AUTO),
                enterDebounceSeconds = obj.optInt("enterDebounceSeconds", 15).coerceIn(0, 300),
                exitDebounceSeconds = obj.optInt("exitDebounceSeconds", 90).coerceIn(0, 300),
                manualOverrideMode = runCatching {
                    ManualOverrideMode.valueOf(obj.optString("manualOverrideMode", ManualOverrideMode.NONE.name))
                }.getOrDefault(ManualOverrideMode.NONE),
                manualOverrideUntilMs = obj.optLong("manualOverrideUntilMs", 0L),
                notifyOnSwitch = obj.optBoolean("notifyOnSwitch", true),
                notifyIfShizukuStopped = obj.optBoolean("notifyIfShizukuStopped", true),
                periodicCheckMinutes = obj.optInt("periodicCheckMinutes", 5).coerceIn(1, 30)
            )
        } catch (_: Exception) {
            SimShiftConfig()
        }
    }

    private fun saveConfig(config: SimShiftConfig) {
        val zoneObj = JSONObject().apply {
            put("name", config.workZone.name)
            put("addressLabel", config.workZone.addressLabel)
            if (config.workZone.latitude != null) put("latitude", config.workZone.latitude)
            if (config.workZone.longitude != null) put("longitude", config.workZone.longitude)
            put("radiusMeters", config.workZone.radiusMeters.toDouble())
            put("geofenceEnabled", config.workZone.geofenceEnabled)
            put("workWifiSsids", JSONArray(config.workZone.workWifiSsids))
            put("wifiTriggerEnabled", config.workZone.wifiTriggerEnabled)
            put("wifiMatchNearby", config.workZone.wifiMatchNearby)
        }

        val schedObj = JSONObject().apply {
            put("enabled", config.schedule.enabled)
            put("daysOfWeek", JSONArray(config.schedule.daysOfWeek.sorted()))
            put("startMinutes", config.schedule.startMinutes)
            put("endMinutes", config.schedule.endMinutes)
            put("behavior", config.schedule.behavior.name)
        }

        val root = JSONObject().apply {
            put("masterEnabled", config.masterEnabled)
            put("workSimSubId", config.workSimSubId)
            put("personalSimSubId", config.personalSimSubId)
            put("workZone", zoneObj)
            put("schedule", schedObj)
            put("enginePreference", config.enginePreference.name)
            put("enterDebounceSeconds", config.enterDebounceSeconds)
            put("exitDebounceSeconds", config.exitDebounceSeconds)
            put("manualOverrideMode", config.manualOverrideMode.name)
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
                    add(
                        SwitchLogEntry(
                            id = o.optLong("id", i.toLong()),
                            timestampMs = o.optLong("timestampMs", 0L),
                            fromSimLabel = o.optString("fromSimLabel", "Desconocida"),
                            toSimLabel = o.optString("toSimLabel", "Desconocida"),
                            toSubId = o.optInt("toSubId", -1),
                            targetContext = runCatching {
                                TargetContext.valueOf(o.optString("targetContext", TargetContext.PERSONAL.name))
                            }.getOrDefault(TargetContext.PERSONAL),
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
                    put("targetContext", entry.targetContext.name)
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
    }
}
