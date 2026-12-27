package com.simshift.autosim.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.simshift.autosim.domain.LocationSnapshot
import com.simshift.autosim.domain.SimShiftConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

class GeofenceManager(private val context: Context) {

    private val geofencingClient: GeofencingClient = LocationServices.getGeofencingClient(context)
    private val fusedClient = LocationServices.getFusedLocationProviderClient(context)

    fun hasFineLocation(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun hasBackgroundLocation(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    private fun buildGeofencePendingIntent(): PendingIntent {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, GEOFENCE_REQ_CODE, intent, flags)
    }

    @SuppressLint("MissingPermission")
    fun syncGeofence(config: SimShiftConfig) {
        val pendingIntent = buildGeofencePendingIntent()
        // Always clear existing geofences first so coordinate/radius/list changes apply cleanly
        geofencingClient.removeGeofences(pendingIntent).addOnCompleteListener {
            if (!config.masterEnabled || !hasFineLocation()) return@addOnCompleteListener

            val activeGeoZones = config.zones.filter { it.enabled && it.geofenceEnabled && it.hasCoordinates }
            if (activeGeoZones.isEmpty()) return@addOnCompleteListener

            val loiterMs = (config.enterDebounceSeconds.coerceIn(5, 300)) * 1000
            val geofences = activeGeoZones.map { zone ->
                Geofence.Builder()
                    .setRequestId(requestIdForZone(zone.id))
                    .setCircularRegion(
                        zone.latitude!!,
                        zone.longitude!!,
                        zone.radiusMeters.coerceIn(80f, 1500f)
                    )
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .setLoiteringDelay(loiterMs)
                    .setNotificationResponsiveness(15_000)
                    .setTransitionTypes(
                        Geofence.GEOFENCE_TRANSITION_ENTER or
                            Geofence.GEOFENCE_TRANSITION_DWELL or
                            Geofence.GEOFENCE_TRANSITION_EXIT
                    )
                    .build()
            }

            val request = GeofencingRequest.Builder()
                .setInitialTrigger(
                    GeofencingRequest.INITIAL_TRIGGER_ENTER or GeofencingRequest.INITIAL_TRIGGER_DWELL
                )
                .addGeofences(geofences)
                .build()

            runCatching {
                geofencingClient.addGeofences(request, pendingIntent)
            }
        }
    }

    fun removeGeofence() {
        runCatching {
            geofencingClient.removeGeofences(buildGeofencePendingIntent())
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun fetchFreshLocation(highAccuracy: Boolean = true): LocationSnapshot? {
        if (!hasFineLocation()) return null

        val priority = if (highAccuracy) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }

        val fusedLoc: Location? = suspendCancellableCoroutine { cont ->
            val cts = CancellationTokenSource()
            cont.invokeOnCancellation { cts.cancel() }
            fusedClient.getCurrentLocation(priority, cts.token)
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        if (cont.isActive) cont.resume(loc)
                    } else {
                        fusedClient.lastLocation
                            .addOnSuccessListener { last -> if (cont.isActive) cont.resume(last) }
                            .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                    }
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }

        val best = fusedLoc ?: readPlatformLastKnownLocation()
        return best?.let {
            LocationSnapshot(
                latitude = it.latitude,
                longitude = it.longitude,
                accuracyMeters = it.accuracy,
                timestampMs = if (it.time > 0L) it.time else System.currentTimeMillis()
            )
        }
    }

    @SuppressLint("MissingPermission")
    private fun readPlatformLastKnownLocation(): Location? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        return providers.mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
    }

    suspend fun reverseGeocodeLabel(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext ""
        return@withContext try {
            val geocoder = Geocoder(context, Locale.forLanguageTag("es-MX"))
            @Suppress("DEPRECATION")
            val results = geocoder.getFromLocation(lat, lon, 1).orEmpty()
            val addr = results.firstOrNull() ?: return@withContext ""
            listOfNotNull(
                addr.thoroughfare,
                addr.subLocality,
                addr.locality
            ).distinct().joinToString(", ").ifBlank { addr.getAddressLine(0).orEmpty() }
        } catch (_: Exception) {
            ""
        }
    }

    suspend fun forwardGeocode(query: String): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        if (query.isBlank() || !Geocoder.isPresent()) return@withContext null
        return@withContext try {
            val geocoder = Geocoder(context, Locale.forLanguageTag("es-MX"))
            @Suppress("DEPRECATION")
            val results = geocoder.getFromLocationName(query, 1).orEmpty()
            val first = results.firstOrNull() ?: return@withContext null
            first.latitude to first.longitude
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val ZONE_PREFIX = "simshift_zone_"
        private const val GEOFENCE_REQ_CODE = 5101

        fun requestIdForZone(zoneId: String): String = "$ZONE_PREFIX$zoneId"

        fun zoneIdFromRequestId(requestId: String?): String? {
            if (requestId.isNullOrBlank()) return null
            return if (requestId.startsWith(ZONE_PREFIX)) {
                requestId.removePrefix(ZONE_PREFIX)
            } else {
                requestId
            }
        }
    }
}
