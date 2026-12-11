<p align="center">
  <img src="docs/img/apivance-logo.png" alt="Logotipo de ApiVance Monitor" width="140">
</p>

<h1 align="center">ApiVance Monitor</h1>

<p align="center">
  <b>Monitorea tu colmena sin abrirla.</b><br>
  Nodo IoT con ESP32-S3 + Supabase + aplicación Android.
</p>

<p align="center">
  <a href="https://github.com/cleverzxc10/apivance-monitor/releases/latest"><img alt="Versión" src="https://img.shields.io/github/v/release/cleverzxc10/apivance-monitor?label=versi%C3%B3n&color=C77700"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white">
  <img alt="ESP32-S3" src="https://img.shields.io/badge/ESP32--S3-PlatformIO-E7352C?logo=espressif&logoColor=white">
  <img alt="Supabase" src="https://img.shields.io/badge/backend-Supabase-3FCF8E?logo=supabase&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white">
</p>

<p align="center">
  <a href="https://github.com/cleverzxc10/apivance-monitor/releases/download/v1.0.0/ApiVance-Monitor-v1.0.0.apk"><b>⬇ Descargar APK v1.0.0</b></a>
  &nbsp;·&nbsp; <a href="docs/entrega/Codigo_y_APK_ApiVance_Monitor.pdf">Guía rápida (PDF)</a>
  &nbsp;·&nbsp; <a href="docs/informe/Informe_ApiVance_Monitor.pdf">Informe</a>
  &nbsp;·&nbsp; <a href="docs/informe/APIVANCE_Presentacion.pptx">Presentación</a>
</p>

<p align="center">
  <img src="docs/img/capturas/panel.jpg" width="200" alt="Panel">
  <img src="docs/img/capturas/colmena.jpg" width="200" alt="Colmena: estetoscopio digital">
  <img src="docs/img/capturas/historial.jpg" width="200" alt="Historial y análisis">
  <img src="docs/img/capturas/ajustes.jpg" width="200" alt="Ajustes">
</p>

---

## Contenido

