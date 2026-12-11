# ApiVance Monitor — Notas técnicas y bitácora de desarrollo

> Historial técnico detallado del proyecto. La guía de instalación está en el [README](../README.md).

Estación inteligente basada en ESP32-S3 para observar peso, microclima, sonido y vibración de una colmena. El ESP32 transmite por Wi-Fi a Supabase y la aplicación Android **Apivance** procesa diagnósticos de salud, orfandad de reina y enjambrazón en tiempo real.

**Punto de continuidad — 18 de noviembre de 2026:** firmware de telemetría cargado, proyecto Supabase operativo y la app (v0.1.0) instalada y abierta en el dispositivo Android físico. Se verificó «Datos en vivo» con lecturas reales de todos los grupos de sensores. El pesaje conserva su calibración provisional; los ajustes de precisión y los diagnósticos apícolas quedan para las siguientes etapas.

## Documentación

| Archivo | Contenido |
|---|---|
| [CONEXIONES.md](CONEXIONES.md) | Cableado vigente, protoboard y ubicación de sensores |
| [CALIBRACION.md](CALIBRACION.md) | Perfil provisional, limitaciones y procedimiento de corrección |

Las conexiones se documentan únicamente en CONEXIONES.md. Los parámetros y el estado de calibración se documentan únicamente en CALIBRACION.md y su respaldo JSON.

## Objetivos

1. Advertir posibles eventos de enjambrazón combinando cambios acústicos, vibraciones y pérdida de peso.
2. Seguir la acumulación de reservas mediante la tendencia del peso y apoyar la decisión de cosecha, junto con inspecciones apícolas.
3. Comparar temperatura y humedad entre cámara de cría y alza para estudiar termorregulación y ventilación.

Las bandas acústicas propuestas inicialmente (200–250 Hz frente a 450–550 Hz) y la referencia térmica de cría (34,5–35,5 °C) son hipótesis de trabajo, no reglas diagnósticas validadas. El peso no distingue por sí solo miel, agua, abejas o manipulación.

## Hardware y arquitectura

| Cantidad | Componente | Función |
|---:|---|---|
| 1 | ESP32-S3-WROOM-1 N16R8 | Controlador; 16 MB flash QIO y 8 MB PSRAM OPI |
| 4 | Celdas de carga nominales de 50 kg | Puente de pesaje bajo las cuatro esquinas |
| 1 | HX711 | Conversión del puente de carga |
| 2 | SHT31 | Temperatura y humedad en cría y alza |
| 2 | INMP441 | Audio interior y referencia cerca de la piquera |
| 1 | ADXL345 | Vibración e impactos de la estructura |

Las cuatro celdas suman una capacidad nominal distribuida de 200 kg; la capacidad real de la plataforma y su precisión todavía no están validadas. Ninguna celda debe exceder su carga individual.

```text
Sensores → ESP32-S3 → Wi-Fi 2,4 GHz → HTTPS → Supabase → WSS → Android
```

La primera fase se alimenta por USB de 5 V. El USB sirve para alimentación, programación y diagnóstico; los datos hacia Supabase salen directamente del ESP32 por Wi-Fi, sin un puente de datos en la computadora. Se transmiten las métricas de audio por ventanas, peso, microclima, aceleración, calidad de lectura y marcas de tiempo. Las alertas apícolas todavía no están implementadas.

## Estado al 18 de noviembre de 2026

| Subsistema | Estado |
|---|---|
| ESP32-S3 | Detectado y firmware compilado/cargado durante las pruebas |
| Dos SHT31 | Ambos entregaron temperatura y humedad al ESP32, cada uno en su bus I2C |
| ADXL345 | Comunica con el ESP32; pendiente ajuste de offsets/escala |
| INMP441 | Datos variables en ambos canales; pendiente validación acústica individual |
| Celdas/HX711 | Amarillo central identificado en las cuatro; puente conectado al ESP32, sin saturación y con respuesta a carga |
| Pesaje | Tara y factor provisionales guardados en NVS del ESP32 y respaldados en JSON; persiste deriva, precisión pendiente de validación |
| HX711 en ESP32 | Perfil A64 recuperado tras reiniciar; muestra `kg_PROVISIONALES`, sin `NO_READY` ni saturación en las pruebas |
| Android | la app (v0.1.0) instalada en el dispositivo Android físico; panel conectado a lecturas reales y vista de datos técnicos |
| Wi-Fi y backend | ESP32 conectado a una red Wi-Fi de 2,4 GHz; envíos HTTPS comprobados con HTTP 200; actualización WSS y reconexión automática |

