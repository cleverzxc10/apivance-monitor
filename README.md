<p align="center">
  <img src="docs/img/apivance-logo.png" alt="Logotipo de ApiVance Monitor" width="160">
</p>

<h1 align="center">ApiVance Monitor</h1>

<p align="center">
  Sistema IoT de monitoreo no invasivo de colmenas con <b>ESP32-S3</b>, <b>Supabase</b> y una aplicación <b>Android</b>.<br>
  Proyecto APIVANCE · Taller de Innovación Tecnológica · Universidad Nacional de Juliaca (2026-II)
</p>

<p align="center">
  <a href="https://github.com/cleverzxc10/apivance-monitor/releases/latest"><b>⬇ Descargar el APK (v1.0.0)</b></a> ·
  <a href="docs/informe/Informe_ApiVance_Monitor.pdf">Informe del proyecto (PDF)</a> ·
  <a href="docs/informe/APIVANCE_Presentacion.pptx">Presentación</a> ·
  <a href="docs/entrega/Codigo_y_APK_ApiVance_Monitor.pdf">Código y APK (documento de entrega)</a>
</p>

---

## Descripción

ApiVance Monitor permite saber qué ocurre dentro de una colmena **sin abrirla**. Un nodo con ESP32-S3 instalado en la colmena mide cada 2 segundos la temperatura y la humedad de la cámara de cría y del alza, el peso, la vibración y el sonido. Envía los datos por Wi-Fi a Supabase, guarda una muestra completa cada 120 segundos y la aplicación Android los muestra en tiempo real, con historial, gráficos, indicadores y alertas.

## Funcionalidades principales

| Módulo | Qué ofrece |
|---|---|
| **Panel** | Estado general, conexiones (ESP32-S3, Wi-Fi, nube, registro), alertas activas, KPIs de 24 h y sensores en vivo con mini gráficas |
| **Colmena** | Estetoscopio digital (audio en vivo de cría y piquera, en red local o por Internet), reducción de interferencias, clasificador de sonidos YAMNet en el teléfono, diagnóstico y datos técnicos |
| **Historial y análisis** | Consultas por periodo (1 h, 24 h, 7 d, 30 d o rango), agrupación por hora/día/semana/mes, gráficos de línea/área/barras interactivos, comparación con el periodo anterior, KPIs, tendencias, valores inusuales, resúmenes y exportación a **CSV y Excel** |
| **Ajustes** | Intervalo de registro (30 s a 60 min, 120 s por defecto), límites de alerta por variable, notificaciones y tema claro/oscuro |
| **Firmware** | Lectura de 7 sensores, registro histórico con búfer de 48 h ante cortes de red, audio comprimido IMA-ADPCM bajo demanda, calibración del peso en NVS |

## Arquitectura

```text
Sensores ──► ESP32-S3 ──Wi-Fi/HTTPS──► Supabase (Edge Functions + PostgreSQL + Realtime) ──WSS──► App Android
 SHT31 ×2     FreeRTOS                  bee-ingest · bee-history · bee-audio · bee-live
 HX711 + 4 celdas · ADXL345 · INMP441 ×2
```

| Capa | Tecnología |
|---|---|
| Firmware | C++ (Arduino sobre FreeRTOS), PlatformIO, ArduinoJson, Adafruit SHT31/ADXL345 |
| Backend | Supabase: PostgreSQL con RLS, Edge Functions en TypeScript (Deno), Realtime |
| Aplicación | Kotlin, Jetpack Compose (Material 3), OkHttp (WebSocket), TensorFlow Lite (YAMNet) |

## Estructura del repositorio

```text
apivance-monitor/
├── android/                 Aplicación Android (Gradle, Kotlin, Compose)
│   ├── app/src/main/        Código fuente (paquete com.apivance.monitor) y recursos
│   ├── app/src/test/        Pruebas unitarias (27)
│   ├── bee.local.properties.example   Plantilla de conexión con Supabase
│   └── keystore.properties.example    Plantilla de firma de la versión release
├── src/, include/           Firmware del ESP32-S3
├── platformio.ini           Configuración de PlatformIO
├── supabase/                Migraciones SQL, Edge Functions y pruebas del backend
├── config/                  telemetry.example.json (plantilla de la configuración privada)
├── calibration/             Respaldo del perfil de calibración del peso
├── tools/                   configure_telemetry.py, cambiar_wifi.py y herramientas de análisis acústico
└── docs/                    Conexiones, calibración, notas técnicas, informe y presentación
```

## Requisitos

**Para usar la aplicación**
- Teléfono o tablet con **Android 8.0 (API 26) o superior** y conexión a Internet.
- Un nodo ESP32-S3 con el firmware del proyecto, registrado en el backend de Supabase.

