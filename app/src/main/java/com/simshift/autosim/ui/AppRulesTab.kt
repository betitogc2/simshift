package com.simshift.autosim.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.simshift.autosim.appmonitor.InstalledAppInfo
import com.simshift.autosim.domain.AppRule
import com.simshift.autosim.domain.LiveRuntimeState
import com.simshift.autosim.domain.ShizukuStatus
import com.simshift.autosim.domain.SimShiftConfig
import com.simshift.autosim.ui.theme.AppTheme
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppRulesTab(
    config: SimShiftConfig,
    runtime: LiveRuntimeState,
    onUpdateConfig: ((SimShiftConfig) -> SimShiftConfig) -> Unit,
    onGrantUsageStatsViaShizuku: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenAppMonitorChannelSettings: () -> Unit,
    onLoadInstalledApps: suspend () -> List<InstalledAppInfo>,
    onShowMessage: (String) -> Unit
) {
    val sem = AppTheme.semantic
    var showAppPicker by remember { mutableStateOf(false) }

    val activeRulesCount = config.appRules.count { it.enabled }
    val hasUsagePerm = runtime.health.hasUsageStatsPermission
    val shizukuReady = runtime.health.shizukuStatus == ShizukuStatus.READY

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Header & Master toggle for App Rules
        item {
            SectionCard(
                title = "Cambio por aplicación",
                subtitle = "Cambia automáticamente la SIM de datos al abrir apps específicas (ej. Microsoft Teams → SIM 1 con plan gratuito). Tiene prioridad sobre ubicación.",
                icon = Icons.Rounded.Apps
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (config.appRulesEnabled) "Reglas por app activas" else "Reglas por app pausadas",
                            style = MaterialTheme.typography.titleSmall
                        )
                        val stateHint = when {
                            !config.masterEnabled -> "SimShift está desactivado globalmente."
                            !config.appRulesEnabled -> "Activa este interruptor para vigilar apps."
                            activeRulesCount == 0 -> "Agrega al menos una app abajo."
                            !hasUsagePerm -> "Falta conceder «Acceso de uso»."
                            runtime.activeApp.isInForegroundNow && !runtime.activeApp.activeAppLabel.isNullOrBlank() ->
                                "Activa ahora: ${runtime.activeApp.activeAppLabel}"
                            else -> "Vigilando $activeRulesCount app(s) con pantalla encendida."
                        }
                        Text(
                            text = stateHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.appRulesEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateConfig { it.copy(appRulesEnabled = enabled) }
                            onShowMessage(
                                if (enabled) "Reglas por aplicación activadas."
                                else "Reglas por aplicación pausadas."
                            )
                        }
                    )
                }
            }
        }

        // 2. Permission card if Usage Access is missing
        if (!hasUsagePerm) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = sem.warningContainer,
                    border = BorderStroke(1.dp, sem.warning.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = sem.warning,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Permiso «Acceso de uso» requerido",
                                style = MaterialTheme.typography.titleSmall,
                                color = sem.onWarningContainer
                            )
                        }
                        Text(
                            text = "SimShift usa Acceso de uso (sin Accesibilidad, 100 % compatible con Play Protect) para saber cuándo abres una app de tu lista.",
                            style = MaterialTheme.typography.bodySmall,
                            color = sem.onWarningContainer
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (shizukuReady) {
                                Button(
                                    onClick = onGrantUsageStatsViaShizuku,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Autorizar vía Shizuku", maxLines = 1)
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenUsageAccessSettings,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Abrir Ajustes", maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        // 3. Configured App Rules List
        item {
            SectionCard(
                title = "Aplicaciones configuradas",
                subtitle = "Elige qué línea de datos usar al abrir cada app. Al salir, regresará a tu SIM por ubicación o por defecto.",
                icon = Icons.Rounded.Apps
            ) {
                if (config.appRules.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Aún no tienes apps agregadas",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Ejemplo: agrega Microsoft Teams y asígnale AT&T (SIM física) para aprovechar su plan incluido; al salir volverá a tu eSIM.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    config.appRules.forEach { rule ->
                        val isActiveNow = runtime.lastEvaluation?.isAppRuleMatch == true &&
                            runtime.lastEvaluation.matchedAppPackage.equals(rule.packageName, ignoreCase = true)

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isActiveNow) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isActiveNow) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = rule.appLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = rule.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(
                                            checked = rule.enabled,
                                            onCheckedChange = { enabled ->
                                                onUpdateConfig { cfg ->
                                                    cfg.copy(
                                                        appRules = cfg.appRules.map {
                                                            if (it.id == rule.id) it.copy(enabled = enabled) else it
                                                        }
                                                    )
                                                }
                                            }
                                        )
                                        IconButton(
                                            onClick = {
                                                onUpdateConfig { cfg ->
                                                    cfg.copy(appRules = cfg.appRules.filterNot { it.id == rule.id })
                                                }
                                                onShowMessage("Regla de «${rule.appLabel}» eliminada.")
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Eliminar app",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                if (runtime.activeSims.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        runtime.activeSims.forEach { sim ->
                                            FilterChip(
                                                selected = rule.targetSimSubId == sim.subscriptionId,
                                                onClick = {
                                                    onUpdateConfig { cfg ->
                                                        cfg.copy(
                                                            appRules = cfg.appRules.map {
                                                                if (it.id == rule.id) {
                                                                    it.copy(targetSimSubId = sim.subscriptionId)
                                                                } else {
                                                                    it
                                                                }
                                                            }
                                                        )
                                                    }
                                                },
                                                label = { Text(sim.shortTitle) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = { showAppPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Agregar aplicación")
                }
            }
        }

        // 4. Call protection & Exit hold cooldown + Silent monitor channel option
        item {
            SectionCard(
                title = "Protección de llamadas y margen al salir",
                subtitle = "Evita cortes en reuniones de Teams y saltos bruscos si cambias rápido a otra app.",
                icon = Icons.Rounded.PhoneInTalk
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Proteger llamadas / reuniones activas",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "No cambia de SIM mientras haya una llamada VoIP o de voz en curso.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.protectVoipCalls,
                        onCheckedChange = { enabled ->
                            onUpdateConfig { it.copy(protectVoipCalls = enabled) }
                        }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Mantener SIM tras salir de la app",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Tiempo de espera antes de regresar a la SIM de tu ubicación.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val options = listOf(
                            30 to "30 s",
                            60 to "1 min",
                            120 to "2 min",
                            300 to "5 min"
                        )
                        options.forEach { (sec, label) ->
                            FilterChip(
                                selected = config.appExitHoldSeconds == sec,
                                onClick = {
                                    onUpdateConfig { it.copy(appExitHoldSeconds = sec) }
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                OutlinedButton(
                    onClick = onOpenAppMonitorChannelSettings,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsOff,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Ocultar notificación silenciosa del detector")
                }
            }
        }
    }

    if (showAppPicker) {
        AppPickerDialog(
            existingPackages = config.appRules.map { it.packageName.lowercase() }.toSet(),
            onLoadInstalledApps = onLoadInstalledApps,
            onSelectApp = { appInfo ->
                val defaultPhysical = runtime.activeSims.firstOrNull { !it.isEmbedded }?.subscriptionId
                    ?: runtime.activeSims.firstOrNull()?.subscriptionId
                    ?: -1
                val newRule = AppRule(
                    id = UUID.randomUUID().toString(),
                    packageName = appInfo.packageName,
                    appLabel = appInfo.label,
                    enabled = true,
                    targetSimSubId = defaultPhysical
                )
                onUpdateConfig { cfg ->
                    cfg.copy(
                        appRulesEnabled = true,
                        appRules = cfg.appRules + newRule
                    )
                }
                showAppPicker = false
                onShowMessage("«${appInfo.label}» agregada a tus reglas por app.")
            },
            onDismiss = { showAppPicker = false }
        )
    }
}

@Composable
private fun AppPickerDialog(
    existingPackages: Set<String>,
    onLoadInstalledApps: suspend () -> List<InstalledAppInfo>,
    onSelectApp: (InstalledAppInfo) -> Unit,
    onDismiss: () -> Unit
) {
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        loading = true
        apps = onLoadInstalledApps()
        loading = false
    }

    val filtered = remember(apps, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) apps
        else apps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Elegir aplicación") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Buscar (ej. Teams, WhatsApp, Waze)") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (loading) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Cargando aplicaciones…", style = MaterialTheme.typography.bodySmall)
                    }
                } else if (filtered.isEmpty()) {
                    Text(
                        text = "No se encontraron apps con «$query».",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.packageName }) { app ->
                            val alreadyAdded = app.packageName.lowercase() in existingPackages
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (alreadyAdded) {
                                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = !alreadyAdded) { onSelectApp(app) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = app.packageName,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (alreadyAdded) {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircle,
                                            contentDescription = "Ya agregada",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar")
            }
        }
    )
}
