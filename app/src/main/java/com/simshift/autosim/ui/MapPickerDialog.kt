package com.simshift.autosim.ui

import android.annotation.SuppressLint
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Interactive full-screen OpenStreetMap / Leaflet pin picker showing the live geofence radius circle,
 * place search bar (Android Geocoder), and current GPS jump button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MapPickerDialog(
    zoneName: String,
    initialLat: Double?,
    initialLon: Double?,
    radiusMeters: Float,
    onSearchPlace: suspend (String) -> Pair<Double, Double>?,
    onReverseGeocode: suspend (Double, Double) -> String,
    onFetchMyLocation: suspend () -> Pair<Double, Double>?,
    onConfirm: (lat: Double, lon: Double, addressLabel: String) -> Unit,
    onDismiss: () -> Unit
) {
    // Default to Mexico City if no initial coordinates exist yet
    var pickedLat by remember { mutableDoubleStateOf(initialLat ?: 19.4326) }
    var pickedLon by remember { mutableDoubleStateOf(initialLon ?: -99.1332) }
    var resolvedAddress by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var isLocating by remember { mutableStateOf(false) }
    var searchFeedback by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val scope = rememberCoroutineScope()

    // If zone had no coordinates yet, auto-center on user's current GPS once
    LaunchedEffect(Unit) {
        if (initialLat == null || initialLon == null) {
            isLocating = true
            val gps = onFetchMyLocation()
            isLocating = false
            if (gps != null) {
                pickedLat = gps.first
                pickedLon = gps.second
                webViewRef?.evaluateJavascript(
                    "window.movePin && window.movePin(${gps.first}, ${gps.second}, true);",
                    null
                )
            }
        }
    }

    LaunchedEffect(pickedLat, pickedLon) {
        resolvedAddress = onReverseGeocode(pickedLat, pickedLon)
    }

    fun runSearch() {
        val q = searchQuery.trim()
        if (q.isEmpty()) return
        scope.launch {
            isSearching = true
            searchFeedback = null
            val found = onSearchPlace(q)
            isSearching = false
            if (found != null) {
                pickedLat = found.first
                pickedLon = found.second
                webViewRef?.evaluateJavascript(
                    "window.movePin && window.movePin(${found.first}, ${found.second}, true);",
                    null
                )
            } else {
                searchFeedback = "No se encontró «$q». Intenta con calle, colonia o ciudad."
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = "Elegir punto: ${zoneName.ifBlank { "Lugar" }}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Toca el mapa o arrastra el pin (radio ${radiusMeters.toInt()} m)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = resolvedAddress.ifBlank {
                                String.format(Locale.US, "%.5f, %.5f", pickedLat, pickedLon)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "Lat %.5f • Lon %.5f • Radio %d m",
                                pickedLat,
                                pickedLon,
                                radiusMeters.toInt()
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { onConfirm(pickedLat, pickedLon, resolvedAddress) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Guardar esta ubicación")
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Search bar
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Buscar lugar o dirección (ej. Televisa San Ángel)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                            trailingIcon = {
                                if (isSearching) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    IconButton(onClick = { runSearch() }) {
                                        Icon(Icons.Rounded.Search, contentDescription = "Buscar")
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (searchFeedback != null) {
                            Text(
                                text = searchFeedback!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                // Interactive Leaflet / OpenStreetMap WebView
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.builtInZoomControls = false
                                webChromeClient = WebChromeClient()
                                webViewClient = WebViewClient()
                                addJavascriptInterface(
                                    object {
                                        @JavascriptInterface
                                        fun onPointPicked(lat: Double, lon: Double) {
                                            post {
                                                pickedLat = lat
                                                pickedLon = lon
                                            }
                                        }
                                    },
                                    "SimShiftBridge"
                                )
                                loadDataWithBaseURL(
                                    "https://simshift.local/",
                                    buildLeafletHtml(pickedLat, pickedLon, radiusMeters.toDouble()),
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                                webViewRef = this
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    FloatingActionButton(
                        onClick = {
                            scope.launch {
                                isLocating = true
                                val gps = onFetchMyLocation()
                                isLocating = false
                                if (gps != null) {
                                    pickedLat = gps.first
                                    pickedLon = gps.second
                                    webViewRef?.evaluateJavascript(
                                        "window.movePin && window.movePin(${gps.first}, ${gps.second}, true);",
                                        null
                                    )
                                }
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp)
                    ) {
                        if (isLocating) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.MyLocation, contentDescription = "Mi ubicación")
                        }
                    }
                }
            }
        }
    }
}

private fun buildLeafletHtml(lat: Double, lon: Double, radiusMeters: Double): String = """
<!DOCTYPE html>
<html>
<head>
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
  <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
  <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
  <style>
    html, body, #map { height: 100%; width: 100%; margin: 0; padding: 0; background: #171b22; }
  </style>
</head>
<body>
  <div id="map"></div>
  <script>
    var map = L.map('map', { zoomControl: true }).setView([$lat, $lon], 16);
    L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
      maxZoom: 19,
      attribution: '&copy; OpenStreetMap'
    }).addTo(map);

    var marker = L.marker([$lat, $lon], { draggable: true }).addTo(map);
    var circle = L.circle([$lat, $lon], {
      radius: $radiusMeters,
      color: '#0E7490',
      fillColor: '#38BDF8',
      fillOpacity: 0.22,
      weight: 2
    }).addTo(map);

    function notify(ll) {
      marker.setLatLng(ll);
      circle.setLatLng(ll);
      if (window.SimShiftBridge) {
        window.SimShiftBridge.onPointPicked(ll.lat, ll.lng);
      }
    }

    map.on('click', function(e) { notify(e.latlng); });
    marker.on('dragend', function() { notify(marker.getLatLng()); });

    window.movePin = function(newLat, newLon, pan) {
      var ll = L.latLng(newLat, newLon);
      marker.setLatLng(ll);
      circle.setLatLng(ll);
      if (pan) map.setView(ll, Math.max(map.getZoom(), 16));
    };
  </script>
</body>
</html>
""".trimIndent()
