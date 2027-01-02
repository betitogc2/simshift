package com.simshift.autosim.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ZoneDecisionEngineTest {

    private val workLat = 19.3542
    private val workLon = -99.2118
    private val office2Lat = 19.4326
    private val office2Lon = -99.1332

    private fun singleZoneConfig(
        geofenceEnabled: Boolean = true,
        wifiTriggerEnabled: Boolean = false,
        wifiMatchNearby: Boolean = true,
        wifiSsids: List<String> = emptyList(),
        schedule: ScheduleConfig = ScheduleConfig(),
        overrideMode: ManualOverrideMode = ManualOverrideMode.NONE,
        overrideSubId: Int = -1,
        overrideUntilMs: Long = 0L
    ) = SimShiftConfig(
        masterEnabled = true,
        defaultSimSubId = 2, // eSIM Personal outside zones
        zones = listOf(
            ZoneRule(
                id = "work_1",
                name = "Oficina 1",
                enabled = true,
                targetSimSubId = 1, // Physical SIM
                latitude = workLat,
                longitude = workLon,
                radiusMeters = 200f,
                geofenceEnabled = geofenceEnabled,
                wifiSsids = wifiSsids,
                wifiTriggerEnabled = wifiTriggerEnabled,
                wifiMatchNearby = wifiMatchNearby,
                schedule = schedule
            )
        ),
        enterDebounceSeconds = 15,
        exitDebounceSeconds = 90,
        manualOverrideMode = overrideMode,
        manualOverrideSubId = overrideSubId,
        manualOverrideUntilMs = overrideUntilMs
    )

    private fun calendarAt(dayOfWeek: Int, hour: Int, minute: Int): Calendar =
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, dayOfWeek)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

    @Test
    fun insideFirstZone_switchesToItsTargetSim() {
        val cfg = singleZoneConfig()
        val loc = LocationSnapshot(workLat + 0.0005, workLon, 15f, 1000L) // ~55m

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = loc,
            wifi = WifiSnapshot(),
            currentDataSubId = 2
        )

        assertEquals("work_1", eval.matchedZoneId)
        assertEquals("Oficina 1", eval.matchedZoneName)
        assertEquals(1, eval.targetSubId)
        assertTrue(eval.shouldSwitch)
    }

    @Test
    fun outsideAllZones_fallsBackToDefaultPersonalEsim() {
        val cfg = singleZoneConfig()
        val loc = LocationSnapshot(workLat + 0.01, workLon, 15f, 1000L) // ~1.1km

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = loc,
            wifi = WifiSnapshot(),
            currentDataSubId = 1
        )

        assertNull(eval.matchedZoneId)
        assertEquals(2, eval.targetSubId)
        assertTrue(eval.shouldSwitch)
    }

    @Test
    fun multipleZones_eachAreaAppliesItsOwnTargetSimAndRules() {
        val cfg = SimShiftConfig(
            masterEnabled = true,
            defaultSimSubId = 2, // eSIM Personal outside zones
            zones = listOf(
                ZoneRule(
                    id = "work_hq",
                    name = "San Ángel",
                    enabled = true,
                    targetSimSubId = 1, // Physical SIM
                    latitude = workLat,
                    longitude = workLon,
                    radiusMeters = 200f
                ),
                ZoneRule(
                    id = "office_2",
                    name = "Centro",
                    enabled = true,
                    targetSimSubId = 1, // Physical SIM
                    latitude = office2Lat,
                    longitude = office2Lon,
                    radiusMeters = 250f
                ),
                ZoneRule(
                    id = "home",
                    name = "Casa",
                    enabled = true,
                    targetSimSubId = 2, // eSIM Personal explicitly
                    geofenceEnabled = false,
                    wifiTriggerEnabled = true,
                    wifiSsids = listOf("MiCasa-5G")
                )
            )
        )

        // At Office 2 -> matches office_2 and switches to SIM 1
        val atOffice2 = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = LocationSnapshot(office2Lat, office2Lon, 12f, 1000L),
            wifi = WifiSnapshot(),
            currentDataSubId = 2
        )
        assertEquals("office_2", atOffice2.matchedZoneId)
        assertEquals(1, atOffice2.targetSubId)
        assertTrue(atOffice2.shouldSwitch)

        // At Home via Wi-Fi -> matches home and switches to eSIM 2
        val atHome = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = LocationSnapshot(19.5000, -99.2500, 15f, 1000L),
            wifi = WifiSnapshot(connectedSsid = "MiCasa-5G"),
            currentDataSubId = 1
        )
        assertEquals("home", atHome.matchedZoneId)
        assertEquals(2, atHome.targetSubId)
        assertTrue(atHome.shouldSwitch)
    }

    @Test
    fun overlappingZones_higherPriorityZoneWins() {
        val cfg = SimShiftConfig(
            masterEnabled = true,
            defaultSimSubId = 2,
            zones = listOf(
                ZoneRule(
                    id = "priority_1",
                    name = "Edificio A",
                    enabled = true,
                    targetSimSubId = 1,
                    latitude = workLat,
                    longitude = workLon,
                    radiusMeters = 300f
                ),
                ZoneRule(
                    id = "priority_2",
                    name = "Zona Amplia",
                    enabled = true,
                    targetSimSubId = 2,
                    latitude = workLat,
                    longitude = workLon,
                    radiusMeters = 500f
                )
            )
        )

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = LocationSnapshot(workLat, workLon, 10f, 1000L),
            wifi = WifiSnapshot(),
            currentDataSubId = 2
        )
        assertEquals("priority_1", eval.matchedZoneId)
        assertEquals(1, eval.targetSubId)
        assertTrue(eval.shouldSwitch)
    }

    @Test
    fun disabledZone_isIgnoredAndFallsBackToDefaultSim() {
        val cfg = SimShiftConfig(
            masterEnabled = true,
            defaultSimSubId = 2,
            zones = listOf(
                ZoneRule(
                    id = "paused_zone",
                    name = "Oficina Pausada",
                    enabled = false,
                    targetSimSubId = 1,
                    latitude = workLat,
                    longitude = workLon,
                    radiusMeters = 200f
                )
            )
        )

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = LocationSnapshot(workLat, workLon, 10f, 1000L),
            wifi = WifiSnapshot(),
            currentDataSubId = 1
        )
        assertNull(eval.matchedZoneId)
        assertEquals(2, eval.targetSubId)
        assertTrue(eval.shouldSwitch)
    }

    @Test
    fun nearbyWifiWithoutConnecting_matchesZone() {
        val cfg = singleZoneConfig(
            geofenceEnabled = false,
            wifiTriggerEnabled = true,
            wifiMatchNearby = true,
            wifiSsids = listOf("Corp-WiFi-5G")
        )
        val wifi = WifiSnapshot(
            connectedSsid = null,
            nearbySsids = setOf("Vecino", "corp-wifi-5g")
        )

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = null,
            wifi = wifi,
            currentDataSubId = 2
        )

        assertEquals("work_1", eval.matchedZoneId)
        assertEquals("Corp-WiFi-5G", eval.matchedWifiSsid)
        assertEquals(1, eval.targetSubId)
        assertTrue(eval.shouldSwitch)
    }

    @Test
    fun perZoneScheduleRestrictMode_ignoresZoneOutsideHours() {
        val schedule = ScheduleConfig(
            enabled = true,
            daysOfWeek = setOf(1, 2, 3, 4, 5),
            startMinutes = 9 * 60,
            endMinutes = 18 * 60,
            behavior = ScheduleBehavior.RESTRICT_WORK_DETECTION
        )
        val cfg = singleZoneConfig(schedule = schedule)
        val saturdayNoon = calendarAt(Calendar.SATURDAY, 12, 0)

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = LocationSnapshot(workLat, workLon, 10f, saturdayNoon.timeInMillis),
            wifi = WifiSnapshot(),
            currentDataSubId = 1,
            nowMs = saturdayNoon.timeInMillis,
            nowCalendar = saturdayNoon
        )

        assertNull(eval.matchedZoneId)
        assertEquals(2, eval.targetSubId)
        assertTrue(eval.shouldSwitch)
    }

    @Test
    fun overnightSchedule_matchesAfterMidnightNextDay() {
        val schedule = ScheduleConfig(
            enabled = true,
            daysOfWeek = setOf(1),
            startMinutes = 22 * 60,
            endMinutes = 6 * 60,
            behavior = ScheduleBehavior.FORCE_WORK_SIM_IN_SCHEDULE
        )
        assertTrue(ZoneDecisionEngine.isWithinSchedule(schedule, calendarAt(Calendar.TUESDAY, 2, 0)))
        assertFalse(ZoneDecisionEngine.isWithinSchedule(schedule, calendarAt(Calendar.TUESDAY, 7, 0)))
    }

    @Test
    fun manualOverride_takesPrecedenceUntilExpiry() {
        val now = 10_000L
        val cfg = singleZoneConfig(
            overrideMode = ManualOverrideMode.FORCE_SIM,
            overrideSubId = 2,
            overrideUntilMs = now + 60_000L
        )
        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = LocationSnapshot(workLat, workLon, 10f, now),
            wifi = WifiSnapshot(),
            currentDataSubId = 1,
            nowMs = now
        )

        assertTrue(eval.isManualOverride)
        assertEquals(2, eval.targetSubId)
        assertTrue(eval.shouldSwitch)
    }

    @Test
    fun debouncer_waitsForExitDebounceBeforeSwitchingToDefaultSim() {
        val debouncer = TransitionDebouncer()
        val cfg = singleZoneConfig()
        val evalExit = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = LocationSnapshot(workLat + 0.01, workLon, 15f, 1000L),
            wifi = WifiSnapshot(),
            currentDataSubId = 1,
            nowMs = 1_000L
        )

        val first = debouncer.check(evalExit, cfg, nowMs = 1_000L)
        assertFalse(first.readyToSwitch)
        assertEquals(90, first.remainingSeconds)

        val mid = debouncer.check(evalExit, cfg, nowMs = 46_000L)
        assertFalse(mid.readyToSwitch)
        assertEquals(45, mid.remainingSeconds)

        val done = debouncer.check(evalExit, cfg, nowMs = 92_000L)
        assertTrue(done.readyToSwitch)
    }

    @Test
    fun appRule_overridesOutsideLocationImmediatelyWithoutDebounce() {
        val debouncer = TransitionDebouncer()
        val cfg = singleZoneConfig().copy(
            appRulesEnabled = true,
            appRules = listOf(
                AppRule(
                    id = "teams",
                    packageName = "com.microsoft.teams",
                    appLabel = "Microsoft Teams",
                    enabled = true,
                    targetSimSubId = 1
                )
            ),
            appExitHoldSeconds = 120
        )
        val outsideLoc = LocationSnapshot(workLat + 0.05, workLon, 15f, 10_000L)
        val activeApp = ActiveAppSnapshot(
            foregroundPackage = "com.microsoft.teams",
            activeRuleId = "teams",
            activeAppPackage = "com.microsoft.teams",
            activeAppLabel = "Microsoft Teams",
            activeTargetSubId = 1,
            lastSeenMatchedMs = 10_000L,
            isInForegroundNow = true
        )

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = outsideLoc,
            wifi = WifiSnapshot(),
            currentDataSubId = 2,
            nowMs = 10_000L,
            activeApp = activeApp
        )

        assertTrue(eval.isAppRuleMatch)
        assertEquals("com.microsoft.teams", eval.matchedAppPackage)
        assertEquals(1, eval.targetSubId)
        assertTrue(eval.shouldSwitch)
        // AppRule switches immediately without waiting for GPS debounce
        assertTrue(debouncer.check(eval, cfg, nowMs = 10_000L).readyToSwitch)
    }

    @Test
    fun appRule_holdsSimDuringExitGraceAndRevertsAfterExpiry() {
        val cfg = singleZoneConfig().copy(
            appRulesEnabled = true,
            appRules = listOf(
                AppRule(
                    id = "teams",
                    packageName = "com.microsoft.teams",
                    appLabel = "Microsoft Teams",
                    enabled = true,
                    targetSimSubId = 1
                )
            ),
            appExitHoldSeconds = 120
        )
        val outsideLoc = LocationSnapshot(workLat + 0.05, workLon, 15f, 50_000L)
        // User left Teams at t=10s and is now in Chrome at t=50s (within 120s grace)
        val activeAppWithinGrace = ActiveAppSnapshot(
            foregroundPackage = "com.android.chrome",
            activeRuleId = "teams",
            activeAppPackage = "com.microsoft.teams",
            activeAppLabel = "Microsoft Teams",
            activeTargetSubId = 1,
            lastSeenMatchedMs = 10_000L,
            isInForegroundNow = false
        )

        val held = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = outsideLoc,
            wifi = WifiSnapshot(),
            currentDataSubId = 1,
            nowMs = 50_000L,
            activeApp = activeAppWithinGrace
        )
        assertTrue(held.isAppRuleMatch)
        assertEquals(1, held.targetSubId)
        assertFalse(held.shouldSwitch)

        // At t=135s (125s > 120s grace), should revert to default eSIM (subId 2)
        val expired = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = outsideLoc,
            wifi = WifiSnapshot(),
            currentDataSubId = 1,
            nowMs = 135_000L,
            activeApp = activeAppWithinGrace
        )
        assertFalse(expired.isAppRuleMatch)
        assertEquals(2, expired.targetSubId)
        assertTrue(expired.shouldSwitch)
    }

    @Test
    fun appRule_voipCallProtectsActiveSimEvenAfterGraceExpires() {
        val cfg = singleZoneConfig().copy(
            appRulesEnabled = true,
            appRules = listOf(
                AppRule(
                    id = "teams",
                    packageName = "com.microsoft.teams",
                    appLabel = "Microsoft Teams",
                    enabled = true,
                    targetSimSubId = 1
                )
            ),
            appExitHoldSeconds = 60,
            protectVoipCalls = true
        )
        val outsideLoc = LocationSnapshot(workLat + 0.05, workLon, 15f, 300_000L)
        val activeAppInCall = ActiveAppSnapshot(
            foregroundPackage = "com.android.chrome",
            activeRuleId = "teams",
            activeAppPackage = "com.microsoft.teams",
            activeAppLabel = "Microsoft Teams",
            activeTargetSubId = 1,
            lastSeenMatchedMs = 10_000L,
            isInForegroundNow = false,
            isVoipCallActive = true
        )

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = outsideLoc,
            wifi = WifiSnapshot(),
            currentDataSubId = 1,
            nowMs = 300_000L,
            activeApp = activeAppInCall
        )
        assertTrue(eval.isAppRuleMatch)
        assertEquals(1, eval.targetSubId)
        assertFalse(eval.shouldSwitch)
    }

    @Test
    fun masterDisabled_blocksAllAutomaticSwitches() {
        val cfg = singleZoneConfig().copy(
            masterEnabled = false,
            appRulesEnabled = true,
            appRules = listOf(
                AppRule(
                    id = "teams",
                    packageName = "com.microsoft.teams",
                    appLabel = "Microsoft Teams",
                    enabled = true,
                    targetSimSubId = 1
                )
            )
        )
        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = LocationSnapshot(workLat, workLon, 10f, 1_000L),
            wifi = WifiSnapshot(),
            currentDataSubId = 2,
            nowMs = 1_000L,
            activeApp = ActiveAppSnapshot(foregroundPackage = "com.microsoft.teams", isInForegroundNow = true)
        )
        assertFalse(eval.shouldSwitch)
    }
}
