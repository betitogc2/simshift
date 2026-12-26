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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.runtime.Composable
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
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ZoneRulesTab(
    config: SimShiftConfig,
    runtime: LiveRuntimeState,
    isCapturingLocation: Boolean,
    onCaptureCurrentLocation: () -> Unit,
    onUpdateConfig: ((SimShiftConfig) -> SimShiftConfig) -> Unit,
    onScanWifi: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    var coordInput by remember(config.workZone.latitude, config.workZone.longitude) {
        mutableStateOf(
            if (config.workZone.hasCoordinates) {
                String.format(
                    Locale.US,
                    "%.6f, %.6f",
                    config.workZone.latitude,
                    config.workZone.longitude
                )
            } else {
                ""
            }
        )
    }
    var zoneNameInput by remember(config.workZone.name) { mutableStateOf(config.workZone.name) }
    var wifiInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Work Geofence Card
        item {
            SectionCard(
                title = "Zona de trabajo (Geocerca GPS)",
                subtitle = "Al entrar se activa tu SIM física; al salir regresa a tu eSIM personal.",
                icon = Icons.Rounded.LocationOn
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Activar geocerca GPS", style = MaterialTheme.typography.titleSmall)
                    Switch(
                        checked = config.workZone.geofenceEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateConfig {
                                it.copy(workZone = it.workZone.copy(geofenceEnabled = enabled))
                            }
                        }
                    )
                }

                OutlinedTextField(
                    value = zoneNameInput,
                    onValueChange = { value ->
                        zoneNameInput = value
                        onUpdateConfig {
                            it.copy(workZone = it.workZone.copy(name = value.ifBlank { "Trabajo" }))
                        }
                    },
                    label = { Text("Nombre del lugar") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = onCaptureCurrentLocation,
                    enabled = !isCapturingLocation,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isCapturingLocation) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Obteniendo ubicación GPS…")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Usar mi ubicación actual como Trabajo")
                    }
                }

                if (config.workZone.addressLabel.isNotBlank()) {
                    Text(
                        text = "Ubicación guardada: ${config.workZone.addressLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = coordInput,
                        onValueChange = { coordInput = it },
                        label = { Text("Coordenadas o enlace de Google Maps") },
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
                                onUpdateConfig {
                                    it.copy(
                                        workZone = it.workZone.copy(
                                            latitude = parsed.first,
                                            longitude = parsed.second,
                                            geofenceEnabled = true
                                        )
                                    )
                                }
                                onShowMessage("Coordenadas guardadas y geocerca actualizada.")
                            }
                        }
                    ) {
                        Text("Fijar")
                    }
                }

                // Radius Slider
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Radio de la zona", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${config.workZone.radiusMeters.roundToInt()} m",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = config.workZone.radiusMeters,
                        onValueChange = { r ->
                            val snapped = (r / 20f).roundToInt() * 20f
                            onUpdateConfig {
                                it.copy(workZone = it.workZone.copy(radiusMeters = snapped.coerceIn(80f, 1500f)))
                            }
                        },
                        valueRange = 80f..1500f
                    )
                    Text(
                        text = "Recomendado: 160–250 m en edificios con techo metálico o concreto.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Anti-bounce exit debounce
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Anti-rebote al salir del trabajo", style = MaterialTheme.typography.titleSmall)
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
                        text = "Evita que saltos momentáneos del GPS en interiores te cambien a la eSIM personal.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 2. Work Wi-Fi Detection Card
        item {
            SectionCard(
                title = "Wi-Fi del trabajo (Opcional)",
                subtitle = "Detecta redes Wi-Fi de tu oficina para reforzar la precisión en interiores.",
                icon = Icons.Rounded.Wifi
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Usar Wi-Fi como disparador", style = MaterialTheme.typography.titleSmall)
                    Switch(
                        checked = config.workZone.wifiTriggerEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateConfig {
                                it.copy(workZone = it.workZone.copy(wifiTriggerEnabled = enabled))
                            }
                        }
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
                            text = "Ideal si NO te conectas al Wi-Fi de la oficina y navegas con datos de la SIM física.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.workZone.wifiMatchNearby,
                        onCheckedChange = { nearby ->
                            onUpdateConfig {
                                it.copy(workZone = it.workZone.copy(wifiMatchNearby = nearby))
                            }
                        }
                    )
                }

                // Current connected Wi-Fi quick add
                val connectedSsid = runtime.lastWifi.connectedSsid
                if (!connectedSsid.isNullOrBlank() &&
                    config.workZone.workWifiSsids.none { it.equals(connectedSsid, ignoreCase = true) }
                ) {
                    OutlinedButton(
                        onClick = {
                            onUpdateConfig {
                                it.copy(
                                    workZone = it.workZone.copy(
                                        wifiTriggerEnabled = true,
                                        workWifiSsids = (it.workZone.workWifiSsids + connectedSsid).distinct()
                                    )
                                )
                            }
                            onShowMessage("Wi-Fi \"$connectedSsid\" agregado.")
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
                                onUpdateConfig {
                                    it.copy(
                                        workZone = it.workZone.copy(
                                            wifiTriggerEnabled = true,
                                            workWifiSsids = (it.workZone.workWifiSsids + clean).distinct()
                                        )
                                    )
                                }
                                wifiInput = ""
                            }
                        }
                    ) {
                        Text("Agregar")
                    }
                }

                // Configured SSIDs chips
                if (config.workZone.workWifiSsids.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        config.workZone.workWifiSsids.forEach { ssid ->
                            InputChip(
                                selected = true,
                                onClick = {
                                    onUpdateConfig {
                                        it.copy(
                                            workZone = it.workZone.copy(
                                                workWifiSsids = it.workZone.workWifiSsids.filterNot { s -> s == ssid }
                                            )
                                        )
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

                // Nearby Wi-Fi picker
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
                    OutlinedButton(onClick = onScanWifi) {
                        Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Escanear")
                    }
                }

                val availableNearby = runtime.lastWifi.nearbySsids
                    .filter { candidate ->
                        config.workZone.workWifiSsids.none { it.equals(candidate, ignoreCase = true) }
                    }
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
                                    onUpdateConfig {
                                        it.copy(
                                            workZone = it.workZone.copy(
                                                wifiTriggerEnabled = true,
                                                workWifiSsids = (it.workZone.workWifiSsids + ssid).distinct()
                                            )
                                        )
                                    }
                                    onShowMessage("Red \"$ssid\" añadida a Trabajo.")
                                },
                                label = { Text("+ $ssid", style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }
            }
        }

        // 3. Optional Schedule Card
        item {
            SectionCard(
                title = "Horario laboral (Opcional)",
                subtitle = "Combina tu ubicación con tus días y horas de trabajo.",
                icon = Icons.Rounded.Schedule
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Activar horario laboral", style = MaterialTheme.typography.titleSmall)
                    Switch(
                        checked = config.schedule.enabled,
                        onCheckedChange = { enabled ->
                            onUpdateConfig { it.copy(schedule = it.schedule.copy(enabled = enabled)) }
                        }
                    )
                }

                if (config.schedule.enabled) {
                    val dayLabels = listOf(1 to "L", 2 to "M", 3 to "X", 4 to "J", 5 to "V", 6 to "S", 7 to "D")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        dayLabels.forEach { (isoDay, label) ->
                            val selected = isoDay in config.schedule.daysOfWeek
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onUpdateConfig {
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
                            minutes = config.schedule.startMinutes,
                            onChange = { next ->
                                onUpdateConfig { it.copy(schedule = it.schedule.copy(startMinutes = next)) }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        TimeStepperCard(
                            label = "Fin",
                            minutes = config.schedule.endMinutes,
                            onChange = { next ->
                                onUpdateConfig { it.copy(schedule = it.schedule.copy(endMinutes = next)) }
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
                                selected = config.schedule.behavior == behavior,
                                onClick = {
                                    onUpdateConfig {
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

        // 4. Switching Engine & Notifications Card
        item {
            SectionCard(
                title = "Motor de cambio y avisos",
                subtitle = "Elige cómo SimShift cambia la SIM de datos en tu Samsung.",
                icon = Icons.Rounded.Tune
            ) {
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
                    onClick = {
                        val next = (minutes - 30 + 24 * 60) % (24 * 60)
                        onChange(next)
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Text("−", style = MaterialTheme.typography.titleMedium)
                }
                IconButton(
                    onClick = {
                        val next = (minutes + 30) % (24 * 60)
                        onChange(next)
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Text("+", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}
