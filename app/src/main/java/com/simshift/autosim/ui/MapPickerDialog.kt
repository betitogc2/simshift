package com.simshift.autosim.ui

import android.graphics.Color as AndroidColor
import android.graphics.drawable.GradientDrawable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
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
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import java.io.File
import java.util.Locale

private val CartoVoyagerTiles: OnlineTileSourceBase = XYTileSource(
    "CartoVoyager",
    1,
    19,
    256,
    ".png",
    arrayOf(
        "https://a.basemaps.cartocdn.com/rastertiles/voyager/",
        "https://b.basemaps.cartocdn.com/rastertiles/voyager/",
        "https://c.basemaps.cartocdn.com/rastertiles/voyager/"
    ),
    "© OpenStreetMap • CARTO"
)

private val EsriSatelliteTiles: OnlineTileSourceBase = object : OnlineTileSourceBase(
    "EsriWorldImagery",
    1,
    18,
    256,
    ".jpg",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/")
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        val z = MapTileIndex.getZoom(pMapTileIndex)
        val x = MapTileIndex.getX(pMapTileIndex)
        val y = MapTileIndex.getY(pMapTileIndex)
        return "$baseUrl$z/$y/$x"
    }
}

/**
 * Native Android osmdroid MapView pin picker (zero WebView, zero external JS CDNs).
 * Supports tap-to-place pin, smooth pinch/pan, live geofence radius circle,
 * Street/Satellite toggle, Android Geocoder place search, and proper edge-to-edge bar padding.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Initialize osmdroid cache & custom User-Agent once so tile servers always accept requests
    remember {
        val osmdroidCfg = Configuration.getInstance()
        osmdroidCfg.userAgentValue = "SimShift/1.2.1 (Android; ${context.packageName})"
        val cacheBase = File(context.cacheDir, "osmdroid")
        cacheBase.mkdirs()
        osmdroidCfg.osmdroidBasePath = cacheBase
        osmdroidCfg.osmdroidTileCache = File(cacheBase, "tiles").apply { mkdirs() }
        true
    }

    var pickedLat by remember { mutableDoubleStateOf(initialLat ?: 19.4326) }
    var pickedLon by remember { mutableDoubleStateOf(initialLon ?: -99.1332) }
    var resolvedAddress by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var isLocating by remember { mutableStateOf(false) }
    var useSatellite by remember { mutableStateOf(false) }
    var searchFeedback by remember { mutableStateOf<String?>(null) }

    val mapView = remember {
        MapView(context).apply {
            setTileSource(CartoVoyagerTiles)
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            controller.setZoom(16.5)
            controller.setCenter(GeoPoint(pickedLat, pickedLon))
        }
    }

    val pinMarker = remember(mapView) {
        Marker(mapView).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            icon = buildPinDrawable(context.resources.displayMetrics.density)
            title = zoneName.ifBlank { "Lugar" }
        }
    }

    val radiusCircle = remember(mapView) {
        Polygon(mapView).apply {
            fillPaint.color = AndroidColor.argb(56, 14, 116, 144)
            outlinePaint.color = AndroidColor.rgb(14, 116, 144)
            outlinePaint.strokeWidth = 4f
        }
    }

    fun updatePinOnMap(lat: Double, lon: Double, animateToCenter: Boolean) {
        val point = GeoPoint(lat, lon)
        pinMarker.position = point
        radiusCircle.points = Polygon.pointsAsCircle(point, radiusMeters.toDouble())
        if (animateToCenter) {
            mapView.controller.animateTo(point)
            if (mapView.zoomLevelDouble < 15.5) {
                mapView.controller.setZoom(16.5)
            }
        }
        mapView.invalidate()
    }

    // Attach tap listener, circle, and marker once
    DisposableEffect(mapView) {
        val tapOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean {
                if (p != null) {
                    pickedLat = p.latitude
                    pickedLon = p.longitude
                    updatePinOnMap(p.latitude, p.longitude, animateToCenter = false)
                }
                return true
            }

            override fun longPressHelper(p: GeoPoint?): Boolean {
                if (p != null) {
                    pickedLat = p.latitude
                    pickedLon = p.longitude
                    updatePinOnMap(p.latitude, p.longitude, animateToCenter = true)
                }
                return true
            }
        })

        mapView.overlays.clear()
        mapView.overlays.add(tapOverlay)
        mapView.overlays.add(radiusCircle)
        mapView.overlays.add(pinMarker)
        updatePinOnMap(pickedLat, pickedLon, animateToCenter = false)
        mapView.onResume()

        onDispose {
            mapView.onPause()
            mapView.onDetach()
        }
    }

    LaunchedEffect(useSatellite) {
        mapView.setTileSource(if (useSatellite) EsriSatelliteTiles else CartoVoyagerTiles)
        mapView.invalidate()
    }

    // Auto-center on current GPS once if the zone had no coordinates yet
    LaunchedEffect(Unit) {
        if (initialLat == null || initialLon == null) {
            isLocating = true
            val gps = onFetchMyLocation()
            isLocating = false
            if (gps != null) {
                pickedLat = gps.first
                pickedLon = gps.second
                updatePinOnMap(gps.first, gps.second, animateToCenter = true)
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
                updatePinOnMap(found.first, found.second, animateToCenter = true)
            } else {
                searchFeedback = "No se encontró «$q». Intenta con calle, colonia o ciudad."
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    modifier = Modifier.statusBarsPadding(),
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
                                text = "Toca el mapa para mover el pin (radio ${radiusMeters.toInt()} m)",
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
                            .navigationBarsPadding()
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

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        factory = { mapView },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Street / Satellite toggle + GPS recenter FABs
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SmallFloatingActionButton(
                            onClick = { useSatellite = !useSatellite },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = if (useSatellite) "Vista calles" else "Vista satélite"
                            )
                        }

                        FloatingActionButton(
                            onClick = {
                                scope.launch {
                                    isLocating = true
                                    val gps = onFetchMyLocation()
                                    isLocating = false
                                    if (gps != null) {
                                        pickedLat = gps.first
                                        pickedLon = gps.second
                                        updatePinOnMap(gps.first, gps.second, animateToCenter = true)
                                    }
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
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
}

private fun buildPinDrawable(density: Float): GradientDrawable {
    val sizePx = (22f * density).toInt().coerceAtLeast(36)
    val strokePx = (3.5f * density).toInt().coerceAtLeast(5)
    return GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(AndroidColor.rgb(14, 116, 144))
        setStroke(strokePx, AndroidColor.WHITE)
        setSize(sizePx, sizePx)
    }
}
