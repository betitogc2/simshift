package com.simshift.autosim.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.simshift.autosim.appmonitor.InstalledAppInfo
import com.simshift.autosim.domain.LiveRuntimeState
import com.simshift.autosim.domain.ShizukuStatus
import com.simshift.autosim.domain.SimShiftConfig
import com.simshift.autosim.domain.SwitchLogEntry
import com.simshift.autosim.domain.ZoneDecisionEngine
import com.simshift.autosim.domain.ZoneRule
import com.simshift.autosim.ui.theme.AppTheme
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class SharedMapLocation(
    val latitude: Double,
    val longitude: Double,
    val addressLabel: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimShiftScreen(
    configFlow: StateFlow<SimShiftConfig>,
    runtimeFlow: StateFlow<LiveRuntimeState>,
    historyFlow: StateFlow<List<SwitchLogEntry>>,
    capturingZoneId: String?,
    pendingSharedLocation: SharedMapLocation?,
    onDismissSharedLocation: () -> Unit,
    onSetMasterEnabled: (Boolean) -> Unit,
    onUpdateConfig: ((SimShiftConfig) -> SimShiftConfig) -> Unit,
    onManualSwitchSubId: (Int, String, Int?) -> Unit,
    onResumeAutomatic: () -> Unit,
    onCaptureLocationForZone: (String) -> Unit,
    onOpenGoogleMaps: (Double?, Double?) -> Unit,
    onSearchPlace: suspend (String) -> Pair<Double, Double>?,
    onReverseGeocode: suspend (Double, Double) -> String,
    onFetchMyLocation: suspend () -> Pair<Double, Double>?,
    onEvaluateNow: () -> Unit,
    onScanWifi: () -> Unit,
    onRequestCorePermissions: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onDownloadShizukuNext: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenShizukuAppInfo: () -> Unit,
    onOpenDevSettings: () -> Unit,
    onOptimizeSamsungStability: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenSimManager: () -> Unit,
    onAddQuickTile: () -> Unit,
    onGrantUsageStatsViaShizuku: () -> Unit,
    onOpenUsageAccessSettings: () -> Unit,
    onOpenAppMonitorChannelSettings: () -> Unit,
    onLoadInstalledApps: suspend () -> List<InstalledAppInfo>,
    onClearHistory: () -> Unit
) {
    val config by configFlow.collectAsState()
    val runtime by runtimeFlow.collectAsState()
    val history by historyFlow.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var selectedZoneId by rememberSaveable { mutableStateOf(config.zones.firstOrNull()?.id) }
    var mapPickerZone by remember { mutableStateOf<ZoneRule?>(null) }
    var showAboutSheet by remember { mutableStateOf(false) }
    var showShizukuGuide by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { msg ->
        coroutineScope.launch {
            snackbarHostState.showSnackbar(msg)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(6.dp)
                                    .size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "SimShift",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (config.masterEnabled) "Automatización activa" else "Automatización pausada",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    Switch(
                        checked = config.masterEnabled,
                        onCheckedChange = { enabled ->
                            onSetMasterEnabled(enabled)
                            showMessage(
                                if (enabled) "Automatización SimShift activada."
                                else "Automatización pausada."
                            )
                        }
                    )
                    IconButton(onClick = { showAboutSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = "Acerca de SimShift"
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Dashboard, contentDescription = null) },
                    label = { Text("Inicio") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Rounded.LocationOn, contentDescription = null) },
                    label = { Text("Zonas") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Apps, contentDescription = null) },
                    label = { Text("Apps") }
                )
                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                    label = { Text("Historial") }
                )
            }
        }
    ) { innerPadding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            color = MaterialTheme.colorScheme.background
        ) {
            when (selectedTab) {
                0 -> DashboardTab(
                    config = config,
                    runtime = runtime,
                    onManualSwitchSubId = { subId, label, hrs ->
                        onManualSwitchSubId(subId, label, hrs)
                        showMessage("Solicitando datos en $label…")
                    },
                    onResumeAutomatic = {
                        onResumeAutomatic()
                        showMessage("Modo automático reanudado.")
                    },
                    onUpdateConfig = onUpdateConfig,
                    onEditZone = { zoneId ->
                        selectedZoneId = zoneId
                        selectedTab = 1
                    },
                    onAddZoneAndEdit = {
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
                        selectedZoneId = newZone.id
                        selectedTab = 1
                    },
                    onOpenAppsTab = { selectedTab = 2 },
                    onAddQuickTile = onAddQuickTile,
                    onOpenShizukuGuide = { showShizukuGuide = true },
                    onDownloadShizukuNext = onDownloadShizukuNext,
                    onRequestShizukuPermission = onRequestShizukuPermission,
                    onRequestCorePermissions = onRequestCorePermissions,
                    onRequestBackgroundLocation = onRequestBackgroundLocation,
                    onOpenBatterySettings = onOpenBatterySettings
                )
                1 -> ZoneRulesTab(
                    config = config,
                    runtime = runtime,
                    selectedZoneId = selectedZoneId,
                    onSelectZoneId = { selectedZoneId = it },
                    capturingZoneId = capturingZoneId,
                    onCaptureLocationForZone = onCaptureLocationForZone,
                    onOpenMapPickerForZone = { zone -> mapPickerZone = zone },
                    onOpenGoogleMapsForZone = { zone ->
                        onOpenGoogleMaps(zone.latitude, zone.longitude)
                    },
                    onUpdateConfig = onUpdateConfig,
                    onScanWifi = {
                        onScanWifi()
                        showMessage("Escaneando redes Wi-Fi cercanas…")
                    },
                    onShowMessage = showMessage
                )
                2 -> AppRulesTab(
                    config = config,
                    runtime = runtime,
                    onUpdateConfig = onUpdateConfig,
                    onGrantUsageStatsViaShizuku = onGrantUsageStatsViaShizuku,
                    onOpenUsageAccessSettings = onOpenUsageAccessSettings,
                    onOpenAppMonitorChannelSettings = onOpenAppMonitorChannelSettings,
                    onLoadInstalledApps = onLoadInstalledApps,
                    onShowMessage = showMessage
                )
                3 -> HistoryDiagnosticsTab(
                    config = config,
                    runtime = runtime,
                    history = history,
                    onEvaluateNow = {
                        onEvaluateNow()
                        showMessage("Evaluando zonas y SIM de datos…")
                    },
                    onOpenSimManager = onOpenSimManager,
                    onClearHistory = {
                        onClearHistory()
                        showMessage("Historial limpiado.")
                    }
                )
            }
        }
    }

    val activePicker = mapPickerZone
    if (activePicker != null) {
        MapPickerDialog(
            zoneName = activePicker.name,
            initialLat = activePicker.latitude,
            initialLon = activePicker.longitude,
            radiusMeters = activePicker.radiusMeters,
            onSearchPlace = onSearchPlace,
            onReverseGeocode = onReverseGeocode,
            onFetchMyLocation = onFetchMyLocation,
            onConfirm = { lat, lon, addr ->
                onUpdateConfig { cfg ->
                    cfg.copy(
                        zones = cfg.zones.map { z ->
                            if (z.id == activePicker.id) {
                                z.copy(
                                    latitude = lat,
                                    longitude = lon,
                                    addressLabel = addr,
                                    geofenceEnabled = true
                                )
                            } else {
                                z
                            }
                        }
                    )
                }
                mapPickerZone = null
                onEvaluateNow()
                showMessage("Ubicación guardada en «${activePicker.name}».")
            },
            onDismiss = { mapPickerZone = null }
        )
    }
    }

    if (pendingSharedLocation != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onDismissSharedLocation,
            title = { Text("Ubicación recibida de Maps") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = pendingSharedLocation.addressLabel.ifBlank {
                            String.format(
                                Locale.US,
                                "%.5f, %.5f",
                                pendingSharedLocation.latitude,
                                pendingSharedLocation.longitude
                            )
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "¿En qué lugar quieres guardar este punto?",
                        style = MaterialTheme.typography.bodySmall
                    )
                    config.zones.forEach { zone ->
                        OutlinedButton(
                            onClick = {
                                onUpdateConfig { cfg ->
                                    cfg.copy(
                                        zones = cfg.zones.map { z ->
                                            if (z.id == zone.id) {
                                                z.copy(
                                                    latitude = pendingSharedLocation.latitude,
                                                    longitude = pendingSharedLocation.longitude,
                                                    addressLabel = pendingSharedLocation.addressLabel,
                                                    geofenceEnabled = true
                                                )
                                            } else {
                                                z
                                            }
                                        }
                                    )
                                }
                                selectedZoneId = zone.id
                                selectedTab = 1
                                onDismissSharedLocation()
                                onEvaluateNow()
                                showMessage("Punto guardado en «${zone.name}».")
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Guardar en: ${zone.name}")
                        }
                    }
                    Button(
                        onClick = {
                            val defaultPhysical = runtime.activeSims.firstOrNull { !it.isEmbedded }?.subscriptionId
                                ?: runtime.activeSims.firstOrNull()?.subscriptionId
                                ?: -1
                            val shortTitle = pendingSharedLocation.addressLabel
                                .substringBefore(",")
                                .trim()
                                .ifBlank { "Lugar ${config.zones.size + 1}" }
                            val newZone = ZoneRule(
                                id = UUID.randomUUID().toString(),
                                name = shortTitle,
                                enabled = true,
                                targetSimSubId = defaultPhysical,
                                addressLabel = pendingSharedLocation.addressLabel,
                                latitude = pendingSharedLocation.latitude,
                                longitude = pendingSharedLocation.longitude,
                                radiusMeters = 200f,
                                geofenceEnabled = true
                            )
                            onUpdateConfig { cfg -> cfg.copy(zones = cfg.zones + newZone) }
                            selectedZoneId = newZone.id
                            selectedTab = 1
                            onDismissSharedLocation()
                            onEvaluateNow()
                            showMessage("Nuevo lugar «$shortTitle» creado desde Google Maps.")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("+ Crear nuevo lugar aquí")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissSharedLocation) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showAboutSheet) {
        AboutChangelogSheet(onDismiss = { showAboutSheet = false })
    }

    if (showShizukuGuide) {
        ShizukuGuideSheet(
            health = runtime.health,
            onDownloadShizukuNext = onDownloadShizukuNext,
            onOpenShizuku = onOpenShizuku,
            onOpenShizukuAppInfo = onOpenShizukuAppInfo,
            onOpenDevSettings = onOpenDevSettings,
            onRequestShizukuPermission = onRequestShizukuPermission,
            onOptimizeSamsungStability = onOptimizeSamsungStability,
            onDismiss = { showShizukuGuide = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DashboardTab(
    config: SimShiftConfig,
    runtime: LiveRuntimeState,
    onManualSwitchSubId: (Int, String, Int?) -> Unit,
    onResumeAutomatic: () -> Unit,
    onUpdateConfig: ((SimShiftConfig) -> SimShiftConfig) -> Unit,
    onEditZone: (String) -> Unit,
    onAddZoneAndEdit: () -> Unit,
    onOpenAppsTab: () -> Unit,
    onAddQuickTile: () -> Unit,
    onOpenShizukuGuide: () -> Unit,
    onDownloadShizukuNext: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onRequestCorePermissions: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    val sem = AppTheme.semantic
    val activeSim = runtime.activeSims.firstOrNull { it.subscriptionId == runtime.currentDefaultDataSubId }
    val nowMs = System.currentTimeMillis()
    val overrideActive = config.isOverrideActive(nowMs)
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.forLanguageTag("es-MX")) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Hero Live Status Card
        item {
            val eval = runtime.lastEvaluation
            val isInZoneOrApp = eval?.isInsideAnyZone == true || eval?.isAppRuleMatch == true
            val badgeBg = when {
                !config.masterEnabled -> MaterialTheme.colorScheme.surfaceContainerHighest
                overrideActive -> sem.warningContainer
                isInZoneOrApp -> MaterialTheme.colorScheme.primaryContainer
                else -> sem.successContainer
            }
            val badgeFg = when {
                !config.masterEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                overrideActive -> sem.onWarningContainer
                isInZoneOrApp -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> sem.onSuccessContainer
            }
            val statusBadgeText = when {
                !config.masterEnabled -> "Desactivado"
                overrideActive -> "Manual"
                !config.hasAnyConfiguredTrigger() -> "Sin reglas listas"
                eval != null -> eval.contextLabel
                else -> "Listo para evaluar"
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Datos móviles activos",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = activeSim?.shortTitle ?: "Detectando SIM…",
                                style = MaterialTheme.typography.headlineSmall
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = badgeBg
                        ) {
                            Text(
                                text = statusBadgeText,
                                style = MaterialTheme.typography.labelMedium,
                                color = badgeFg,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    val evalReason = eval?.reason
                        ?: if (config.hasAnyConfiguredTrigger()) {
                            "Monitoreando ${config.zones.count { it.enabled }} lugar(es) configurado(s)."
                        } else {
                            "Fija la ubicación o Wi-Fi de tus lugares en «Zonas y Reglas»."
                        }
                    Text(
                        text = evalReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (runtime.pendingTargetSubId > 0) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = sem.warningContainer
                        ) {
                            Text(
                                text = "Anti-rebote en curso: confirmando cambio (${runtime.pendingContextLabel ?: ""})…",
                                style = MaterialTheme.typography.labelMedium,
                                color = sem.onWarningContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    if (overrideActive) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = sem.warningContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        Icons.Rounded.PauseCircle,
                                        contentDescription = null,
                                        tint = sem.warning,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    val untilText = if (config.manualOverrideUntilMs > 0L) {
                                        "hasta ${timeFormat.format(Date(config.manualOverrideUntilMs))}"
                                    } else {
                                        "indefinido"
                                    }
                                    Text(
                                        text = "Automático pausado ($untilText)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = sem.onWarningContainer
                                    )
                                }
                                TextButton(onClick = onResumeAutomatic) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text("Reanudar")
                                }
                            }
                        }
                    }

                    // Instant Manual Switch Buttons for all detected SIMs
                    if (runtime.activeSims.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            runtime.activeSims.take(2).forEach { sim ->
                                val isCurrent = sim.subscriptionId == runtime.currentDefaultDataSubId
                                FilledTonalButton(
                                    onClick = { onManualSwitchSubId(sim.subscriptionId, sim.shortTitle, 2) },
                                    colors = if (isCurrent) {
                                        ButtonDefaults.filledTonalButtonColors(
                                            containerColor = if (sim.isEmbedded) sem.successContainer else MaterialTheme.colorScheme.primaryContainer,
                                            contentColor = if (sim.isEmbedded) sem.onSuccessContainer else MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    } else {
                                        ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.SimCard, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "${sim.compactLabel} (${sim.typeLabel})",
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Configured Zones Summary + Default Outside-Zones SIM
        item {
            SectionCard(
                title = "Tus lugares y SIM por defecto",
                subtitle = "Toca cualquier lugar para editar sus reglas o agrega más áreas.",
                icon = Icons.Rounded.LocationOn
            ) {
                config.zones.forEach { zone ->
                    val targetSim = runtime.activeSims.firstOrNull { it.subscriptionId == zone.targetSimSubId }
                    val matchDetail = runtime.lastEvaluation?.zoneDetails?.firstOrNull { it.zoneId == zone.id }
                    val isMatchedNow = runtime.lastEvaluation?.matchedZoneId == zone.id

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isMatchedNow) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        else MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(
                            1.dp,
                            if (isMatchedNow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onEditZone(zone.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = zone.name.ifBlank { "Lugar" },
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    if (!zone.enabled) {
                                        Text(
                                            text = "(Pausado)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                val summaryParts = buildList {
                                    add("→ ${targetSim?.shortTitle ?: "Sin SIM"}")
                                    if (zone.geofenceEnabled && zone.hasCoordinates) {
                                        val distStr = matchDetail?.distanceMeters?.let {
                                            " (${ZoneDecisionEngine.formatDistance(it)})"
                                        }.orEmpty()
                                        add("GPS ${zone.radiusMeters.toInt()}m$distStr")
                                    }
                                    if (zone.wifiTriggerEnabled && zone.wifiSsids.isNotEmpty()) {
                                        add("Wi-Fi (${zone.wifiSsids.size})")
                                    }
                                    if (zone.schedule.enabled) {
                                        add("Horario")
                                    }
                                }
                                Text(
                                    text = summaryParts.joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Editar lugar",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onAddZoneAndEdit,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Agregar otro lugar")
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Default SIM outside all zones
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = sem.success,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text("Fuera de todos los lugares (por defecto)", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "SIM de datos cuando sales de tus zonas configuradas.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (runtime.activeSims.isEmpty()) {
                    Text(
                        text = "Concede permiso de Teléfono para detectar tus líneas.",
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
                                selected = config.defaultSimSubId == sim.subscriptionId,
                                onClick = {
                                    onUpdateConfig { it.copy(defaultSimSubId = sim.subscriptionId) }
                                },
                                label = { Text(sim.shortTitle) }
                            )
                        }
                    }
                }
            }
        }

        // 2b. Per-App Rules & Samsung Quick Settings Panel Card
        item {
            val activeApps = config.appRules.filter { it.enabled }
            SectionCard(
                title = "Reglas por app y Panel rápido",
                subtitle = "Cambia de SIM al abrir apps como Teams y agrega el botón de activar/desactivar a tu panel rápido de Samsung.",
                icon = Icons.Rounded.Apps
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenAppsTab() }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (activeApps.isEmpty()) {
                                    "Cambio por aplicación"
                                } else {
                                    "${activeApps.size} app(s) configurada(s)"
                                },
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = if (activeApps.isEmpty()) {
                                    "Ej. Microsoft Teams → SIM 1 con plan gratuito"
                                } else {
                                    activeApps.joinToString(", ") { it.appLabel }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Abrir reglas por app",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedButton(
                    onClick = onAddQuickTile,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Agregar botón «SimShift» al panel rápido")
                }
            }
        }

        // 3. Engine & Permissions Readiness Card
        item {
            val h = runtime.health
            SectionCard(
                title = "Motores y permisos",
                subtitle = "Shizuku realiza el cambio silencioso con pantalla apagada; instala Shizuku-Next para auto-inicio y Watchdog.",
                icon = Icons.Rounded.Security
            ) {
                val shizukuOk = h.shizukuStatus == ShizukuStatus.READY && !h.isLegacyPlayStoreShizuku
                val versionSuffix = h.shizukuVersionName?.let { " (v$it)" }.orEmpty()
                val shizukuSubtitle = when {
                    h.isLegacyPlayStoreShizuku -> "${h.shizukuStatus.label}$versionSuffix • Actualiza a Shizuku-Next"
                    else -> "${h.shizukuStatus.label}$versionSuffix"
                }
                StatusActionRow(
                    title = "Shizuku (Motor silencioso)",
                    subtitle = shizukuSubtitle,
                    isOk = shizukuOk,
                    actionLabel = when {
                        h.shizukuStatus == ShizukuStatus.NOT_INSTALLED -> "Instalar"
                        h.shizukuStatus == ShizukuStatus.NEEDS_PERMISSION -> "Autorizar"
                        h.isLegacyPlayStoreShizuku -> "Mejorar"
                        h.shizukuStatus == ShizukuStatus.NOT_RUNNING -> "Iniciar"
                        else -> "Listo"
                    },
                    onAction = {
                        if (h.shizukuStatus == ShizukuStatus.NEEDS_PERMISSION) {
                            onRequestShizukuPermission()
                        } else {
                            onOpenShizukuGuide()
                        }
                    }
                )

                // Always-visible quick action buttons so installing/configuring Shizuku-Next is never hidden
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (h.shizukuStatus == ShizukuStatus.NOT_INSTALLED || h.isLegacyPlayStoreShizuku) {
                        Button(
                            onClick = onDownloadShizukuNext,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Instalar Shizuku-Next", maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenShizukuGuide,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Opciones / Guía Shizuku", maxLines = 1)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                val adbStable = h.usbDebuggingEnabled && h.adbTimeoutDisabled
                StatusActionRow(
                    title = "Estabilidad ADB (Samsung)",
                    subtitle = if (adbStable) {
                        "Depuración USB y sin caducidad ADB activos"
                    } else {
                        "Falta: " + listOfNotNull(
                            if (!h.usbDebuggingEnabled) "Depuración USB" else null,
                            if (!h.adbTimeoutDisabled) "Sin caducidad ADB" else null
                        ).joinToString(" y ")
                    },
                    isOk = adbStable,
                    actionLabel = if (adbStable) "Estable" else "Corregir",
                    onAction = onOpenShizukuGuide
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                val coreOk = h.hasPhonePermission && h.hasFineLocation && h.hasNotificationsPermission
                StatusActionRow(
                    title = "Teléfono, GPS y notificaciones",
                    subtitle = if (coreOk) "Permisos base concedidos" else "Necesarios para detectar SIMs y ubicación",
                    isOk = coreOk,
                    actionLabel = if (coreOk) "OK" else "Conceder",
                    onAction = onRequestCorePermissions
                )

                if (h.hasFineLocation && !h.hasBackgroundLocation) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    StatusActionRow(
                        title = "Ubicación «Permitir todo el tiempo»",
                        subtitle = "Requerida para que las geocercas funcionen con la app cerrada",
                        isOk = false,
                        actionLabel = "Permitir",
                        onAction = onRequestBackgroundLocation
                    )
                }

                if (!h.ignoringBatteryOptimizations) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    StatusActionRow(
                        title = "Batería sin restricciones",
                        subtitle = "Evita que One UI duerma el servicio de geocerca en segundo plano",
                        isOk = false,
                        actionLabel = "Ajustar",
                        onAction = onOpenBatterySettings
                    )
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun StatusActionRow(
    title: String,
    subtitle: String,
    isOk: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    val sem = AppTheme.semantic
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isOk) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (isOk) sem.success else sem.warning,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isOk) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = sem.successContainer
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = sem.onSuccessContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        } else {
            OutlinedButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
fun SectionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color = MaterialTheme.colorScheme.primary,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            content()
        }
    }
}
