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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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

const val SIMSHIFT_VERSION_LABEL = "v1.1.0"
const val SIMSHIFT_RELEASE_DATE = "26 dic 2026"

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
            "Soporte multi-lugar: ahora puedes agregar múltiples lugares (Trabajo, Oficina 2, Casa, Planta, etc.) con botón «+ Agregar lugar».",
            "Reglas independientes por cada área: elige su propia SIM de datos destino, geocerca GPS y radio, redes Wi-Fi (conectado o por cercanía), horario/días y prioridad.",
            "SIM por defecto fuera de todos los lugares (p. ej. tu eSIM personal) y diagnóstico en vivo con estado y distancia a cada área."
        )
    ),
    ChangelogRelease(
        version = "v1.0.1",
        date = "26 dic 2026",
        highlights = listOf(
            "Compatibilidad total con Google Play Protect (Protección avanzada contra fraudes en México y Latinoamérica): se eliminó el permiso BIND_ACCESSIBILITY_SERVICE del manifiesto para instalar el APK directamente sin bloqueos.",
            "Cambio silencioso con pantalla apagada mediante Shizuku + notificación prioritaria en 1 toque al Administrador de SIM de Samsung y Quick Settings Tile como respaldo."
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
    onOpenShizuku: () -> Unit,
    onOpenDevSettings: () -> Unit,
    onRequestShizukuPermission: () -> Unit,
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
                        text = "Activar Shizuku en Samsung (sin root)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Permite cambiar la SIM de datos incluso con la pantalla apagada",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val steps = listOf(
                "1. Instala Shizuku desde Play Store (gratis y de código abierto).",
                "2. En tu Samsung ve a Ajustes → Acerca del teléfono → Información de software y toca 7 veces «Número de compilación» para activar Opciones de desarrollador.",
                "3. Conéctate a cualquier Wi-Fi, abre Shizuku → «Emparejamiento» → abre Opciones de desarrollador → activa «Depuración inalámbrica» → toca «Vincular dispositivo con código» e ingresa el código en la notificación de Shizuku.",
                "4. Vuelve a Shizuku y toca «Iniciar». En ~3 segundos verás «Shizuku se está ejecutando».",
                "5. Regresa a SimShift y pulsa «Autorizar Shizuku». ¡Listo! (Solo necesitas repetir el paso 4 si reinicias el celular)."
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    steps.forEach { step ->
                        Text(
                            text = step,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenShizuku,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Abrir Shizuku")
                }
                OutlinedButton(
                    onClick = onOpenDevSettings,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Desarrollador")
                }
            }

            Button(
                onClick = {
                    onRequestShizukuPermission()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Autorizar SimShift en Shizuku")
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
