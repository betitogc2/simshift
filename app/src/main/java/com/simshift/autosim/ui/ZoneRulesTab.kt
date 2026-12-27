package com.simshift.autosim.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLocationAlt
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.simshift.autosim.domain.CoordinateParser
import com.simshift.autosim.domain.LiveRuntimeState
import com.simshift.autosim.domain.ScheduleBehavior
import com.simshift.autosim.domain.SimShiftConfig
import com.simshift.autosim.domain.SwitchEnginePreference
import com.simshift.autosim.domain.ZoneDecisionEngine
import com.simshift.autosim.domain.ZoneRule
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ZoneRulesTab(
    config: SimShiftConfig,
    runtime: LiveRuntimeState,
    selectedZoneId: String?,
    onSelectZoneId: (String) -> Unit,
    capturingZoneId: String?,
    onCaptureLocationForZone: (String) -> Unit,
    onOpenMapPickerForZone: (ZoneRule) -> Unit,
    onOpenGoogleMapsForZone: (ZoneRule) -> Unit,
    onUpdateConfig: ((SimShiftConfig) -> SimShiftConfig) -> Unit,
    onScanWifi: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val activeZone = config.zones.firstOrNull { it.id == selectedZoneId } ?: config.zones.firstOrNull()
    LaunchedEffect(config.zones, selectedZoneId) {
        if (activeZone != null && activeZone.id != selectedZoneId) {
            onSelectZoneId(activeZone.id)
        }
    }

    fun updateZone(zoneId: String, transform: (ZoneRule) -> ZoneRule) {
        onUpdateConfig { cfg ->
            cfg.copy(zones = cfg.zones.map { if (it.id == zoneId) transform(it) else it })
        }
    }

    fun addNewZone() {
        val defaultPhysical = runtime.activeSims.firstOrNull { !it.isEmbedded }?.subscriptionId
            ?: runtime.activeSims.firstOrNull()?.subscriptionId
            ?: -1
        val nextNum = config.zones.size + 1
        val newZone = ZoneRule(
            id = UUID.randomUUID().toString(),
            name = "Lugar $nextNum",
            enabled = true,
            targetSimSubId = defaultPhysical,
            radiusMeters = 200f,
            geofenceEnabled = true
        )
        onUpdateConfig { cfg -> cfg.copy(zones = cfg.zones + newZone) }
        onSelectZoneId(newZone.id)
        onShowMessage("Nuevo lugar «${newZone.name}» creado. Configura su SIM y ubicación.")
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Multi-zone selector header + "+ Agregar lugar"
        item {
            SectionCard(
                title = "Lugares configurados (${config.zones.size})",
                subtitle = "Cada lugar tiene su propia SIM de datos, geocerca GPS, Wi-Fi y horario. Si dos se traslapan, gana el primero de la lista.",
                icon = Icons.Rounded.AddLocationAlt
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(config.zones, key = { it.id }) { zone ->
                        val isSelected = zone.id == activeZone?.id
                        val targetSim = runtime.activeSims.firstOrNull { it.subscriptionId == zone.targetSimSubId }
                        val simTag = targetSim?.typeLabel ?: "Sin SIM"
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectZoneId(zone.id) },
                            label = {
                                Text(
                                    text = "${zone.name.ifBlank { "Lugar" }} • $simTag" +
                                        if (!zone.enabled) " (off)" else ""
                                )
                            }
                        )
                    }
                }

                OutlinedButton(
                    onClick = { addNewZone() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Agregar otro lugar")
                }
            }
        }

        // 2. Selected Zone Full Rule Editor
        if (activeZone != null) {
            item(key = "editor_${activeZone.id}") {
                val zoneIdx = config.zones.indexOfFirst { it.id == activeZone.id }
                ZoneEditorSection(
                    zone = activeZone,
                    zoneIndex = zoneIdx,
                    totalZones = config.zones.size,
                    runtime = runtime,
                    isCapturingLocation = capturingZoneId == activeZone.id,
                    onUpdateZone = { transform -> updateZone(activeZone.id, transform) },
                    onMoveUp = {
                        if (zoneIdx > 0) {
                            onUpdateConfig { cfg ->
                                val mutable = cfg.zones.toMutableList()
                                val item = mutable.removeAt(zoneIdx)
                                mutable.add(zoneIdx - 1, item)
                                cfg.copy(zones = mutable)
                            }
                        }
                    },
                    onMoveDown = {
                        if (zoneIdx in 0 until config.zones.lastIndex) {
                            onUpdateConfig { cfg ->
                                val mutable = cfg.zones.toMutableList()
                                val item = mutable.removeAt(zoneIdx)
                                mutable.add(zoneIdx + 1, item)
                                cfg.copy(zones = mutable)
                            }
                        }
                    },
                    onDeleteZone = {
                        if (config.zones.size > 1) {
                            val remaining = config.zones.filterNot { it.id == activeZone.id }
                            onUpdateConfig { cfg -> cfg.copy(zones = remaining) }
                            remaining.firstOrNull()?.let { onSelectZoneId(it.id) }
                            onShowMessage("Lugar «${activeZone.name}» eliminado.")
                        } else {
                            onShowMessage("Debe existir al menos un lugar (puedes pausarlo con su interruptor).")
                        }
                    },
                    onCaptureCurrentLocation = { onCaptureLocationForZone(activeZone.id) },
                    onOpenMapPicker = { onOpenMapPickerForZone(activeZone) },
                    onOpenGoogleMaps = { onOpenGoogleMapsForZone(activeZone) },
                    onScanWifi = onScanWifi,
                    onShowMessage = onShowMessage
                )
            }
        }

        // 3. Global Anti-bounce, Switch Engine & Notifications
        item {
            SectionCard(
                title = "Anti-rebote y motor de cambio",
                subtitle = "Ajustes globales compartidos por todos tus lugares.",
                icon = Icons.Rounded.Tune
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Anti-rebote al entrar", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${config.enterDebounceSeconds} s",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = config.enterDebounceSeconds.toFloat(),
                        onValueChange = { v ->
                            val snapped = (v / 15f).roundToInt() * 15
                            onUpdateConfig { it.copy(enterDebounceSeconds = snapped.coerceIn(0, 180)) }
                        },
                        valueRange = 0f..180f
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Anti-rebote al salir de zonas", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${config.exitDebounceSeconds} s",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = config.exitDebounceSeconds.toFloat(),
                        onValueChange = { v ->
                            val snapped = (v / 15f).roundToInt() * 15
                            onUpdateConfig { it.copy(exitDebounceSeconds = snapped.coerceIn(0, 300)) }
                        },
                        valueRange = 0f..300f
                    )
                    Text(
                        text = "Evita cambios falsos si el GPS rebota un momento dentro de edificios.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SwitchEnginePreference.entries.forEach { pref ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = config.enginePreference == pref,
                            onClick = { onUpdateConfig { it.copy(enginePreference = pref) } }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pref.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                pref.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Rounded.NotificationsActive,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Notificar cada cambio de SIM", style = MaterialTheme.typography.bodyMedium)
                    }
                    Switch(
                        checked = config.notifyOnSwitch,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(notifyOnSwitch = v) } }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Avisar si Shizuku se detiene al reiniciar",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Switch(
                        checked = config.notifyIfShizukuStopped,
                        onCheckedChange = { v -> onUpdateConfig { it.copy(notifyIfShizukuStopped = v) } }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ZoneEditorSection(
    zone: ZoneRule,
    zoneIndex: Int,
    totalZones: Int,
    runtime: LiveRuntimeState,
    isCapturingLocation: Boolean,
    onUpdateZone: ((ZoneRule) -> ZoneRule) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDeleteZone: () -> Unit,
    onCaptureCurrentLocation: () -> Unit,
    onOpenMapPicker: () -> Unit,
    onOpenGoogleMaps: () -> Unit,
    onScanWifi: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    var zoneNameInput by remember(zone.id, zone.name) { mutableStateOf(zone.name) }
    var coordInput by remember(zone.id, zone.latitude, zone.longitude) {
        mutableStateOf(
            if (zone.hasCoordinates) {
                String.format(Locale.US, "%.6f, %.6f", zone.latitude, zone.longitude)
            } else {
                ""
            }
        )
    }
    var showManualCoords by remember(zone.id) { mutableStateOf(false) }
    var wifiInput by remember(zone.id) { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Card A: Name, Status, Priority & Target SIM for this area
        SectionCard(
            title = "Regla del área: ${zone.name.ifBlank { "Sin nombre" }}",
            subtitle = "Prioridad #${zoneIndex + 1} • Define qué SIM de datos se activa al entrar aquí.",
            icon = Icons.Rounded.SimCard
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Regla activa", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (totalZones > 1) {
                        IconButton(onClick = onMoveUp, enabled = zoneIndex > 0) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Subir prioridad")
                        }
                        IconButton(onClick = onMoveDown, enabled = zoneIndex < totalZones - 1) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Bajar prioridad")
                        }
                        IconButton(onClick = onDeleteZone) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Eliminar lugar",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Switch(
                        checked = zone.enabled,
                        onCheckedChange = { enabled -> onUpdateZone { it.copy(enabled = enabled) } }
                    )
                }
            }

            OutlinedTextField(
                value = zoneNameInput,
                onValueChange = { value ->
                    zoneNameInput = value
                    onUpdateZone { it.copy(name = value.ifBlank { "Lugar" }) }
                },
                label = { Text("Nombre del lugar (ej. Trabajo, Oficina 2, Casa)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "SIM de datos al estar en este lugar:",
                style = MaterialTheme.typography.titleSmall
            )
            if (runtime.activeSims.isEmpty()) {
                Text(
                    text = "Concede permiso de Teléfono en Inicio para elegir entre tus SIMs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    runtime.activeSims.forEach { sim ->
                        FilterChip(
                            selected = zone.targetSimSubId == sim.subscriptionId,
                            onClick = {
                                onUpdateZone { it.copy(targetSimSubId = sim.subscriptionId) }
                            },
                            label = { Text(sim.shortTitle) }
                        )
                    }
                }
            }
        }

        // Card B: Visual Map & GPS Geofence for this area
        SectionCard(
            title = "Ubicación de ${zone.name.ifBlank { "este lugar" }}",
            subtitle = "Elige el punto directo en el mapa, usa tu GPS actual o comparte un pin desde Google Maps.",
            icon = Icons.Rounded.LocationOn
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Activar geocerca GPS", style = MaterialTheme.typography.titleSmall)
                Switch(
                    checked = zone.geofenceEnabled,
                    onCheckedChange = { enabled -> onUpdateZone { it.copy(geofenceEnabled = enabled) } }
                )
            }

            // Primary action: Interactive Map Picker (zero manual coordinates!)
            Button(
                onClick = onOpenMapPicker,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Elegir punto en el mapa")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCaptureCurrentLocation,
                    enabled = !isCapturingLocation,
                    modifier = Modifier.weight(1f)
                ) {
                    if (isCapturingLocation) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("GPS…", maxLines = 1)
                    } else {
                        Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Mi ubicación", maxLines = 1)
                    }
                }
                OutlinedButton(
                    onClick = onOpenGoogleMaps,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Abrir Google Maps", maxLines = 1)
                }
            }

            Text(
                text = "Tip: en Google Maps puedes dejar presionado cualquier punto y tocar «Compartir → SimShift».",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (zone.hasCoordinates) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = zone.addressLabel.ifBlank { "Punto guardado en el mapa" },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = String.format(
                                Locale.US,
                                "%.5f, %.5f • Radio %d m",
                                zone.latitude,
                                zone.longitude,
                                zone.radiusMeters.roundToInt()
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            TextButton(
                onClick = { showManualCoords = !showManualCoords }
            ) {
                Text(if (showManualCoords) "Ocultar coordenadas manuales" else "Pegar coordenadas o enlace manualmente")
            }

            if (showManualCoords) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = coordInput,
                        onValueChange = { coordInput = it },
                        label = { Text("Coordenadas o enlace Google Maps") },
                        placeholder = { Text("19.3542, -99.2118") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            val parsed = CoordinateParser.parse(coordInput)
                            if (parsed == null) {
                                onShowMessage("Formato inválido. Pega lat, lon o un enlace de Google Maps.")
                            } else {
                                onUpdateZone {
                                    it.copy(
                                        latitude = parsed.first,
                                        longitude = parsed.second,
                                        geofenceEnabled = true
                                    )
                                }
                                onShowMessage("Coordenadas guardadas para «${zone.name}».")
                            }
                        }
                    ) {
                        Text("Fijar")
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Radio de esta zona", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${zone.radiusMeters.roundToInt()} m",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = zone.radiusMeters,
                    onValueChange = { r ->
                        val snapped = (r / 20f).roundToInt() * 20f
                        onUpdateZone { it.copy(radiusMeters = snapped.coerceIn(80f, 1500f)) }
                    },
                    valueRange = 80f..1500f
                )
            }
        }

        // Card C: Wi-Fi triggers for this area
        SectionCard(
            title = "Wi-Fi de ${zone.name.ifBlank { "este lugar" }} (Opcional)",
            subtitle = "Refuerza la detección de esta área en interiores.",
            icon = Icons.Rounded.Wifi
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Usar Wi-Fi para este lugar", style = MaterialTheme.typography.titleSmall)
                Switch(
                    checked = zone.wifiTriggerEnabled,
                    onCheckedChange = { enabled -> onUpdateZone { it.copy(wifiTriggerEnabled = enabled) } }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text("Detectar solo por cercanía", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Detecta la red sin tener que conectarte al Wi-Fi.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = zone.wifiMatchNearby,
                    onCheckedChange = { nearby -> onUpdateZone { it.copy(wifiMatchNearby = nearby) } }
                )
            }

            val connectedSsid = runtime.lastWifi.connectedSsid
            if (!connectedSsid.isNullOrBlank() &&
                zone.wifiSsids.none { it.equals(connectedSsid, ignoreCase = true) }
            ) {
                OutlinedButton(
                    onClick = {
                        onUpdateZone {
                            it.copy(
                                wifiTriggerEnabled = true,
                                wifiSsids = (it.wifiSsids + connectedSsid).distinct()
                            )
                        }
                        onShowMessage("Wi-Fi \"$connectedSsid\" agregado a «${zone.name}».")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Agregar Wi-Fi actual: $connectedSsid")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = wifiInput,
                    onValueChange = { wifiInput = it },
                    label = { Text("Nombre de red Wi-Fi (SSID)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        val clean = ZoneDecisionEngine.normalizeSsid(wifiInput)
                        if (clean.isNotEmpty()) {
                            onUpdateZone {
                                it.copy(
                                    wifiTriggerEnabled = true,
                                    wifiSsids = (it.wifiSsids + clean).distinct()
                                )
                            }
                            wifiInput = ""
                        }
                    }
                ) {
                    Text("Agregar")
                }
            }

            if (zone.wifiSsids.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    zone.wifiSsids.forEach { ssid ->
                        InputChip(
                            selected = true,
                            onClick = {
                                onUpdateZone {
                                    it.copy(wifiSsids = it.wifiSsids.filterNot { s -> s == ssid })
                                }
                            },
                            label = { Text(ssid) },
                            trailingIcon = {
                                Icon(Icons.Rounded.Close, contentDescription = "Quitar", modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Redes cercanas (${runtime.lastWifi.nearbySsids.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onScanWifi) {
                    Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Escanear")
                }
            }

            val availableNearby = runtime.lastWifi.nearbySsids
                .filter { candidate -> zone.wifiSsids.none { it.equals(candidate, ignoreCase = true) } }
                .take(8)
            if (availableNearby.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    availableNearby.forEach { ssid ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                onUpdateZone {
                                    it.copy(
                                        wifiTriggerEnabled = true,
                                        wifiSsids = (it.wifiSsids + ssid).distinct()
                                    )
                                }
                                onShowMessage("Red \"$ssid\" añadida a «${zone.name}».")
                            },
                            label = { Text("+ $ssid", style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
            }
        }

        // Card D: Schedule for this area
        SectionCard(
            title = "Horario de ${zone.name.ifBlank { "este lugar" }} (Opcional)",
            subtitle = "Define días y horas en los que aplica esta regla específica.",
            icon = Icons.Rounded.Schedule
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Activar horario en esta área", style = MaterialTheme.typography.titleSmall)
                Switch(
                    checked = zone.schedule.enabled,
                    onCheckedChange = { enabled ->
                        onUpdateZone { it.copy(schedule = it.schedule.copy(enabled = enabled)) }
                    }
                )
            }

            if (zone.schedule.enabled) {
                val dayLabels = listOf(1 to "L", 2 to "M", 3 to "X", 4 to "J", 5 to "V", 6 to "S", 7 to "D")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    dayLabels.forEach { (isoDay, label) ->
                        val selected = isoDay in zone.schedule.daysOfWeek
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onUpdateZone {
                                    val next = if (selected) {
                                        it.schedule.daysOfWeek - isoDay
                                    } else {
                                        it.schedule.daysOfWeek + isoDay
                                    }
                                    it.copy(schedule = it.schedule.copy(daysOfWeek = next))
                                }
                            },
                            label = { Text(label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TimeStepperCard(
                        label = "Inicio",
                        minutes = zone.schedule.startMinutes,
                        onChange = { next ->
                            onUpdateZone { it.copy(schedule = it.schedule.copy(startMinutes = next)) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TimeStepperCard(
                        label = "Fin",
                        minutes = zone.schedule.endMinutes,
                        onChange = { next ->
                            onUpdateZone { it.copy(schedule = it.schedule.copy(endMinutes = next)) }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                ScheduleBehavior.entries.forEach { behavior ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = zone.schedule.behavior == behavior,
                            onClick = {
                                onUpdateZone {
                                    it.copy(schedule = it.schedule.copy(behavior = behavior))
                                }
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(behavior.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                behavior.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeStepperCard(
    label: String,
    minutes: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val hh = (minutes / 60).coerceIn(0, 23)
    val mm = (minutes % 60).coerceIn(0, 59)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = String.format(Locale.US, "%02d:%02d", hh, mm),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = { onChange((minutes - 30 + 24 * 60) % (24 * 60)) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Text("−", style = MaterialTheme.typography.titleMedium)
                }
                IconButton(
                    onClick = { onChange((minutes + 30) % (24 * 60)) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Text("+", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
