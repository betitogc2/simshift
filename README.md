# SimShift — Cambio Automático de Datos SIM Física ↔ eSIM por Ubicación

Aplicación nativa de Android (**Kotlin + Jetpack Compose / Material 3**) diseñada especialmente para teléfonos **Samsung Galaxy Dual-SIM / eSIM** (y cualquier Android 10–16) que cambia automáticamente qué línea usa **Internet / datos móviles** según tu ubicación, redes Wi-Fi cercanas y horario laboral.

> **Creada por `betitogc2` • Desarrollada con IA**

## Descargar última versión (APK)

- **Descarga directa (`v1.1.0`):** **[Descargar `SimShift-v1.1.0-release.apk`](https://github.com/betitogc2/simshift/raw/main/releases/SimShift-v1.1.0-release.apk)**
- **Notas de la versión:** [GitHub Releases (`v1.1.0`)](https://github.com/betitogc2/simshift/releases/latest)

## ¿Por qué existe SimShift?

En Android, cambiar la SIM predeterminada de datos móviles (`ISub.setDefaultDataSubId`) requiere el permiso privilegiado del sistema `MODIFY_PHONE_STATE`, por lo que ni las apps normales ni **Modos y Rutinas de Samsung** permiten automatizar este cambio.

**SimShift** resuelve esto sin necesidad de **root** y **sin pedir permisos restringidos por Google Play Protect** (sin Accesibilidad ni SMS):

1. **Motor automático — Shizuku (100% silencioso, funciona con pantalla apagada y bloqueada):** utiliza el servicio local de Shizuku (iniciado vía *Depuración inalámbrica* en menos de 1 minuto, sin PC ni root) para invocar directamente `ISub.setDefaultDataSubId` e `ITelephony.setDataEnabledForReason`, exactamente igual que Ajustes del sistema.
2. **Respaldo instantáneo — Notificación en 1 toque + Quick Tile:** si Shizuku se detiene tras reiniciar el teléfono, SimShift te avisa y abre en 1 toque el *Administrador de SIM* de Samsung (además del botón **Datos SIM** en el panel rápido).

## Características principales

- **Múltiples lugares con reglas independientes (`ZoneRule`):** agrega todos los lugares que necesites (*Trabajo*, *Oficina 2*, *Planta*, *Casa*, etc.) y define para cada área su **SIM de datos destino**, su **geocerca GPS y radio**, sus **redes Wi-Fi** (conectado o solo en alcance), su **horario y días** y su **prioridad**.
- **SIM por defecto fuera de zonas:** cuando sales de todos tus lugares configurados, SimShift cambia automáticamente a tu línea por defecto (p. ej. tu **eSIM personal**).
- **Detección automática Dual-SIM / eSIM (`SimInspector`):** identifica `SubscriptionInfo.isEmbedded`, ranura y operadora para configurar rápidamente SIM física y eSIM.
- **Filtro anti-rebote configurable:** evita cambios falsos por deriva de GPS en interiores al entrar o salir de un edificio.
- **Acceso rápido (Quick Settings Tile) y control manual:** agrega el botón **Datos SIM** en el panel rápido de tu Samsung para alternar líneas con un toque (pausa el modo automático 2 horas).
- **Historial y diagnóstico en vivo por área:** muestra la distancia y estado en tiempo real de cada lugar configurado, más el historial detallado de cambios.
- **100% local y privada:** sin cuentas, sin anuncios, sin permiso de Internet ni envío de ubicación a terceros.

## Configuración rápida en Samsung Galaxy (One UI 6 / 7 / 8+)

1. Instala `SimShift-v1.1.0-release.apk` y concede los permisos de **Teléfono**, **Ubicación (Permitir todo el tiempo)**, **Notificaciones** y **Batería sin restricciones**.
2. Instala **Shizuku** desde Play Store, inícialo mediante **Depuración inalámbrica** y toca **Autorizar** en SimShift (la app incluye una guía paso a paso).
3. En la pestaña **Zonas y Reglas**, configura tu primer lugar y usa **Agregar otro lugar** para añadir más áreas con reglas independientes.

## Requisitos técnicos

- **Android mínimo:** Android 10 (API 29)
- **Target / Compile SDK:** Android 16 (API 36)
- **Package ID:** `com.simshift.autosim`

## Compilación

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```
