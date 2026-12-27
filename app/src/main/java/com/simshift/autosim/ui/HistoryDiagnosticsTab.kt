package com.simshift.autosim.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.simshift.autosim.domain.LiveRuntimeState
import com.simshift.autosim.domain.SimShiftConfig
import com.simshift.autosim.domain.SwitchLogEntry
import com.simshift.autosim.domain.ZoneDecisionEngine
import com.simshift.autosim.ui.theme.AppTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryDiagnosticsTab(
    config: SimShiftConfig,
    runtime: LiveRuntimeState,
    history: List<SwitchLogEntry>,
    onEvaluateNow: () -> Unit,
    onOpenSimManager: () -> Unit,
    onClearHistory: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM, HH:mm:ss", Locale.forLanguageTag("es-MX")) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Live Diagnostics Card
        item {
            SectionCard(
                title = "Diagnóstico en vivo",
                subtitle = "Verifica tus SIMs, Shizuku, ubicación y el estado de cada zona.",
                icon = Icons.Rounded.BugReport
            ) {
                DiagnosticRow(
                    "SIM de datos activa",
                    labelForSubId(runtime, runtime.currentDefaultDataSubId)
                )
                DiagnosticRow(
                    "SIM fuera de zonas",
                    labelForSubId(runtime, config.defaultSimSubId)
                )
                DiagnosticRow(
                    "Shizuku",
                    runtime.health.shizukuStatus.label +
                        if (runtime.health.shizukuUid >= 0) " (UID ${runtime.health.shizukuUid})" else ""
                )
                DiagnosticRow(
                    "Monitoreo silencioso",
                    if (runtime.health.monitorServiceRunning) "Activo (sin notificación fija)" else "Inactivo"
                )
                val locText = runtime.lastLocation?.let { loc ->
                    String.format(Locale.US, "%.5f, %.5f (±%.0fm)", loc.latitude, loc.longitude, loc.accuracyMeters)
                } ?: "Sin lectura GPS aún"
                DiagnosticRow("Último GPS", locText)
                DiagnosticRow(
                    "Wi-Fi conectado",
                    runtime.lastWifi.connectedSsid ?: "Ninguno (usando datos móviles)"
                )

                val zoneDetails = runtime.lastEvaluation?.zoneDetails.orEmpty()
                if (zoneDetails.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Text(
                        text = "Estado por lugar",
                        style = MaterialTheme.typography.titleSmall
                    )
                    zoneDetails.forEach { d ->
                        val status = buildList {
                            add(if (d.isMatched) "ACTIVA" else "fuera")
                            d.distanceMeters?.let { add(ZoneDecisionEngine.formatDistance(it)) }
                            d.matchedWifiSsid?.let { add("Wi-Fi:$it") }
                            add("→ ${labelForSubId(runtime, d.targetSimSubId)}")
                        }.joinToString(" • ")
                        DiagnosticRow(d.zoneName, status)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onEvaluateNow,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Evaluar ahora")
                    }
                    OutlinedButton(
                        onClick = onOpenSimManager,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.SimCard, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Admin. SIM")
                    }
                }
            }
        }

        // 2. History Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Historial de cambios (${history.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                if (history.isNotEmpty()) {
                    TextButton(onClick = onClearHistory) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Limpiar")
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Sin cambios registrados todavía",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Aquí aparecerá cada cambio automático o manual entre tus líneas con zona, hora, motivo y motor usado.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(history, key = { it.id }) { entry ->
                HistoryEntryCard(entry = entry, formattedDate = dateFormat.format(Date(entry.timestampMs)))
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
private fun HistoryEntryCard(
    entry: SwitchLogEntry,
    formattedDate: String
) {
    val sem = AppTheme.semantic
    val badgeBg = if (entry.success) sem.successContainer else sem.warningContainer
    val badgeFg = if (entry.success) sem.onSuccessContainer else sem.onWarningContainer

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (entry.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = if (entry.success) sem.success else sem.warning,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = entry.toSimLabel,
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeBg
                ) {
                    Text(
                        text = entry.engineUsed,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeFg,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Text(
                text = "${entry.contextLabel} • ${entry.fromSimLabel} → ${entry.toSimLabel}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (entry.triggerSource.isNotBlank()) {
                Text(
                    text = entry.triggerSource,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (entry.detail.isNotBlank()) {
                Text(
                    text = entry.detail,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = formattedDate,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun labelForSubId(runtime: LiveRuntimeState, subId: Int): String {
    if (subId <= 0) return "Sin asignar"
    val found = runtime.activeSims.firstOrNull { it.subscriptionId == subId }
    return found?.shortTitle ?: "subId=$subId"
}
