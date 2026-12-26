package com.simshift.autosim.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ZoneDecisionEngineTest {

    private val workLat = 19.3542
    private val workLon = -99.2118

    private fun baseConfig(
        geofenceEnabled: Boolean = true,
        wifiTriggerEnabled: Boolean = false,
        wifiMatchNearby: Boolean = true,
        workWifiSsids: List<String> = emptyList(),
        schedule: ScheduleConfig = ScheduleConfig(),
        overrideMode: ManualOverrideMode = ManualOverrideMode.NONE,
        overrideUntilMs: Long = 0L
    ) = SimShiftConfig(
        masterEnabled = true,
        workSimSubId = 1,
        personalSimSubId = 2,
        workZone = WorkZoneConfig(
            name = "Oficina",
            latitude = workLat,
            longitude = workLon,
            radiusMeters = 200f,
            geofenceEnabled = geofenceEnabled,
            workWifiSsids = workWifiSsids,
            wifiTriggerEnabled = wifiTriggerEnabled,
            wifiMatchNearby = wifiMatchNearby
        ),
        schedule = schedule,
        enterDebounceSeconds = 15,
        exitDebounceSeconds = 90,
        manualOverrideMode = overrideMode,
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
    fun insideGeofence_switchesFromPersonalEsimToPhysicalWorkSim() {
        val cfg = baseConfig()
        val loc = LocationSnapshot(workLat + 0.0005, workLon, 15f, 1000L) // ~55 m away

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = loc,
            wifi = WifiSnapshot(),
            currentDataSubId = 2
        )

        assertEquals(TargetContext.WORK, eval.desiredContext)
        assertEquals(1, eval.targetSubId)
        assertTrue(eval.shouldSwitch)
        assertTrue((eval.distanceMeters ?: 999f) < 100f)
    }

    @Test
    fun outsideGeofence_switchesFromWorkSimToPersonalEsim() {
        val cfg = baseConfig()
        val loc = LocationSnapshot(workLat + 0.01, workLon, 15f, 1000L) // ~1.1 km away

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = loc,
            wifi = WifiSnapshot(),
            currentDataSubId = 1
        )

        assertEquals(TargetContext.PERSONAL, eval.desiredContext)
        assertEquals(2, eval.targetSubId)
        assertTrue(eval.shouldSwitch)
        assertTrue((eval.distanceMeters ?: 0f) > 900f)
    }

    @Test
    fun alreadyOnTargetSim_doesNotSwitch() {
        val cfg = baseConfig()
        val loc = LocationSnapshot(workLat, workLon, 10f, 1000L)

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = loc,
            wifi = WifiSnapshot(),
            currentDataSubId = 1
        )

        assertEquals(TargetContext.WORK, eval.desiredContext)
        assertFalse(eval.shouldSwitch)
    }

    @Test
    fun nearbyWifiDetectedWithoutConnecting_triggersWorkSim() {
        val cfg = baseConfig(
            geofenceEnabled = false,
            wifiTriggerEnabled = true,
            wifiMatchNearby = true,
            workWifiSsids = listOf("Corp-WiFi-5G")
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

        assertEquals(TargetContext.WORK, eval.desiredContext)
        assertEquals("Corp-WiFi-5G", eval.matchedWifiSsid)
        assertTrue(eval.shouldSwitch)
    }

    @Test
    fun nearbyWifiDisabled_ignoresNearbyWhenNotConnected() {
        val cfg = baseConfig(
            geofenceEnabled = false,
            wifiTriggerEnabled = true,
            wifiMatchNearby = false,
            workWifiSsids = listOf("Corp-WiFi-5G")
        )
        val wifi = WifiSnapshot(
            connectedSsid = null,
            nearbySsids = setOf("Corp-WiFi-5G")
        )

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = null,
            wifi = wifi,
            currentDataSubId = 1
        )

        assertEquals(TargetContext.PERSONAL, eval.desiredContext)
        assertTrue(eval.shouldSwitch)
    }

    @Test
    fun scheduleRestrictMode_forcesPersonalOutsideWorkHoursEvenInsideGeofence() {
        val schedule = ScheduleConfig(
            enabled = true,
            daysOfWeek = setOf(1, 2, 3, 4, 5), // Mon-Fri
            startMinutes = 9 * 60,
            endMinutes = 18 * 60,
            behavior = ScheduleBehavior.RESTRICT_WORK_DETECTION
        )
        val cfg = baseConfig(schedule = schedule)
        val saturdayNoon = calendarAt(Calendar.SATURDAY, 12, 0)

        val eval = ZoneDecisionEngine.evaluate(
            config = cfg,
            location = LocationSnapshot(workLat, workLon, 10f, saturdayNoon.timeInMillis),
            wifi = WifiSnapshot(),
            currentDataSubId = 1,
            nowMs = saturdayNoon.timeInMillis,
            nowCalendar = saturdayNoon
        )

        assertFalse(eval.isInSchedule)
        assertEquals(TargetContext.PERSONAL, eval.desiredContext)
        assertTrue(eval.shouldSwitch)
    }

    @Test
    fun overnightSchedule_matchesAfterMidnightNextDay() {
        val schedule = ScheduleConfig(
            enabled = true,
            daysOfWeek = setOf(1), // Monday night shift 22:00 -> Tuesday 06:00
            startMinutes = 22 * 60,
            endMinutes = 6 * 60,
            behavior = ScheduleBehavior.FORCE_WORK_SIM_IN_SCHEDULE
        )
        val tuesday2am = calendarAt(Calendar.TUESDAY, 2, 0)
        assertTrue(ZoneDecisionEngine.isWithinSchedule(schedule, tuesday2am))

        val tuesday7am = calendarAt(Calendar.TUESDAY, 7, 0)
        assertFalse(ZoneDecisionEngine.isWithinSchedule(schedule, tuesday7am))
    }

    @Test
    fun manualOverride_takesPrecedenceUntilExpiry() {
        val now = 10_000L
        val cfg = baseConfig(
            overrideMode = ManualOverrideMode.FORCE_PERSONAL,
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
        assertEquals(TargetContext.PERSONAL, eval.desiredContext)
        assertTrue(eval.shouldSwitch)
    }

    @Test
    fun debouncer_waitsForExitDebounceBeforeSwitching() {
        val debouncer = TransitionDebouncer()
        val cfg = baseConfig()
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
}
