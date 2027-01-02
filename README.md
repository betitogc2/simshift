# SimShift — Cambio Automático de Datos SIM Física ↔ eSIM por Ubicación

Aplicación nativa de Android (**Kotlin + Jetpack Compose / Material 3**) diseñada especialmente para teléfonos **Samsung Galaxy Dual-SIM / eSIM** (y cualquier Android 10–16) que cambia automáticamente qué línea usa **Internet / datos móviles** según tu ubicación, redes Wi-Fi cercanas y horario laboral.

> **Creada por `betitogc2` • Desarrollada con IA**

## Descargar última versión (APK)

- **Descarga directa (`v1.3.0`):** **[Descargar `SimShift-v1.3.0-release.apk`](https://github.com/betitogc2/simshift/raw/main/releases/SimShift-v1.3.0-release.apk)**
- **Notas de la versión:** [GitHub Releases (`v1.3.0`)](https://github.com/betitogc2/simshift/releases/latest)

## ¿Por qué existe SimShift?

En Android, cambiar la SIM predeterminada de datos móviles (`ISub.setDefaultDataSubId`) requiere el permiso privilegiado del sistema `MODIFY_PHONE_STATE`, por lo que ni las apps normales ni **Modos y Rutinas de Samsung** permiten automatizar este cambio.

**SimShift** resuelve esto sin necesidad de **root** y **sin pedir permisos restringidos por Google Play Protect** (sin Accesibilidad, sin SMS y sin `REQUEST_INSTALL_PACKAGES`):

1. **Motor automático — Shizuku / Shizuku-Next (100% silencioso, pantalla apagada):** utiliza el servicio local de Shizuku (descargable directamente desde la app, iniciado vía *Depuración inalámbrica* sin PC ni root) para invocar directamente `ISub.setDefaultDataSubId` e `ITelephony.setDataEnabledForReason`.
2. **Monitoreo silencioso sin notificación fija:** usa geocercas hardware + `AlarmManager` para zonas sin dejar notificaciones permanentes; solo avisa cuando realmente cambia tu red móvil. Si activas reglas por aplicación, usa un monitor ligero que solo revisa con la pantalla encendida.
3. **Estabilizador ADB para Samsung One UI:** verifica en vivo *Depuración USB* y *Sin caducidad ADB*, detecta versiones antiguas y ofrece optimización en 1 toque vía Shizuku (`WRITE_SECURE_SETTINGS` + exclusión Doze).

## Características principales

- **Cambio por aplicación (ej. Microsoft Teams → SIM 1):** asigna apps específicas a una SIM de datos con prioridad sobre la ubicación, protección contra cortes en llamadas VoIP/reuniones y tiempo de permanencia configurable al salir de la app.
- **Botón en el Panel rápido de Samsung (Activar / Desactivar):** agrega el botón **SimShift** directamente a tus accesos rápidos en 1 toque para activar o desactivar toda la automatización sin abrir la app (además del botón **Datos SIM** para alternar líneas manualmente).
- **Mapa interactivo + Google Maps:** elige cualquier lugar tocando o arrastrando el pin en el mapa (OpenStreetMap + Esri Satélite, con buscador de direcciones y círculo real del radio de geocerca) o comparte un pin directo desde **Google Maps → Compartir → SimShift**.
- **Múltiples lugares con reglas independientes (`ZoneRule`):** agrega todos los lugares que necesites (*Trabajo*, *Oficina 2*, *Planta*, *Casa*, etc.) y define para cada área su **SIM de datos destino**, su **geocerca GPS y radio**, sus **redes Wi-Fi** (conectado o solo en alcance), su **horario y días** y su **prioridad**.
- **SIM por defecto fuera de zonas:** cuando sales de todos tus lugares configurados, SimShift cambia automáticamente a tu línea por defecto (p. ej. tu **eSIM personal**).
- **Instalador directo de Shizuku-Next y checklist Samsung:** descarga el APK más reciente de Shizuku-Next en 1 toque desde la app y valida tu configuración anti-caídas ADB.
- **Detección automática Dual-SIM / eSIM (`SimInspector`):** identifica `SubscriptionInfo.isEmbedded`, ranura y operadora para configurar rápidamente SIM física y eSIM.
- **Filtro anti-rebote configurable:** evita cambios falsos por deriva de GPS en interiores al entrar o salir de un edificio.
- **Historial y diagnóstico en vivo por área:** muestra la distancia y estado en tiempo real de cada lugar configurado, más el historial detallado de cambios.

## Configuración rápida en Samsung Galaxy (One UI 6 / 7 / 8+)

1. Instala `SimShift-v1.3.0-release.apk` y concede los permisos de **Teléfono**, **Ubicación (Permitir todo el tiempo)**, **Notificaciones** y **Batería sin restricciones**.
2. En **Inicio → Motores y permisos**, toca **Instalar Shizuku-Next**, emparéjalo por *Depuración inalámbrica* y autoriza SimShift.
3. En **Zonas**, toca **Elegir punto en el mapa** (o comparte un pin desde Google Maps); en **Apps**, agrega apps como **Microsoft Teams**; y en **Inicio**, toca **Agregar botón al panel rápido** para activar/desactivar SimShift desde tus accesos rápidos.

## Requisitos técnicos

- **Android mínimo:** Android 10 (API 29)
- **Target / Compile SDK:** Android 16 (API 36)
- **Package ID:** `com.simshift.autosim`

## Compilación

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```