- [¿Qué es?](#qué-es)
- [Funcionalidades](#funcionalidades)
- [Empezar en 1 minuto](#empezar-en-1-minuto)
- [Cómo funciona](#cómo-funciona)
- [Estructura del repositorio](#estructura-del-repositorio)
- [Compilar y ejecutar el código](#compilar-y-ejecutar-el-código)
- [Montar tu propia instalación](#montar-tu-propia-instalación)
- [Seguridad y privacidad](#seguridad-y-privacidad)
- [Limitaciones conocidas](#limitaciones-conocidas)
- [Equipo](#equipo)

## ¿Qué es?

ApiVance Monitor permite saber qué ocurre dentro de una colmena **sin abrirla ni molestar a las abejas**. Un nodo con ESP32-S3 instalado en la colmena mide cada 2 segundos:

| Variable | Sensor |
|---|---|
| Temperatura y humedad de la cámara de cría y del alza | 2 × SHT31 |
| Peso de la colmena | HX711 + 4 celdas de carga de 50 kg |
| Vibración | ADXL345 |
| Sonido (cría y piquera) | 2 × micrófono INMP441 |

Los datos viajan por Wi-Fi y HTTPS a Supabase. Cada 120 segundos se guarda una muestra completa en la base de datos, y la app Android lo muestra todo en tiempo real.

## Funcionalidades

- **Panel** — estado general de la colmena, conexiones (ESP32-S3, Wi-Fi, nube, registro), alertas activas e indicadores de las últimas 24 h.
- **Colmena** — estetoscopio digital: escucha en vivo la cría y la piquera, en la red local o por Internet, con reducción de interferencias y clasificación de sonidos con IA (YAMNet) en el teléfono.
- **Historial y análisis** — gráficos interactivos por periodo, comparación con el periodo anterior, KPIs, tendencias, valores inusuales y exportación a **CSV y Excel**.
- **Ajustes** — intervalo de registro (30 s a 60 min), límites de alerta por variable, notificaciones y tema claro/oscuro.
- **Firmware robusto** — búfer de 48 h si se cae la red, audio comprimido bajo demanda y calibración del peso guardada en memoria.

## Empezar en 1 minuto

1. Descarga **[ApiVance-Monitor-v1.0.0.apk](https://github.com/cleverzxc10/apivance-monitor/releases/download/v1.0.0/ApiVance-Monitor-v1.0.0.apk)** en un teléfono con **Android 8.0 o superior**.
2. Ábrelo y, si Android lo pide, permite **instalar apps de origen desconocido**.
3. Pulsa **Instalar → Abrir**. La app ya está vinculada a la colmena del proyecto (*Colmena 01*), no hay que configurar nada.

> Con ADB: `adb install ApiVance-Monitor-v1.0.0.apk` · Verificación: [SHA-256](https://github.com/cleverzxc10/apivance-monitor/releases/download/v1.0.0/ApiVance-Monitor-v1.0.0.apk.sha256)

## Cómo funciona

```text
 Sensores ──► ESP32-S3 ──Wi-Fi / HTTPS──► Supabase ──WebSocket──► App Android
              (FreeRTOS)                  Edge Functions
                                          PostgreSQL + Realtime
```

| Capa | Tecnología |
|---|---|
| Firmware | C++ (Arduino sobre FreeRTOS) con PlatformIO |
| Backend | Supabase: PostgreSQL con RLS, Edge Functions en TypeScript (Deno) y Realtime |
| App | Kotlin, Jetpack Compose (Material 3), OkHttp y TensorFlow Lite |

## Estructura del repositorio

```text
apivance-monitor/
├── android/        App Android (Kotlin + Compose) y sus 27 pruebas unitarias
├── src/, include/  Firmware del ESP32-S3 (platformio.ini en la raíz)
├── supabase/       Migraciones SQL y Edge Functions
├── config/         Plantilla de configuración privada (telemetry.example.json)
├── tools/          Scripts de configuración, cambio de Wi-Fi y análisis de audio
├── calibration/    Respaldo de la calibración del peso
└── docs/           Conexiones, calibración, notas técnicas, informe y presentación
```

## Compilar y ejecutar el código

**Requisitos:** [Android Studio](https://developer.android.com/studio) (o JDK 17+ y SDK de Android 36).

```bash
git clone https://github.com/cleverzxc10/apivance-monitor.git
cd apivance-monitor/android
cp bee.local.properties.example bee.local.properties   # completa URL, clave y capacidad de lectura
./gradlew assembleDebug          # genera el APK de desarrollo
./gradlew testDebugUnitTest      # ejecuta las pruebas
```

O abre la carpeta `android/` en Android Studio y pulsa **Run**.

<details>
<summary>APK firmado (release)</summary>

Copia `android/keystore.properties.example` a `android/keystore.properties`, apunta a tu keystore y ejecuta `./gradlew assembleRelease`.
</details>

## Montar tu propia instalación

Para usar tu propio nodo y tu propio backend. Necesitas además [PlatformIO](https://platformio.org/) y [Supabase CLI](https://supabase.com/docs/guides/cli).

1. **Hardware** — arma el nodo según [docs/CONEXIONES.md](docs/CONEXIONES.md).
2. **Backend** — crea un proyecto en Supabase y despliega:
   ```bash
   supabase link --project-ref <PROJECT_REF>
   supabase db push
   supabase functions deploy bee-ingest bee-live bee-history bee-audio bee-release
   ```
   Registra tu dispositivo en la tabla `bee_devices` con los hashes SHA-256 de sus capacidades de escritura (ESP32) y lectura (app).
3. **Configuración privada** — copia `config/telemetry.example.json` a `.secrets/bee.local.json`, complétalo y ejecuta:
   ```bash
   python tools/configure_telemetry.py
   ```
   Genera la configuración del firmware y de la app (ambas fuera de Git).
4. **Firmware** — conecta el ESP32-S3 por USB:
   ```bash
   pio run -t upload
   pio device monitor   # 115200 baudios
   ```
   Para cambiar de Wi-Fi sin recompilar escribe `wifi <SSID> <CONTRASEÑA>` en el monitor serie.
5. **Calibra el peso** con [docs/CALIBRACION.md](docs/CALIBRACION.md).

## Seguridad y privacidad

- El repositorio **no contiene** contraseñas, tokens de escritura ni claves de servicio; solo plantillas `*.example`.
- Las tablas solo son accesibles desde el servidor (RLS). El ESP32 y la app usan capacidades separadas de escritura y lectura, guardadas como hash.
- El APK publicado incluye únicamente la capacidad **de lectura** de la colmena del proyecto.

## Limitaciones conocidas

- La calibración del peso es provisional.
- El búfer de 48 h cubre cortes de red, no cortes de energía.
- Los rangos biológicos de las alertas son orientativos; ajústalos a tu colmena.

Más detalles técnicos en [docs/NOTAS_TECNICAS.md](docs/NOTAS_TECNICAS.md).

## Equipo

Proyecto **APIVANCE** — Taller de Innovación Tecnológica, Escuela Profesional de Ingeniería de Sistemas y Desarrollo de Software, Universidad Nacional de Juliaca (2026-II).

Hinojosa Apaza Jhon Yossep · Larico Ccaso Ronal Abelin · Huacani Diaz Yhon Alvaro · Flores Torres Héctor Carlos · Mamani Huallpa Clever Nandor · Huaracallo Sucari Jhon Alex

**Docente:** Mgtr. Zulma Santos Ventura
