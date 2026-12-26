# SimShift — Cambio Automático de Datos SIM Física ↔ eSIM por Ubicación

Aplicación nativa de Android (**Kotlin + Jetpack Compose / Material 3**) diseñada especialmente para teléfonos **Samsung Galaxy Dual-SIM / eSIM** (y cualquier Android 10–16) que cambia automáticamente qué línea usa **Internet / datos móviles** según tu ubicación, redes Wi-Fi cercanas y horario laboral.

> **Creada por `betitogc2` • Desarrollada con IA**

## Descargar última versión (APK)

- **Descarga directa (`v1.0.0`):** **[Descargar `SimShift-v1.0.0-release.apk`](https://github.com/betitogc2/simshift/raw/main/releases/SimShift-v1.0.0-release.apk)**
- **Notas de la versión:** [GitHub Releases (`v1.0.0`)](https://github.com/betitogc2/simshift/releases/latest)

## ¿Por qué existe SimShift?

En Android, cambiar la SIM predeterminada de datos móviles (`ISub.setDefaultDataSubId`) requiere el permiso privilegiado del sistema `MODIFY_PHONE_STATE`, por lo que ni las apps normales ni **Modos y Rutinas de Samsung** permiten automatizar este cambio.

**SimShift** resuelve esto sin necesidad de **root** mediante un **motor híbrido**:

1. **Motor principal — Shizuku (100% silencioso, funciona con pantalla apagada y bloqueada):** utiliza el servicio local de Shizuku (iniciado vía *Depuración inalámbrica* en menos de 1 minuto, sin PC ni root) para invocar directamente `ISub.setDefaultDataSubId` e `ITelephony.setDataEnabledForReason`, exactamente igual que Ajustes del sistema.
2. **Motor de respaldo — Servicio de Accesibilidad One UI:** si Shizuku se detiene al reiniciar el teléfono (o si prefieres no instalar Shizuku), SimShift abre el *Administrador de SIM* de Samsung y aplica el cambio en cuanto desbloqueas la pantalla.
3. **Respaldo inmediato — Notificación con acción directa:** si ningún motor automático está disponible en ese instante, envía una notificación prioritaria con acceso en 1 toque al Administrador de SIM y botón de reintento.

## Características principales

- **Detección automática Dual-SIM / eSIM (`SimInspector`):** identifica `SubscriptionInfo.isEmbedded`, ranura y operadora para asignar por defecto tu **SIM física** al Trabajo y tu **eSIM** como Personal.
- **Geocerca GPS de bajo consumo:** fija tu oficina con un toque (*Usar mi ubicación actual*) o pegando coordenadas / enlaces de Google Maps, con radio ajustable (`80 m` – `1500 m`) y **filtro anti-rebote** configurable para evitar cambios por deriva de GPS en interiores.
- **Detección de Wi-Fi del trabajo (conectado o solo en alcance):** incluso si **no te conectas** al Wi-Fi de la oficina porque navegas con los datos de tu SIM física, SimShift puede detectar la presencia del SSID laboral cercano para reforzar la precisión.
- **Horarios laborales opcionales:** restringe la detección laboral a tus días y horas de trabajo (incluyendo turnos nocturnos) o combina zona + horario.
- **Acceso rápido (Quick Settings Tile) y control manual:** agrega el botón **Datos SIM** en el panel rápido de tu Samsung para alternar líneas con un toque (pausa el modo automático 2 horas para que la geocerca no revierta tu decisión).
- **Historial y diagnóstico en vivo:** registra cada cambio con hora, línea origen → destino, motivo, motor usado y métricas de telefonía/GPS.
- **100% local y privada:** sin cuentas, sin anuncios, sin permiso de Internet ni envío de ubicación a terceros.

## Configuración rápida en Samsung Galaxy (One UI 6 / 7 / 8+)

1. Instala `SimShift-v1.0.0-release.apk` y concede los permisos de **Teléfono**, **Ubicación (Permitir todo el tiempo)**, **Notificaciones** y **Batería sin restricciones**.
2. *(Recomendado para cambio silencioso con pantalla apagada)* Instala **Shizuku** desde Play Store, inícialo mediante **Depuración inalámbrica** y toca **Autorizar** en SimShift (la app incluye una guía paso a paso).
3. *(Opcional)* Activa **SimShift — Respaldo automático de SIM** en *Ajustes → Accesibilidad → Aplicaciones instaladas* como respaldo automático en caso de reinicio.
4. En la pestaña **Zona y Reglas**, estando en tu oficina toca **Usar mi ubicación actual como Trabajo** (o pega las coordenadas desde Google Maps).

## Requisitos técnicos

- **Android mínimo:** Android 10 (API 29)
- **Target / Compile SDK:** Android 16 (API 36)
- **Package ID:** `com.simshift.autosim`

## Compilación

```bash
./gradlew testDebugUnitTest
./gradlew assembleRelease
```
