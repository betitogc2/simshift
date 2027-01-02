package com.simshift.autosim

import android.Manifest
import android.app.StatusBarManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.simshift.autosim.appmonitor.ForegroundAppInspector
import com.simshift.autosim.domain.CoordinateParser
import com.simshift.autosim.location.SimShiftNotifications
import com.simshift.autosim.switcher.ShizukuSimSwitcher
import com.simshift.autosim.switcher.SimSettingsOpener
import com.simshift.autosim.tile.SimShiftToggleTileService
import com.simshift.autosim.ui.SharedMapLocation
import com.simshift.autosim.ui.SimShiftScreen
import com.simshift.autosim.ui.theme.SimShiftTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private var capturingZoneId by mutableStateOf<String?>(null)
    private var pendingSharedLocation by mutableStateOf<SharedMapLocation?>(null)

    private val corePermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val app = SimShiftApp.instance
        app.refreshHealthAndSims()
        app.syncAutomationServices()
    }

    private val backgroundLocationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        val app = SimShiftApp.instance
        app.refreshHealthAndSims()
        app.syncAutomationServices()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        handleIncomingMapsIntent(intent)

        val app = SimShiftApp.instance

        setContent {
            SimShiftTheme {
                SimShiftScreen(
                    configFlow = app.repository.config,
                    runtimeFlow = app.runtimeState.state,
                    historyFlow = app.repository.history,
                    capturingZoneId = capturingZoneId,
                    pendingSharedLocation = pendingSharedLocation,
                    onDismissSharedLocation = { pendingSharedLocation = null },
                    onSetMasterEnabled = { enabled ->
                        app.setMasterEnabled(enabled, triggerSource = "Interruptor principal")
                    },
                    onUpdateConfig = { transform ->
                        app.repository.updateConfig(transform)
                        app.syncAutomationServices()
                        app.refreshHealthAndSims()
                    },
                    onManualSwitchSubId = { subId, label, hrs ->
                        app.manualSwitchToSubId(subId, label, hrs) { outcome ->
                            runOnUiThread {
                                Toast.makeText(
                                    this,
                                    "${outcome.engineUsed}: ${outcome.detail}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    onResumeAutomatic = { app.clearManualOverrideAndReevaluate() },
                    onCaptureLocationForZone = { zoneId -> captureLocationForZone(zoneId) },
                    onOpenGoogleMaps = { lat, lon ->
                        SimSettingsOpener.openGoogleMaps(this, lat, lon)
                        Toast.makeText(
                            this,
                            "Mantén presionado el punto en Google Maps y elige «Compartir → SimShift».",
                            Toast.LENGTH_LONG
                        ).show()
                    },
                    onSearchPlace = { query -> app.geofenceManager.forwardGeocode(query) },
                    onReverseGeocode = { lat, lon -> app.geofenceManager.reverseGeocodeLabel(lat, lon) },
                    onFetchMyLocation = {
                        val snap = withContext(Dispatchers.IO) {
                            app.geofenceManager.fetchFreshLocation(highAccuracy = true)
                        }
                        snap?.let { it.latitude to it.longitude }
                    },
                    onEvaluateNow = {
                        lifecycleScope.launch {
                            app.evaluateAndSwitchIfNeeded(
                                triggerSource = "Evaluación manual",
                                fetchFreshGps = true,
                                bypassDebounce = true
                            )
                        }
                    },
                    onScanWifi = {
                        lifecycleScope.launch(Dispatchers.IO) {
                            app.wifiInspector.requestScan()
                            kotlinx.coroutines.delay(1500L)
                            app.refreshHealthAndSims()
                        }
                    },
                    onRequestCorePermissions = { requestCorePermissions() },
                    onRequestBackgroundLocation = { requestBackgroundLocation() },
                    onRequestShizukuPermission = {
                        when (ShizukuSimSwitcher.requestPermission(this)) {
                            ShizukuSimSwitcher.PermissionRequestOutcome.ALREADY_GRANTED -> {
                                app.refreshHealthAndSims()
                                Toast.makeText(this, "SimShift ya está autorizado en Shizuku.", Toast.LENGTH_SHORT).show()
                            }
                            ShizukuSimSwitcher.PermissionRequestOutcome.DIALOG_REQUESTED -> {
                                Toast.makeText(
                                    this,
                                    "Acepta el permiso en el diálogo de Shizuku (o ábrelo en Aplicaciones autorizadas).",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                            ShizukuSimSwitcher.PermissionRequestOutcome.OPEN_SHIZUKU_MANUALLY -> {
                                Toast.makeText(
                                    this,
                                    "Abriendo Shizuku: ve a «Aplicaciones autorizadas» y activa SimShift.",
                                    Toast.LENGTH_LONG
                                ).show()
                                SimSettingsOpener.openShizukuOrStore(this)
                            }
                            ShizukuSimSwitcher.PermissionRequestOutcome.NOT_INSTALLED -> {
                                Toast.makeText(
                                    this,
                                    "Shizuku no está instalado. Descargando Shizuku-Next APK…",
                                    Toast.LENGTH_LONG
                                ).show()
                                SimSettingsOpener.downloadShizukuNextApk(this)
                            }
                            ShizukuSimSwitcher.PermissionRequestOutcome.NOT_RUNNING -> {
                                Toast.makeText(
                                    this,
                                    "Shizuku está detenido. Ábrelo e inícialo por Depuración inalámbrica.",
                                    Toast.LENGTH_LONG
                                ).show()
                                SimSettingsOpener.openShizukuOrStore(this)
                            }
                        }
                    },
                    onDownloadShizukuNext = {
                        SimSettingsOpener.downloadShizukuNextApk(this)
                        Toast.makeText(
                            this,
                            "Descargando Shizuku-Next APK… Toca la descarga para instalar.",
                            Toast.LENGTH_LONG
                        ).show()
                    },
                    onOpenShizuku = { SimSettingsOpener.openShizukuOrStore(this) },
                    onOpenShizukuAppInfo = { SimSettingsOpener.openShizukuAppInfo(this) },
                    onOpenDevSettings = { SimSettingsOpener.openWirelessDebuggingSettings(this) },
                    onOptimizeSamsungStability = {
                        lifecycleScope.launch {
                            val (_, msg) = withContext(Dispatchers.IO) {
                                ShizukuSimSwitcher.applySamsungStabilityTweaks(this@MainActivity)
                            }
                            app.refreshHealthAndSims()
                            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    onOpenBatterySettings = { SimSettingsOpener.openBatteryOptimizationSettings(this) },
                    onOpenSimManager = { SimSettingsOpener.openSimManager(this) },
                    onAddQuickTile = {
                        val requested = SimShiftToggleTileService.requestAddToQuickSettings(this) { code ->
                            val msg = when (code) {
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                    "Botón «SimShift» agregado a tu panel rápido."
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                    "El botón «SimShift» ya está en tu panel rápido."
                                else -> null
                            }
                            if (msg != null) {
                                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                            }
                        }
                        if (!requested) {
                            Toast.makeText(
                                this,
                                "Baja el panel rápido → toca el lápiz (Editar) y arrastra el botón «SimShift».",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    },
                    onGrantUsageStatsViaShizuku = {
                        lifecycleScope.launch {
                            val (ok, msg) = withContext(Dispatchers.IO) {
                                ShizukuSimSwitcher.grantUsageStatsPermission(this@MainActivity)
                            }
                            val verified = ForegroundAppInspector.hasUsageStatsPermission(this@MainActivity)
                            app.syncAutomationServices()
                            app.refreshHealthAndSims()
                            if (ok && verified) {
                                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                            } else {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Abriendo «Acceso de uso»: activa SimShift ahí.",
                                    Toast.LENGTH_LONG
                                ).show()
                                SimSettingsOpener.openUsageAccessSettings(this@MainActivity)
                            }
                        }
                    },
                    onOpenUsageAccessSettings = {
                        SimSettingsOpener.openUsageAccessSettings(this)
                    },
                    onOpenAppMonitorChannelSettings = {
                        SimShiftNotifications.ensureChannels(this)
                        SimSettingsOpener.openNotificationChannelSettings(
                            this,
                            SimShiftNotifications.CHANNEL_APP_MONITOR
                        )
                    },
                    onLoadInstalledApps = {
                        withContext(Dispatchers.IO) {
                            ForegroundAppInspector.listLaunchableApps(this@MainActivity)
                        }
                    },
                    onClearHistory = { app.repository.clearHistory() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingMapsIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val app = SimShiftApp.instance
        app.refreshHealthAndSims()
        app.syncAutomationServices()
    }

    private fun handleIncomingMapsIntent(intent: Intent?) {
        if (intent == null) return
        val raw = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        } ?: return
        if (raw.isBlank()) return

        val app = SimShiftApp.instance
        lifecycleScope.launch {
            Toast.makeText(this@MainActivity, "Leyendo ubicación de Google Maps…", Toast.LENGTH_SHORT).show()
            val resolved = CoordinateParser.resolveFromTextOrLink(raw) { addressQuery ->
                app.geofenceManager.forwardGeocode(addressQuery)
            }
            if (resolved == null) {
                Toast.makeText(
                    this@MainActivity,
                    "No se pudo leer el punto de Maps. Usa «Elegir punto en el mapa» dentro de SimShift.",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                val label = app.geofenceManager.reverseGeocodeLabel(resolved.first, resolved.second)
                pendingSharedLocation = SharedMapLocation(
                    latitude = resolved.first,
                    longitude = resolved.second,
                    addressLabel = label
                )
            }
        }
    }

    private fun requestCorePermissions() {
        val perms = buildList {
            add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        corePermissionsLauncher.launch(perms.toTypedArray())
    }

    private fun requestBackgroundLocation() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
    }

    private fun captureLocationForZone(zoneId: String) {
        val app = SimShiftApp.instance
        if (!app.geofenceManager.hasFineLocation()) {
            requestCorePermissions()
            Toast.makeText(this, "Concede permiso de ubicación y vuelve a tocar el botón.", Toast.LENGTH_LONG).show()
            return
        }
        capturingZoneId = zoneId
        lifecycleScope.launch {
            try {
                val loc = withContext(Dispatchers.IO) {
                    app.geofenceManager.fetchFreshLocation(highAccuracy = true)
                }
                if (loc == null) {
                    Toast.makeText(
                        this@MainActivity,
                        "No se pudo obtener señal GPS. Verifica que Ubicación esté encendida.",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    val label = app.geofenceManager.reverseGeocodeLabel(loc.latitude, loc.longitude)
                    val targetName = app.repository.config.value.zones
                        .firstOrNull { it.id == zoneId }?.name ?: "lugar"
                    app.repository.updateConfig { cfg ->
                        cfg.copy(
                            zones = cfg.zones.map { z ->
                                if (z.id == zoneId) {
                                    z.copy(
                                        latitude = loc.latitude,
                                        longitude = loc.longitude,
                                        addressLabel = label,
                                        geofenceEnabled = true
                                    )
                                } else {
                                    z
                                }
                            }
                        )
                    }
                    app.syncAutomationServices()
                    app.evaluateAndSwitchIfNeeded(
                        triggerSource = "Ubicación fijada en $targetName",
                        overrideLocation = loc,
                        bypassDebounce = true
                    )
                    Toast.makeText(
                        this@MainActivity,
                        "Ubicación guardada en «$targetName» (±${loc.accuracyMeters.toInt()} m).",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } finally {
                capturingZoneId = null
            }
        }
    }
}
