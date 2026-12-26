package com.simshift.autosim.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import com.simshift.autosim.domain.LiveRuntimeState
import com.simshift.autosim.domain.ShizukuStatus
import com.simshift.autosim.domain.SimShiftConfig
import com.simshift.autosim.domain.SimSlotInfo
import com.simshift.autosim.domain.SwitchLogEntry
import com.simshift.autosim.domain.TargetContext
import com.simshift.autosim.domain.ZoneDecisionEngine
import com.simshift.autosim.ui.theme.AppTheme
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimShiftScreen(
    configFlow: StateFlow<SimShiftConfig>,
    runtimeFlow: StateFlow<LiveRuntimeState>,
    historyFlow: StateFlow<List<SwitchLogEntry>>,
    isCapturingLocation: Boolean,
    onUpdateConfig: ((SimShiftConfig) -> SimShiftConfig) -> Unit,
    onManualSwitch: (TargetContext, Int?) -> Unit,
    onResumeAutomatic: () -> Unit,
    onCaptureCurrentLocation: () -> Unit,
    onEvaluateNow: () -> Unit,
    onScanWifi: () -> Unit,
    onRequestCorePermissions: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenDevSettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenSimManager: () -> Unit,
    onClearHistory: () -> Unit
) {
    val config by configFlow.collectAsState()
    val runtime by runtimeFlow.collectAsState()
    val history by historyFlow.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showAboutSheet by remember { mutableStateOf(false) }
    var showShizukuGuide by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { msg ->
        coroutineScope.launch {
            snackbarHostState.showSnackbar(msg)
        }
    }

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
                            onUpdateConfig { it.copy(masterEnabled = enabled) }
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
                    label = { Text("Zona y Reglas") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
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
                    onManualSwitch = { ctx, hrs ->
                        onManualSwitch(ctx, hrs)
                        showMessage(
                            if (ctx == TargetContext.WORK) "Solicitando datos en SIM de trabajo…"
                            else "Solicitando datos en eSIM personal…"
                        )
                    },
                    onResumeAutomatic = {
                        onResumeAutomatic()
                        showMessage("Modo automático reanudado.")
                    },
                    onUpdateConfig = onUpdateConfig,
                    onOpenZoneTab = { selectedTab = 1 },
                    onOpenShizukuGuide = { showShizukuGuide = true },
                    onRequestShizukuPermission = onRequestShizukuPermission,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onRequestCorePermissions = onRequestCorePermissions,
                    onRequestBackgroundLocation = onRequestBackgroundLocation,
                    onOpenBatterySettings = onOpenBatterySettings
                )
                1 -> ZoneRulesTab(
                    config = config,
                    runtime = runtime,
                    isCapturingLocation = isCapturingLocation,
                    onCaptureCurrentLocation = onCaptureCurrentLocation,
                    onUpdateConfig = onUpdateConfig,
                    onScanWifi = {
                        onScanWifi()
                        showMessage("Escaneando redes Wi-Fi cercanas…")
                    },
                    onShowMessage = showMessage
                )
                2 -> HistoryDiagnosticsTab(
                    config = config,
                    runtime = runtime,
                    history = history,
                    onEvaluateNow = {
                        onEvaluateNow()
                        showMessage("Evaluando zona y SIM de datos…")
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

    if (showAboutSheet) {
        AboutChangelogSheet(onDismiss = { showAboutSheet = false })
    }

    if (showShizukuGuide) {
        ShizukuGuideSheet(
            onOpenShizuku = onOpenShizuku,
            onOpenDevSettings = onOpenDevSettings,
            onRequestShizukuPermission = onRequestShizukuPermission,
            onDismiss = { showShizukuGuide = false }
        )
    }
}

@Composable
private fun DashboardTab(
    config: SimShiftConfig,
    runtime: LiveRuntimeState,
    onManualSwitch: (TargetContext, Int?) -> Unit,
    onResumeAutomatic: () -> Unit,
    onUpdateConfig: ((SimShiftConfig) -> SimShiftConfig) -> Unit,
    onOpenZoneTab: () -> Unit,
    onOpenShizukuGuide: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestCorePermissions: () -> Unit,
    onRequestBackgroundLocation: () -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    val sem = AppTheme.semantic
    val activeSim = runtime.activeSims.firstOrNull { it.subscriptionId == runtime.currentDefaultDataSubId }
    val workSim = runtime.activeSims.firstOrNull { it.subscriptionId == config.workSimSubId }
    val personalSim = runtime.activeSims.firstOrNull { it.subscriptionId == config.personalSimSubId }
    val nowMs = System.currentTimeMillis()
    val overrideActive = config.isOverrideActive(nowMs)
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale("es", "MX")) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Hero Live Status Card
        item {
            val isWork = runtime.lastEvaluation?.desiredContext == TargetContext.WORK
            val badgeBg = when {
                overrideActive -> sem.warningContainer
                isWork -> MaterialTheme.colorScheme.primaryContainer
                else -> sem.successContainer
            }
            val badgeFg = when {
                overrideActive -> sem.onWarningContainer
                isWork -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> sem.onSuccessContainer
            }
            val statusBadgeText = when {
                overrideActive -> "Manual (${config.manualOverrideMode.label})"
                !config.workZone.hasCoordinates && !config.workZone.wifiTriggerEnabled -> "Sin zona configurada"
                runtime.lastEvaluation != null -> runtime.lastEvaluation.desiredContext.label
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
                        Column {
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

                    val evalReason = runtime.lastEvaluation?.reason
                        ?: if (config.workZone.hasCoordinates) {
                            "Zona «${config.workZone.name}» (${config.workZone.radiusMeters.toInt()} m) lista."
                        } else {
                            "Fija tu ubicación de trabajo en «Zona y Reglas» para activar el cambio automático."
                        }
                    Text(
                        text = evalReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (runtime.pendingTransitionContext != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = sem.warningContainer
                        ) {
                            Text(
                                text = "Anti-rebote en curso: confirmando cambio a ${runtime.pendingTransitionContext.label}…",
                                style = MaterialTheme.typography.labelMedium,
                                color = sem.onWarningContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    if (!runtime.pendingAccessibilityTargetLabel.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = sem.warningContainer
                        ) {
                            Text(
                                text = "En cola al desbloquear: ${runtime.pendingAccessibilityTargetLabel}",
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

                    // Instant Manual Switch Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val isCurrentlyWork = activeSim != null && activeSim.subscriptionId == config.workSimSubId
                        FilledTonalButton(
                            onClick = { onManualSwitch(TargetContext.WORK, 2) },
                            enabled = config.workSimSubId > 0,
                            colors = if (isCurrentlyWork) {
                                ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            } else {
                                ButtonDefaults.filledTonalButtonColors()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Work, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = workSim?.compactLabel ?: "SIM Trabajo",
                                maxLines = 1
                            )
                        }

                        FilledTonalButton(
                            onClick = { onManualSwitch(TargetContext.PERSONAL, 2) },
                            enabled = config.personalSimSubId > 0,
                            colors = if (!isCurrentlyWork && activeSim != null) {
                                ButtonDefaults.filledTonalButtonColors(
                                    containerColor = sem.successContainer,
                                    contentColor = sem.onSuccessContainer
                                )
                            } else {
                                ButtonDefaults.filledTonalButtonColors()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = personalSim?.compactLabel ?: "eSIM Personal",
                                maxLines = 1
                            )
                        }
                    }

                    if (!config.workZone.hasCoordinates && !config.workZone.wifiTriggerEnabled) {
                        Button(
                            onClick = onOpenZoneTab,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Configurar ubicación del trabajo")
                        }
                    }
                }
            }
        }

        // 2. Engine & Permissions Readiness Card
        item {
            val h = runtime.health
            SectionCard(
                title = "Motores y permisos",
                subtitle = "Shizuku hace el cambio silencioso con pantalla apagada; Accesibilidad actúa de respaldo.",
                icon = Icons.Rounded.Security
            ) {
                // Shizuku status row
                val shizukuOk = h.shizukuStatus == ShizukuStatus.READY
                StatusActionRow(
                    icon = Icons.Rounded.Bolt,
                    title = "Shizuku (Motor silencioso)",
                    subtitle = h.shizukuStatus.label,
                    isOk = shizukuOk,
                    actionLabel = when (h.shizukuStatus) {
                        ShizukuStatus.READY -> "Listo"
                        ShizukuStatus.NEEDS_PERMISSION -> "Autorizar"
                        ShizukuStatus.NOT_RUNNING,
                        ShizukuStatus.NOT_INSTALLED -> "Guía"
                    },
                    onAction = {
                        if (h.shizukuStatus == ShizukuStatus.NEEDS_PERMISSION) {
                            onRequestShizukuPermission()
                        } else {
                            onOpenShizukuGuide()
                        }
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Accessibility backup row
                StatusActionRow(
                    icon = Icons.Rounded.AccessibilityNew,
                    title = "Accesibilidad (Respaldo One UI)",
                    subtitle = if (h.accessibilityEnabled) {
                        "Activo como respaldo al desbloquear"
                    } else {
                        "Opcional: actúa si Shizuku se detiene al reiniciar"
                    },
                    isOk = h.accessibilityEnabled,
                    actionLabel = if (h.accessibilityEnabled) "Activo" else "Activar",
                    onAction = onOpenAccessibilitySettings
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Core permissions row
                val coreOk = h.hasPhonePermission && h.hasFineLocation && h.hasNotificationsPermission
                StatusActionRow(
                    icon = Icons.Rounded.LocationOn,
                    title = "Teléfono, GPS y notificaciones",
                    subtitle = if (coreOk) "Permisos base concedidos" else "Necesarios para detectar SIMs y ubicación",
                    isOk = coreOk,
                    actionLabel = if (coreOk) "OK" else "Conceder",
                    onAction = onRequestCorePermissions
                )

                if (h.hasFineLocation && !h.hasBackgroundLocation) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    StatusActionRow(
                        icon = Icons.Rounded.LocationOn,
                        title = "Ubicación «Permitir todo el tiempo»",
                        subtitle = "Requerida para que la geocerca funcione con la app cerrada",
                        isOk = false,
                        actionLabel = "Permitir",
                        onAction = onRequestBackgroundLocation
                    )
                }

                if (!h.ignoringBatteryOptimizations) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    StatusActionRow(
                        icon = Icons.Rounded.BatteryAlert,
                        title = "Batería sin restricciones",
                        subtitle = "Evita que One UI duerma el servicio de geocerca en segundo plano",
                        isOk = false,
                        actionLabel = "Ajustar",
                        onAction = onOpenBatterySettings
                    )
                }
            }
        }

        // 3. Dual-SIM Assignment Card
        item {
            SectionCard(
                title = "Asignación de líneas Dual-SIM",
                subtitle = "Define qué línea usar para Internet en el trabajo y cuál al salir.",
                icon = Icons.Rounded.SimCard
            ) {
                if (runtime.activeSims.isEmpty()) {
                    Text(
                        text = "Concede el permiso de Teléfono (o autoriza Shizuku) para detectar tu SIM física y tu eSIM.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    runtime.activeSims.forEach { sim ->
                        SimAssignmentRow(
                            sim = sim,
                            isAssignedWork = sim.subscriptionId == config.workSimSubId,
                            isAssignedPersonal = sim.subscriptionId == config.personalSimSubId,
                            onSetWork = {
                                onUpdateConfig { cfg ->
                                    val other = runtime.activeSims
                                        .firstOrNull { it.subscriptionId != sim.subscriptionId }
                                        ?.subscriptionId ?: cfg.personalSimSubId
                                    cfg.copy(
                                        workSimSubId = sim.subscriptionId,
                                        personalSimSubId = if (cfg.personalSimSubId == sim.subscriptionId) other else cfg.personalSimSubId
                                    )
                                }
                            },
                            onSetPersonal = {
                                onUpdateConfig { cfg ->
                                    val other = runtime.activeSims
                                        .firstOrNull { it.subscriptionId != sim.subscriptionId }
                                        ?.subscriptionId ?: cfg.workSimSubId
                                    cfg.copy(
                                        personalSimSubId = sim.subscriptionId,
                                        workSimSubId = if (cfg.workSimSubId == sim.subscriptionId) other else cfg.workSimSubId
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun SimAssignmentRow(
    sim: SimSlotInfo,
    isAssignedWork: Boolean,
    isAssignedPersonal: Boolean,
    onSetWork: () -> Unit,
    onSetPersonal: () -> Unit
) {
    val sem = AppTheme.semantic
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                        text = sim.shortTitle,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "Ranura ${sim.slotIndex + 1} • ${sim.carrierName.ifBlank { "Operadora" }} • subId ${sim.subscriptionId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (sim.isDefaultData) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = sem.successContainer
                    ) {
                        Text(
                            text = "Datos activos",
                            style = MaterialTheme.typography.labelSmall,
                            color = sem.onSuccessContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isAssignedWork) {
                    Button(
                        onClick = onSetWork,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Work, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Trabajo ✓", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    OutlinedButton(
                        onClick = onSetWork,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        Text("Usar en Trabajo", style = MaterialTheme.typography.labelMedium)
                    }
                }

                if (isAssignedPersonal) {
                    Button(
                        onClick = onSetPersonal,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = sem.success,
                            contentColor = sem.onSuccess
                        ),
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Personal ✓", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    OutlinedButton(
                        onClick = onSetPersonal,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        Text("Usar Personal", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusActionRow(
    icon: ImageVector,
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
