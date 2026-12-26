package com.simshift.autosim.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.simshift.autosim.domain.WifiSnapshot
import com.simshift.autosim.domain.ZoneDecisionEngine

class WifiInspector(private val context: Context) {

    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivityManager: ConnectivityManager? =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    fun hasFineLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun captureSnapshot(): WifiSnapshot {
        val connected = getConnectedSsid()
        val nearby = getNearbySsids()
        return WifiSnapshot(
            connectedSsid = connected,
            nearbySsids = nearby,
            timestampMs = System.currentTimeMillis()
        )
    }

    @SuppressLint("MissingPermission")
    fun getConnectedSsid(): String? {
        if (!hasFineLocationPermission()) return null

        // Modern API 31+ via ConnectivityManager NetworkCapabilities
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && connectivityManager != null) {
            val active = connectivityManager.activeNetwork
            val caps = active?.let { connectivityManager.getNetworkCapabilities(it) }
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                val wifiInfo = caps.transportInfo as? WifiInfo
                val ssid = ZoneDecisionEngine.normalizeSsid(wifiInfo?.ssid)
                if (ssid.isNotEmpty()) return ssid
            }
        }

        // Fallback via WifiManager.connectionInfo (still works on many Samsung builds with location granted)
        @Suppress("DEPRECATION")
        val info = runCatching { wifiManager?.connectionInfo }.getOrNull()
        val normalized = ZoneDecisionEngine.normalizeSsid(info?.ssid)
        return normalized.ifEmpty { null }
    }

    @SuppressLint("MissingPermission")
    fun getNearbySsids(): Set<String> {
        val wm = wifiManager ?: return emptySet()
        if (!hasFineLocationPermission()) return emptySet()
        return runCatching {
            wm.scanResults.orEmpty()
                .mapNotNull { result ->
                    val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        result.wifiSsid?.toString()
                    } else {
                        @Suppress("DEPRECATION")
                        result.SSID
                    }
                    ZoneDecisionEngine.normalizeSsid(raw).takeIf { it.isNotEmpty() }
                }
                .toSortedSet(String.CASE_INSENSITIVE_ORDER)
        }.getOrDefault(emptySet())
    }

    @Suppress("DEPRECATION")
    fun requestScan(): Boolean {
        return runCatching { wifiManager?.startScan() == true }.getOrDefault(false)
    }
}
