package com.simshift.autosim.location

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.simshift.autosim.SimShiftApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lightweight foreground monitor service that:
 * 1. Keeps the hardware Geofence active and synchronized.
 * 2. Listens in real time to Wi-Fi connect/disconnect events.
 * 3. Runs low-power periodic reconciliation (default 5 min, or faster during debounce countdown)
 *    for schedule transitions, Wi-Fi nearby scan, and GPS verification.
 */
class SimShiftMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        SimShiftNotifications.ensureChannels(this)
        startForegroundCompat()
        registerWifiCallback()
        startPeriodicLoop()
        SimShiftApp.instance.refreshHealthAndSims()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundCompat()
        scope.launch {
            val app = SimShiftApp.instance
            app.geofenceManager.syncGeofence(app.repository.config.value)
            app.evaluateAndSwitchIfNeeded(
                triggerSource = "Inicio de monitoreo",
                fetchFreshGps = true,
                bypassDebounce = false
            )
            updatePersistentNotification()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        unregisterWifiCallback()
        monitorJob?.cancel()
        scope.cancel()
        runCatching { SimShiftApp.instance.refreshHealthAndSims() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat() {
        val (title, subtitle) = buildNotificationCopy()
        val notif = SimShiftNotifications.buildMonitorNotification(this, title, subtitle)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    SimShiftNotifications.NOTIF_ID_MONITOR,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(SimShiftNotifications.NOTIF_ID_MONITOR, notif)
            }
        } catch (_: Exception) {
            // Fallback if location permission was revoked while backgrounded
            runCatching {
                startForeground(SimShiftNotifications.NOTIF_ID_MONITOR, notif)
            }
        }
    }

    private fun registerWifiCallback() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch {
                    delay(1200L)
                    SimShiftApp.instance.evaluateAndSwitchIfNeeded(
                        triggerSource = "Wi-Fi conectado",
                        fetchFreshGps = false,
                        bypassDebounce = true
                    )
                    updatePersistentNotification()
                }
            }

            override fun onLost(network: Network) {
                scope.launch {
                    delay(1500L)
                    SimShiftApp.instance.evaluateAndSwitchIfNeeded(
                        triggerSource = "Wi-Fi desconectado",
                        fetchFreshGps = true,
                        bypassDebounce = false
                    )
                    updatePersistentNotification()
                }
            }
        }
        wifiCallback = callback
        runCatching { cm.registerNetworkCallback(request, callback) }
    }

    private fun unregisterWifiCallback() {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        wifiCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        wifiCallback = null
    }

    private fun startPeriodicLoop() {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            while (isActive) {
                val app = SimShiftApp.instance
                val config = app.repository.config.value
                val runtime = app.runtimeState.state.value

                // Poll faster while a debounce timer is counting down so the switch fires promptly
                val sleepMs = if (runtime.pendingTransitionContext != null) {
                    15_000L
                } else {
                    (config.periodicCheckMinutes.coerceIn(1, 30) * 60_000L)
                }
                delay(sleepMs)

                if (!config.masterEnabled) {
                    updatePersistentNotification()
                    continue
                }

                // Trigger a Wi-Fi scan if nearby Wi-Fi detection is active
                if (config.workZone.wifiTriggerEnabled && config.workZone.wifiMatchNearby) {
                    app.wifiInspector.requestScan()
                    delay(1500L)
                }

                app.evaluateAndSwitchIfNeeded(
                    triggerSource = if (runtime.pendingTransitionContext != null) {
                        "Confirmación anti-rebote"
                    } else {
                        "Verificación periódica"
                    },
                    fetchFreshGps = config.workZone.geofenceEnabled && config.workZone.hasCoordinates,
                    bypassDebounce = false
                )
                updatePersistentNotification()
            }
        }
    }

    fun updatePersistentNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val (title, subtitle) = buildNotificationCopy()
        val notif = SimShiftNotifications.buildMonitorNotification(this, title, subtitle)
        runCatching { nm.notify(SimShiftNotifications.NOTIF_ID_MONITOR, notif) }
    }

    private fun buildNotificationCopy(): Pair<String, String> {
        val app = SimShiftApp.instance
        val config = app.repository.config.value
        val state = app.runtimeState.state.value
        val activeSim = state.activeSims.firstOrNull { it.subscriptionId == state.currentDefaultDataSubId }
        val simText = activeSim?.shortTitle ?: "Sin datos detectados"

        val zoneTitle = when {
            !config.masterEnabled -> "SimShift pausado"
            config.isOverrideActive(System.currentTimeMillis()) -> "Manual • $simText"
            state.lastEvaluation != null -> "${state.lastEvaluation.desiredContext.label} • $simText"
            else -> "SimShift activo • $simText"
        }

        val subtitle = state.lastEvaluation?.reason
            ?: if (config.workZone.hasCoordinates) "Monitoreando zona ${config.workZone.name}"
            else "Configura tu ubicación de trabajo para automatizar"

        return zoneTitle to subtitle
    }

    companion object {
        private const val ACTION_STOP = "com.simshift.autosim.ACTION_STOP_MONITOR"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, SimShiftMonitorService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, SimShiftMonitorService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
        }
    }
}