El cableado vigente y su alimentación están definidos en CONEXIONES.md. La presencia de lecturas y la transmisión correcta no equivalen a una validación de precisión de los sensores.

## Desarrollo y comandos

Entorno local: Python 3.13 en `.venv`, PlatformIO Core 6.2, plataforma Espressif32 6.12, framework Arduino para ESP32 y ArduinoJson 7.4.3. Versiones del firmware fijadas en `platformio.ini`; dependencias Android fijadas en sus archivos Gradle.

```bash
cd apivance-monitor
make devices   # Puertos disponibles
make build     # Compilar firmware ESP32
make upload    # Cargar al ESP32; comprobar antes el puerto/dispositivo
make monitor   # Monitor a 115200 baudios; salir con Ctrl+C
make telemetry-config # Regenerar configuraciones privadas para ESP32 y Android
make backend-check    # Validar el contrato de datos del backend
```

El firmware actual utiliza la consola UART mediante CH343, puerto rotulado UART/COM. Cerrar el monitor antes de cargar otro firmware. Los comandos y el perfil de calibración del ESP32 se encuentran en [CALIBRACION.md](CALIBRACION.md).

Archivos principales: `src/main.cpp`, `src/telemetry.cpp`, `include/board_config.h` y `platformio.ini`. `calibration/` conserva el perfil provisional del ESP32; `android/` contiene la aplicación móvil y `supabase/` sus migraciones y funciones.

## Wi-Fi y Supabase

