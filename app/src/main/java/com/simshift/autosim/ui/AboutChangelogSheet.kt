package com.simshift.autosim.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.simshift.autosim.domain.EngineHealthState
import com.simshift.autosim.domain.ShizukuStatus
import com.simshift.autosim.ui.theme.AppTheme

const val SIMSHIFT_VERSION_LABEL = "v1.3.0"
const val SIMSHIFT_RELEASE_DATE = "2 ene 2027"

private data class ChangelogRelease(
    val version: String,
    val date: String,
    val highlights: List<String>
)

private val SimShiftChangelog = listOf(
    ChangelogRelease(
        version = SIMSHIFT_VERSION_LABEL,
        date = SIMSHIFT_RELEASE_DATE,
        highlights = listOf(
            "Cambio de SIM por aplicación (pestaña «Apps»): asigna apps como Microsoft Teams a tu SIM 1 con prioridad sobre ubicación, con protección anti-corte de llamadas VoIP y margen configurable al salir.",
            "Botón «SimShift» para el Panel rápido de Samsung: activa o desactiva toda la automatización en 1 toque directamente desde tus accesos rápidos (agregable en 1 toque desde Inicio).",
            "Autorización de «Acceso de uso» en 1 toque vía Shizuku y monitor ligero activo solo con pantalla encendida (100 % compatible con Google Play Protect)."
        )
    ),
    ChangelogRelease(
        version = "v1.2.3",
        date = "27 dic 2026",
        highlights = listOf(
            "Recorte estricto (clipToOutline + clipToBounds + zIndex) en el mapa nativo: la barra superior, el botón de cerrar y el buscador de direcciones ya quedan siempre visibles por encima del mapa."
        )
    ),
    ChangelogRelease(
        version = "v1.2.2",
        date = "27 dic 2026",
        highlights = listOf(
            "Mapas 100% libres sin API key: cambio de proveedor de calles a OpenStreetMap (MAPNIK) + vista Satélite (Esri).",
            "Selector de mapa a pantalla completa dentro de la misma ventana de la app: corrige el botón «Guardar esta ubicación» sobre la barra de gestos de Samsung."
        )
    ),
    ChangelogRelease(
        version = "v1.2.1",
        date = "27 dic 2026",
        highlights = listOf(
            "Mapa nativo con osmdroid (reemplaza WebView/CDN): carga rápida y confiable de calles y vista Satélite en 1 toque, con círculo real del radio en metros.",
            "Ajuste de barras del sistema (navigationBarsPadding / statusBarsPadding) en el selector de mapa para que el botón «Guardar esta ubicación» quede completamente visible en Samsung."
        )
    ),
    ChangelogRelease(
        version = "v1.2.0",
        date = "27 dic 2026",
        highlights = listOf(
            "Selector visual de mapa interactivo dentro de SimShift: busca cualquier lugar/dirección, toca o arrastra el pin y visualiza el círculo real del radio de tu zona sin escribir coordenadas.",
            "Integración directa con Google Maps: abre Maps o comparte cualquier pin (Compartir → SimShift), con resolución automática de enlaces cortos maps.app.goo.gl.",
            "Notificaciones limpias: se eliminó por completo la notificación fija de monitoreo; ahora SimShift trabaja en silencio (geocercas hardware + AlarmManager) y solo avisa cuando cambia de red móvil."
        )
    ),
    ChangelogRelease(
        version = "v1.1.2",
        date = "26 dic 2026",
        highlights = listOf(
            "Corrección del botón «Autorizar» de Shizuku: ahora detecta correctamente cuando la app de Shizuku no está instalada (aunque quede un proceso residual en RAM) y abre directamente la descarga de Shizuku-Next o la app de Shizuku con aviso claro.",
            "Botones «Instalar Shizuku-Next» y «Opciones / Guía Shizuku» siempre visibles directamente en la tarjeta de Motores y permisos de Inicio.",
            "Mejor contraste visual entre la SIM de datos activa y la inactiva en los botones rápidos de Inicio."
        )
    ),
    ChangelogRelease(
        version = "v1.1.1",
        date = "26 dic 2026",
        highlights = listOf(
            "Instalación directa de Shizuku-Next (APK oficial con Watchdog y auto-inicio sin root) desde la app, manteniendo SimShift libre de permisos bloqueados por Google Play Protect.",
            "Detección de versión de Shizuku instalada (avisa si tienes la versión 13.5.4 de Play Store y ofrece acceso en 1 toque a Info de App).",
            "Checklist en vivo y Estabilizador ADB en 1 toque para Samsung One UI (otorga WRITE_SECURE_SETTINGS a Shizuku y excluye Shizuku/SimShift de Doze)."
        )
    ),
    ChangelogRelease(
        version = "v1.1.0",
        date = "26 dic 2026",
        highlights = listOf(
            "Soporte multi-lugar: ahora puedes agregar múltiples lugares (Trabajo, Oficina 2, Casa, Planta, etc.) con botón «+ Agregar lugar».",
            "Reglas independientes por cada área: elige su propia SIM de datos destino, geocerca GPS y radio, redes Wi-Fi (conectado o por cercanía), horario/días y prioridad.",
            "SIM por defecto fuera de todos los lugares (p. ej. tu eSIM personal) y diagnóstico en vivo con estado y distancia a cada área."
        )
    ),
    ChangelogRelease(
        version = "v1.0.1",
        date = "26 dic 2026",
        highlights = listOf(
            "Compatibilidad total con Google Play Protect: se eliminó BIND_ACCESSIBILITY_SERVICE del manifiesto para instalar el APK directamente sin bloqueos."
        )
    ),
    ChangelogRelease(
        version = "v1.0.0",
        date = "26 dic 2026",
        highlights = listOf(
            "Lanzamiento inicial de SimShift: geocerca GPS, detección de Wi-Fi cercano/conectado, horarios opcionales, filtro anti-rebote, Quick Tile y diseño homologado con SimWall y Shakely."
        )
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutChangelogSheet(
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SwapHoriz,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(12.dp)
                            .size(26.dp)
                    )
                }
                Column {
                    Text(
                        text = "SimShift",
                        style = MaterialTheme.typography.headlineSmall
                    )
                    Text(
                        text = "$SIMSHIFT_VERSION_LABEL • $SIMSHIFT_RELEASE_DATE",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Creada por betitogc2 • Desarrollada con IA",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "100% local y privada. Tu ubicación y configuración nunca salen de tu teléfono.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Historial de cambios",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            SimShiftChangelog.forEachIndexed { idx, release ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = release.version,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = release.date,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    release.highlights.forEach { bullet ->
                        Text(
                            text = "• $bullet",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShizukuGuideSheet(
    health: EngineHealthState,
    onDownloadShizukuNext: () -> Unit,
    onOpenShizuku: () -> Unit,
    onOpenShizukuAppInfo: () -> Unit,
    onOpenDevSettings: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onOptimizeSamsungStability: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sem = AppTheme.semantic

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = "Instalar y estabilizar Shizuku",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = health.shizukuVersionName?.let { "Instalado: v$it • ${health.shizukuStatus.label}" }
                            ?: "Shizuku-Next permite auto-inicio y Watchdog en Samsung sin root",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Legacy Play Store Shizuku warning
            if (health.isLegacyPlayStoreShizuku) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = sem.warningContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Versión de Play Store detectada (v${health.shizukuVersionName})",
                            style = MaterialTheme.typography.titleSmall,
                            color = sem.onWarningContainer
                        )
                        Text(
                            text = "Esta versión no incluye Watchdog ni inicio automático sin root. Para cambiar a Shizuku-Next, desinstala primero el Shizuku viejo (toca «Info de Shizuku») y luego pulsa «Descargar Shizuku-Next».",
                            style = MaterialTheme.typography.bodySmall,
                            color = sem.onWarningContainer
                        )
                    }
                }
            }

            // Direct 1-tap APK Download for Shizuku-Next
            Button(
                onClick = onDownloadShizukuNext,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Descargar e instalar Shizuku-Next (APK)")
            }

            // 1-tap Stability Optimizer via Shizuku when running
            if (health.shizukuStatus == ShizukuStatus.READY) {
                FilledTonalButton(
                    onClick = onOptimizeSamsungStability,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Optimizar auto-inicio y batería vía Shizuku")
                }
            }

            // Live Samsung Anti-Drop Checklist
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Checklist anti-caídas en Samsung One UI",
                        style = MaterialTheme.typography.titleSmall
                    )
                    ChecklistItem(
                        ok = health.usbDebuggingEnabled,
                        text = "Depuración USB encendida (evita que Shizuku muera al salir del Wi-Fi)."
                    )
                    ChecklistItem(
                        ok = health.adbTimeoutDisabled,
                        text = "«Deshabilitar tiempo de espera de autorización de ADB» activado."
                    )
                    ChecklistItem(
                        ok = health.shizukuVersionName != null && !health.isLegacyPlayStoreShizuku,
                        text = "Usar Shizuku-Next (Watchdog + modo TCP + auto-inicio en Wi-Fi confiable)."
                    )
                    Text(
                        text = "• En Opciones de desarrollador fija «Configuración predeterminada de USB» en «Solo carga» y pon Shizuku en Batería → «Sin restricciones».",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenShizuku,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Abrir Shizuku")
                }
                OutlinedButton(
                    onClick = onOpenDevSettings,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Desarrollador")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (health.shizukuVersionName != null) {
                    OutlinedButton(
                        onClick = onOpenShizukuAppInfo,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Info / Batería Shizuku")
                    }
                }
                FilledTonalButton(
                    onClick = {
                        onRequestShizukuPermission()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Autorizar SimShift")
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ChecklistItem(ok: Boolean, text: String) {
    val sem = AppTheme.semantic
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (ok) sem.success else sem.warning,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