**Para compilar el proyecto**
- [Android Studio](https://developer.android.com/studio) reciente o JDK 17+ con el SDK de Android 36.
- [PlatformIO](https://platformio.org/) (Python 3) para el firmware.
- [Supabase CLI](https://supabase.com/docs/guides/cli) para desplegar el backend (opcional).

## Instalar el APK

1. Descarga `ApiVance-Monitor-v1.0.0.apk` desde la [última Release](https://github.com/cleverzxc10/apivance-monitor/releases/latest).
2. En el teléfono, abre el archivo descargado. Si Android lo pide, permite **instalar apps de origen desconocido** para el navegador o el gestor de archivos.
3. Pulsa **Instalar** y luego **Abrir**. La versión publicada ya está vinculada a la colmena del proyecto (Colmena 01).
4. En Android 13 o superior, acepta el permiso de notificaciones si quieres recibir alertas.

> Instalación por cable o Wi-Fi con ADB: `adb install ApiVance-Monitor-v1.0.0.apk`

## Configuración

Ningún secreto se guarda en el repositorio. Cada instalación propia necesita su archivo de configuración local:

1. **Supabase** — crea un proyecto, aplica las migraciones de `supabase/migrations/` y despliega las funciones:
   ```bash
   supabase link --project-ref <PROJECT_REF>
   supabase db push
   supabase functions deploy bee-ingest bee-live bee-history bee-audio bee-release
   ```
   Registra el dispositivo en la tabla `bee_devices` con los hashes SHA-256 de sus capacidades de escritura (ESP32) y lectura (app).
2. **Configuración privada** — copia `config/telemetry.example.json` a `.secrets/bee.local.json`, completa Wi-Fi, URL, clave publicable, `device_id` y las dos capacidades, y genera los archivos del firmware y de Android:
   ```bash
   python tools/configure_telemetry.py
   ```
   Esto crea `.secrets/firmware_secrets.h` y `android/bee.local.properties` (ambos ignorados por Git). También puedes copiar `android/bee.local.properties.example` y editarlo a mano.
3. **Firmware** — conecta el ESP32-S3 por USB y carga el firmware:
   ```bash
   pio run -t upload
   pio device monitor        # 115200 baudios
   ```
   Para cambiar de red Wi-Fi sin recompilar, escribe en el monitor serie `wifi <SSID> <CONTRASEÑA>` (o usa `tools/cambiar_wifi.py`). El cableado está en [docs/CONEXIONES.md](docs/CONEXIONES.md) y la calibración del peso en [docs/CALIBRACION.md](docs/CALIBRACION.md).

## Abrir y ejecutar el código fuente

1. Clona el repositorio:
   ```bash
   git clone https://github.com/cleverzxc10/apivance-monitor.git
   cd apivance-monitor
   ```
2. Abre la carpeta `android/` en Android Studio y espera la sincronización de Gradle.
3. Crea `android/bee.local.properties` (paso 2 de Configuración) y ejecuta la configuración **app** en un dispositivo o emulador.

Desde la línea de comandos:

```bash
cd android
./gradlew assembleDebug          # APK de desarrollo
./gradlew testDebugUnitTest      # 27 pruebas unitarias
./gradlew lintRelease            # análisis estático
./gradlew assembleRelease        # APK firmado (requiere android/keystore.properties)
```

Para firmar tu propia versión release copia `android/keystore.properties.example` a `android/keystore.properties` y apunta a tu keystore.

## Datos y privacidad

- Las tablas de Supabase solo son accesibles por el rol de servicio (RLS). El ESP32 y la app usan capacidades distintas de escritura y lectura, guardadas como hash SHA-256 en el servidor.
- El APK publicado incluye la capacidad **de solo lectura** de la colmena del proyecto, para que funcione al instalarlo. La capacidad de escritura del ESP32, las contraseñas Wi-Fi y la clave de servicio de Supabase **no** forman parte del repositorio ni del APK.

## Limitaciones conocidas

- La calibración del peso es provisional y el HX711 mostró lecturas saturadas en las últimas pruebas.
- El búfer histórico de 48 h cubre cortes de red, no cortes de alimentación.
- Los rangos biológicos usados en las interpretaciones son hipótesis de trabajo, no reglas diagnósticas validadas.

Más detalles en [docs/NOTAS_TECNICAS.md](docs/NOTAS_TECNICAS.md) y en el [informe](docs/informe/Informe_ApiVance_Monitor.pdf).

## Equipo

Hinojosa Apaza Jhon Yossep · Larico Ccaso Ronal Abelin · Huacani Diaz Yhon Alvaro · Flores Torres Héctor Carlos · Mamani Huallpa Clever Nandor · Huaracallo Sucari Jhon Alex

Docente: Mgtr. Zulma Santos Ventura — Escuela Profesional de Ingeniería de Sistemas y Desarrollo de Software, Universidad Nacional de Juliaca.