Proyecto [Bee](https://supabase.com/dashboard/project/joplafmjusgdwhmletrv), región São Paulo (`sa-east-1`), plan Free. URL API: `https://joplafmjusgdwhmletrv.supabase.co`. Los identificadores públicos están en `supabase/project.json`.

- El ESP32 lee y publica aproximadamente cada 2 s. Una tarea separada maneja Wi-Fi, sincronización horaria NTP y HTTPS con verificación del certificado GTS Root R4. Si la red se demora, conserva únicamente la muestra más reciente en cola; no acumula ni recupera un historial de desconexiones.
- `bee-ingest` valida una capacidad privada de escritura por dispositivo, verifica el paquete y actualiza `bee_latest_readings`. Rechaza muestras repetidas o fuera de orden dentro del mismo arranque.
- `bee-live` valida una capacidad distinta, de solo lectura. Entrega una instantánea y transmite los cambios de Supabase Realtime por WebSocket seguro. Renueva la conexión periódicamente; Android vuelve a suscribirse automáticamente.
- Las tablas tienen RLS y acceso exclusivo del servidor. Las capacidades de dispositivos y visores se guardan como hashes. La clave `service_role` permanece en las funciones del servidor: no está en el firmware ni en Android.
- Se conserva la última lectura por dispositivo. La gráfica de Android guarda hasta 60 muestras de la sesión; todavía no existe almacenamiento histórico de series.

| Recurso del backend | Función |
|---|---|
| `bee_devices` | Identificador, nombre, habilitación y hashes de las capacidades de acceso |
| `bee_latest_readings` | Último paquete aceptado por dispositivo y hora de recepción |
| RPC `bee_ingest_reading` | Actualización de la última lectura; ejecución permitida solo al servidor |
| `bee-ingest` | Recepción HTTPS de paquetes del ESP32 |
| `bee-live` | Instantánea inicial y retransmisión de cambios por WSS hacia Android |
| `bee-release` / `bee-releases` | Publicación y descarga privada del APK |

El despliegue se conserva en `supabase/migrations/` y `supabase/functions/`. La CLI local es Supabase 3.2.0; las funciones fijan `supabase-js` 2.119.1. Los analizadores de seguridad y rendimiento no reportaron incidencias al verificar este despliegue.

La configuración privada se encuentra en `.secrets/bee.local.json`, excluida del control de versiones y con permisos de acceso del usuario. `tools/configure_telemetry.py` genera `.secrets/firmware_secrets.h` y `android/bee.local.properties`: contraseña Wi-Fi y capacidad de escritura solo para el ESP32; capacidad de lectura solo para Android. La app puede usar cualquier conexión a Internet; no necesita estar en la misma red local del ESP32. Para preparar otro entorno existe `config/telemetry.example.json`; sus capacidades deben registrarse en Supabase antes de usarlas.

El período de 2 s sirve para esta fase experimental: supone unas 1,3 millones de invocaciones de ingesta por 30 días de uso continuo. El plan Free incluye 500 000 invocaciones; antes de operar 24/7 durante un mes se debe optimizar la frecuencia o usar ingesta persistente. No se ha contratado un plan de pago. [Cuotas de Edge Functions](https://supabase.com/docs/guides/functions/pricing).

## Datos transmitidos

Contrato `schema_version = 1`, implementado en `src/telemetry.cpp`, validado por `supabase/functions/_shared/validation.ts` e interpretado por `android/app/src/main/java/com/example/bee/Telemetry.kt`.

| Grupo del paquete | Campos y significado |
|---|---|
| Identidad y orden | `device_id`, `boot_id`, `sequence`: dispositivo, arranque y secuencia de publicación |
| Tiempo | `sampled_at`: fecha UTC del ESP32; `uptime_ms`: tiempo encendido; `interval_ms`: intervalo nominal de publicación, actualmente 2000 ms |
| `brood`, `upper` | `status`, `temperature_c` en °C y `humidity_rh` en % de humedad relativa |
| `weight` | `status`, `kg`, `raw`, `min`, `max`, `range`: peso provisional y estadísticas del bloque en cuentas ADC |
| Perfil del peso | `tare`, `counts_per_kg`, `reference_kg`, `gain`, `calibrated`, `provisional`, `profile_version`, `profile_checksum` |
| `acceleration` | `status`, `x_ms2`, `y_ms2`, `z_ms2`, `magnitude_ms2`, en m/s²; `output_rate_hz`: configuración del sensor, 100 Hz |
| `audio` | `status`, `rms_channel0`, `rms_channel1`, en cuentas digitales; `sample_rate_hz`: 16 000 Hz; `words`: palabras de 32 bits recibidas en la ventana |
| `network` | `rssi_dbm`: intensidad de señal Wi-Fi del ESP32, en dBm |

Los datos no disponibles viajan como `null` con su estado correspondiente. Los estados reconocidos son `ok`, `unavailable`, `timeout`, `saturated`, `stuck_low`, `invalid` y `no_data`. Un peso sin calibrar o inválido no entrega un valor en kg. La frecuencia interna del ADXL345 y la frecuencia de muestreo de audio no son la frecuencia de publicación: se envían lecturas y resúmenes aproximadamente cada 2 s. No se transmite una grabación de audio continua, un espectro FFT ni valores calibrados en dB.

Supabase añade `received_at` a la fila. Los mensajes WSS `snapshot` y `telemetry` incluyen `device`, `reading` y `server_time`; también hay mensajes de mantenimiento `heartbeat` y `reconnect`. El canal se renueva aproximadamente cada 90 s. Android acepta nuevas lecturas sin hacer retroceder la última muestra recibida.

## Entorno Android

Aplicación nativa con Kotlin y Jetpack Compose, conectada al backend por WSS. Muestra peso provisional y tendencia, temperatura/humedad de cría y alza, diferencia térmica, aceleración X/Y/Z y magnitud, RMS de los dos canales de audio, señal Wi-Fi y metadatos técnicos. Las lecturas ausentes se muestran como «sin lectura», no como ceros. «Datos en vivo» requiere conexión activa y muestras recientes; la antigüedad se calcula con la hora del servidor y el reloj monótono de Android para tolerar una fecha incorrecta en el dispositivo Android.

| Herramienta | Configuración |
|---|---|
| Android Studio | Rabbit 2, 2026.2.2 Patch 1; `Android Studio` |
| SDK | `~/Android/Sdk`; plataforma Android 16 / API 36, Build Tools 36.0.0 |
| Herramientas | Command-line Tools 23.0 y Platform Tools / ADB 37.0.1 |
| USB en Arch | `android-udev` 20260922-1 instalado; usuario en el grupo `adbusers` |
| Java para terminal | OpenJDK 21; `~/.config/android/env.sh`, cargado desde `~/.bashrc` |
| Compilación | Gradle Wrapper 9.4.1 con checksum y Android Gradle Plugin 9.2.1 |
| Kotlin / Compose | Plugin Compose 2.3.10, BOM 2026.03.01 y Activity Compose 1.12.4; Kotlin integrado en AGP |
| Compatibilidad de la app | Android 8.0 o posterior; `minSdk=26`, `compileSdk=targetSdk=36` |

Se limitó Gradle a dos trabajadores y 1536 MB de heap. Se instaló Android Emulator y una imagen API 35, con AVD `Bee_Debug`, para comprobar la interfaz con datos reales. El identificador `com.apivance.monitor` es provisional para desarrollo.

| Instalación comprobada | Valor |
|---|---|
| Dispositivo | Xiaomi, modelo 25100RA69G, Android 16 |
| Aplicación | la app (v0.1.0), `versionCode = 1` |
| Paquete / actividad | `com.apivance.monitor` / `.MainActivity` |
| Método de instalación | ADB por Wi-Fi, con vinculación autorizada en el dispositivo |
| Comprobación final | Instalación correcta, app en primer plano, «Datos en vivo» y sensores visibles; SHA-256 del APK instalado igual al archivo local y al respaldo publicado |

La instalación está vinculada a **Colmena 01** mediante una capacidad de lectura incorporada a esta compilación. No exige iniciar sesión con una cuenta de Supabase. Para mostrar otra colmena se necesita la configuración y autorización de lectura de ese dispositivo ESP32.

```bash
cd apivance-monitor
make android-open      # Abrir el proyecto en Android Studio
make android-build     # Generar APK de desarrollo
make android-check     # Análisis estático Android Lint
make android-test      # Pruebas de unidades, datos ausentes y antigüedad de lecturas
make android-devices   # Dispositivos Android detectados
make android-install   # Compilar e instalar en un dispositivo conectado
```

También aparece **Android Studio — Bee** en el menú de aplicaciones. Al abrirlo por primera vez puede mostrar el asistente inicial: usar el SDK existente en `<SDK de Android>`. Para comandos Android directos en una terminal ya abierta, ejecutar `source ~/.config/android/env.sh`.

APK de desarrollo: `android/app/build/outputs/apk/debug/app-debug.apk`. Informe Lint: `android/app/build/reports/lint-results-debug.html`. El APK utiliza firma de depuración local y no es una versión de publicación.

Verificado el 18 de noviembre de 2026: firmware compilado/cargado y envíos Wi-Fi reales; instantánea y actualizaciones WSS; permisos separados de lectura/escritura; siete pruebas de validación del backend y siete pruebas Android. `assembleDebug`, `testDebugUnitTest` y `lintDebug` terminan correctamente, con cero errores Lint y avisos sobre versiones y configuración de copias. Se comprobó el panel en emulador, en pantallas de distintos tamaños, claro/oscuro, texto ampliado y pérdida de red. El APK también está instalado y abierto en un dispositivo Android físico, vinculado mediante ADB por Wi-Fi; la pantalla «Datos en vivo» y las lecturas reales de todos los sensores se verificaron allí.

Los permisos USB están preparados. En el dispositivo Android, habilitar las opciones de desarrollador y la depuración USB, conectar un cable de datos directamente a la computadora y aceptar su autorización. También se puede vincular por «Depuración inalámbrica»: el puerto de vinculación del código y el puerto de conexión son distintos. Tras vincular, `make android-devices` debe mostrar el estado `device`; después usar `make android-install`. No guardar códigos de vinculación en el proyecto.

Como alternativa, el APK se aloja en el bucket privado `bee-releases` con enlace firmado de 24 h. La respuesta de publicación se conserva en `.secrets/apk_download.json`; no publicar este archivo ni los secretos de conexión. `bee-release` solo acepta el APK cuyo tamaño y SHA-256 constan en su configuración, con una capacidad de publicación independiente de las de sensores y visor.

Para reinstalar de forma explícita en un dispositivo ya vinculado, usar los datos que muestre Android en ese momento; los puertos pueden cambiar:

```bash
source ~/.config/android/env.sh
adb pair IP_DISPOSITIVO:PUERTO_VINCULACION   # Solo si aún no está vinculada; introducir el código cuando lo pida
adb connect IP_DISPOSITIVO:PUERTO_CONEXION
adb devices -l
adb -s IP_DISPOSITIVO:PUERTO_CONEXION install -r android/app/build/outputs/apk/debug/app-debug.apk
adb -s IP_DISPOSITIVO:PUERTO_CONEXION shell am start -n com.apivance.monitor/.MainActivity
```

No usar el puerto de conexión para `adb pair`. Si hay emuladores u otros dispositivos conectados, indicar el destino con `-s` evita instalar en el equipo equivocado. La vinculación ADB es necesaria para desarrollo e instalación, no para recibir la telemetría una vez abierta Bee.

Referencias: [instalación oficial de Android Studio](https://developer.android.com/studio/install), [compatibilidad de AGP 9.2](https://developer.android.com/build/releases/agp-9-2-0-release-notes), [pruebas en dispositivo físico](https://developer.android.com/studio/run/device) y [reglas USB para Android](https://github.com/M0Rf30/android-udev-rules).

## Arranque y diagnóstico

1. Mantener el montaje de sensores documentado y alimentar el ESP32 por USB de 5 V. Para funcionar sin la computadora, usar una fuente USB adecuada.
2. El firmware recupera el perfil de peso guardado, conecta a la red Wi-Fi de 2,4 GHz configurada y sincroniza la hora por NTP antes de publicar por HTTPS. No hace tara automática.
3. Abrir **Bee** en el dispositivo Android con conexión a Internet. No es necesario mantener Android Studio, ADB ni un monitor serie abiertos.
4. Comprobar «Datos en vivo», la antigüedad de recepción y los estados de cada sensor. «Ver datos técnicos» muestra cuentas, perfil de peso, frecuencias, tiempos y secuencia.
5. Ante una interrupción de red, dejar que opere la reconexión automática o usar «Reintentar conexión». Las muestras perdidas durante una desconexión no se recuperan.

El indicador en vivo utiliza la hora enviada por el servidor y el tiempo monótono transcurrido en Android. Exige recepción de hasta 10 s y captura de hasta 15 s de antigüedad, con tolerancia de 5 s al adelanto del reloj del ESP32. Se corrigió y comprobó en el dispositivo real con su fecha adelantada; no fue necesario modificar la configuración horaria del dispositivo.

| Situación | Comprobación |
|---|---|
| No llega telemetría | En `make monitor`, buscar `[WiFi] Conectado` y `[Supabase] ... HTTP=200`; comprobar Internet, hora NTP y configuración privada |
| HTTP 401 | Revisar habilitación del dispositivo y correspondencia de las capacidades con sus hashes registrados; la capacidad de lectura no permite escribir |
| La app indica datos antiguos | Comprobar que la secuencia y `received_at` avancen; una conexión WSS abierta por sí sola no demuestra que el ESP32 siga publicando |
| Un sensor muestra «sin lectura» | Revisar su `status` y el cableado en CONEXIONES.md; un valor ausente no equivale a una medición de cero |
| Peso inexacto o cambiante | Revisar CALIBRACION.md; la calibración actual es provisional. No ejecutar tara con carga para ocultar la deriva |
| Android no aparece por USB | Usar vinculación inalámbrica y comprobar `adb devices -l`; para instalar, seleccionar siempre el dispositivo físico |

## Registro histórico, análisis y app 1.0 (24 de noviembre de 2026)

**Registro automático cada 120 s (configurable de 30 s a 60 min).** El ESP32-S3 toma una muestra completa de todos los sensores en cada intervalo, alineada al reloj UTC, y la guarda en un búfer circular en PSRAM (1440 muestras, 48 h a 2 min). Una tarea la sube por lotes de hasta 8 a `bee-history`, con reintentos y espera creciente. La clave primaria `(device_id, boot_id, sequence)` hace que los reintentos no dupliquen registros. Sin hora NTP válida no se registra. El búfer cubre cortes de red, no cortes de alimentación. El registro lo hace el ESP32, así que no depende de que la app esté abierta ni en segundo plano.

Comprobado el 24 de noviembre de 2026: muestras en la BD a las 10:58:56, 11:00, 11:02, 11:04, 11:06 y 11:08 (hora de Lima). Las tres del corte de red provocado de 5,5 min (`wifi` a un SSID inexistente) llegaron juntas a las 11:05:07 al reconectarse, sin duplicados.

| Recurso | Función |
|---|---|
| `bee_reading_history` | Una fila por muestra: columnas por variable y estado de cada sensor, más el paquete original en `payload`; índice `(device_id, sampled_at desc)` |
| `bee_devices.history_interval_s` | Intervalo de registro (30–3600 s, 120 por defecto). Se cambia desde Ajustes; el ESP32 lo recibe en la respuesta de `bee-ingest` y lo guarda en NVS |
| `bee_store_history`, `bee_history_series`, `bee_history_stats`, `bee_history_gaps` | Inserción idempotente, agregación por 5 min/15 min/hora/día/semana/mes (calendario en la zona del teléfono), estadísticos y huecos |
| `bee-history` | `POST` (capacidad del ESP32): lotes. `GET` (capacidad del visor): `series`, `stats`, `gaps`, `rows` paginado por cursor, `config`. `PUT`: intervalo |

El intervalo se cambia con la capacidad de lectura del visor, incluida en el APK, y está acotado a 30–3600 s. Las migraciones borrador del 20 y 21 de noviembre nunca se aplicaron y se movieron a `supabase/unapplied/` (ver su LEEME).

**App 1.0.0.** Navegación por **Panel**, **Colmena**, **Historial** y **Ajustes**: barra inferior en teléfonos y riel lateral en pantallas anchas. Identidad visual «Miel y Grafito» en `BeeTheme.kt`.

- **Panel:** estado general, conexiones (ESP32-S3, Wi-Fi, nube, registro histórico), alertas activas, KPIs de 24 h frente a las 24 h previas, sensores en vivo con mini gráficas de 24 h y ficha de detalle, gráfico térmico de cría y alza, interpretación automática.
- **Colmena:** el panel anterior completo (estetoscopio, YAMNet, diagnóstico, sensores, técnico y escenarios de simulación). Los escenarios simulados no generan alertas ni KPIs y nunca se guardan.
- **Historial y análisis:** periodos de 1 h, 24 h, 7 días, 30 días o un rango personalizado; agrupación automática o por 5 min, 15 min, hora, día, semana o mes; gráficos de línea, área o barras, interactivos, con banda mín–máx, periodo anterior superpuesto y pares comparables (cría frente a alza, piquera frente a cría). Incluye KPIs, comparación de periodos, informe por sensor, desconexiones, resúmenes diarios y semanales, tabla paginada y exportación a CSV o Excel.
- **Ajustes:** intervalo de registro, límites de alerta por variable, notificaciones del sistema para alertas críticas (como máximo una cada 30 min por alerta y solo mientras el proceso sigue activo) y tema.

Las interpretaciones (`analytics/Analytics.kt`) son reglas explícitas:
- tendencia por regresión lineal, que solo se declara si R² ≥ 0,3 y el cambio supera la resolución;
- valores inusuales por z robusto > 3,5;
- disponibilidad desde el primer registro;
- referencia de trabajo de 34,5–35,5 °C para la cría, presentada como hipótesis;
- avisos de peso sin calibrar y de señal Wi-Fi débil.

Con menos de 10 registros se informa que los datos son insuficientes. Solo existe un dispositivo, el ESP32-S3 «Colmena 01»: el selector muestra los dispositivos que hay en la base y no inventa otros.

Para verificar pantallas por adb sin tocarlas: `adb shell am start -n com.apivance.monitor/.MainActivity --es destination HISTORY` (también `DASHBOARD`, `HIVE` y `SETTINGS`).

## Audio en vivo desde cualquier red (24 de noviembre de 2026)

El Estetoscopio Digital elige la fuente automáticamente:

| Fuente | Cuándo se usa | Formato y retardo |
|---|---|---|
| Red local | La app está en la misma subred /24 que la IP que informa la telemetría (`network.ip`) | TCP directo al ESP32, puerto 8080, PCM 16 bits estéreo, ~50 ms |
| Internet | Cualquier otra red, o si cae la conexión local | Bloques de 1 s, estéreo, IMA-ADPCM 4 bits (16 kB/s), ~3 s con el búfer anti-cortes |

Flujo por Internet, solo bajo demanda: la app envía `audio_listen` por el WSS de `bee-live` cada 5 s → `bee-live` renueva `bee_devices.audio_requested_until` (15 s) → `bee-ingest` responde `"audio": true` al ESP32 → el ESP32 sube bloques a `bee-audio` por HTTPS persistente → `bee-audio` los retransmite por un canal Realtime privado (`bee-audio:<device_id>`) → `bee-live` los reenvía solo a las conexiones que siguen escuchando. Sin oyentes, el ESP32 no sube audio (`bee-audio` responde `"listen": false`). Cada minuto de escucha remota consume unas 60 invocaciones de `bee-audio` y 60 mensajes Realtime.

Comprobado el 24 de noviembre de 2026 desde el PC con la capacidad de visor: primer bloque a los ~9,5 s y luego 12 bloques consecutivos sin pérdidas, a ~1 por segundo.

**Reducción de interferencias en la app** (`audio/InterferenceReduction.kt`), por canal: pasaaltos de 60 Hz → detección de zumbido de red de 50/60 Hz por Goertzel con muescas Q≈35 en sus armónicos hasta ~500 Hz, activas solo si hay zumbido → limitación de impulsos a 5× el RMS lento (clics de RF, golpes) → pasabajos de 4.º orden a 3,6 kHz → reducción espectral opcional (interruptor «Reducción de ruido») solo por encima de 800 Hz, para no atenuar el zumbido estacionario de la colmena. La captura de prueba no mostró zumbido de red apreciable (armónicos de 50 Hz a +2,6 dB sobre sus vecinos); los picos registrados tenían ritmo de voz, no la periodicidad de las ráfagas de Wi-Fi.

**YAMNet** (`ml/YamnetAudioClassifier.kt`): el modelo incluido recibe una forma de onda float32 de forma `[15600]` (0,975 s a 16 kHz mono) y devuelve `[1, 521]` puntuaciones sigmoides de AudioSet. Antes se le pasaba `[1, 16000]`, una forma que el modelo no admite, y la tarjeta mostraba confianzas fijas calculadas a partir de la telemetría. Ahora analiza cada ~1 s la señal acondicionada del canal elegido (sin ganancia, filtro biológico ni reducción espectral), suaviza las puntuaciones a lo largo de unas 3 ventanas y muestra «Sin audio» cuando no hay reproducción. «Abeja detectada» es un umbral heurístico sobre las clases *Bee, wasp, etc.*, *Buzz* e *Insect*; no es un diagnóstico apícola. Los diagnósticos de enjambrazón y orfandad siguen siendo heurísticos (`HiveAiEngine`): todavía no existe un modelo entrenado con audio de colmenas reales.

## Archivos para continuar

| Ubicación | Contenido |
|---|---|
| `src/main.cpp`, `include/board_config.h` | Lectura de sensores, consola y persistencia de calibración; mapa de pines |
| `include/telemetry.h`, `src/telemetry.cpp` | Modelo de muestra, cola, Wi-Fi, NTP y HTTPS |
| `calibration/hx711_esp32_provisional.json` | Respaldo del perfil actual del peso y sus limitaciones |
| `supabase/project.json`, `supabase/migrations/`, `supabase/functions/` | Identificadores públicos, esquema y lógica del backend |
| `android/app/src/main/` | Panel, tema, recepción WSS e interpretación de datos |
| `supabase/tests/`, `android/app/src/test/` | Pruebas del contrato y de la interpretación/antigüedad de las lecturas |
| `tools/configure_telemetry.py`, `config/telemetry.example.json` | Generación de configuración local y plantilla sin credenciales reales |

La captura de comprobación en el dispositivo está en `android/app/build/reports/screenshots/dispositivo-real-live.png`; es un artefacto de compilación que puede desaparecer al limpiar `build/`. Los parámetros duraderos están en los documentos, el respaldo JSON y el código, no en las capturas.

## Trabajo pendiente

1. Fijar el montaje mecánico y asegurar los contactos del puente.
2. Validar repetibilidad, retorno al cero y las cuatro esquinas; corregir la calibración provisional.
3. Evaluar estabilidad de adquisición en sesiones prolongadas y verificar individualmente cada canal acústico.
4. Incorporar historial persistente, optimizar el uso continuo y ampliar la aplicación a partir del contrato de telemetría implementado.
5. Recolectar datos de campo etiquetados antes de emitir diagnósticos apícolas.
