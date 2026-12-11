# Calibración

Estado al 18 de noviembre de 2026: **tara y factor provisionales guardados en el ESP32 y recuperados tras reiniciar**. El usuario autorizó usarlos para avanzar en el proyecto y perfeccionarlos después; la precisión no está validada. Cableado: [CONEXIONES.md](CONEXIONES.md).

## ESP32: perfil actual

| Parámetro | Valor |
|---|---|
| Controlador | ESP32-S3-WROOM-1 N16R8 |
| Alimentación HX711 | 3,3 V nominales; tensión no medida |
| Entrada | Canal A, ganancia 64 |
| Pines | DT GPIO4, SCK GPIO5 |
| Tara guardada | −46 289 cuentas; promedio de 25 muestras con la plataforma vacía |
| Referencia utilizada | Masa de referencia de 0,511 kg nominales, sin verificación independiente |
| Lectura media con la masa de referencia | −237 067 cuentas; promedio de 25 muestras |
| Cambio respecto a tara | −190 778 cuentas |
| Factor guardado | −373 342,468750 cuentas/kg |
| Persistencia | Registro NVS versionado, con checksum y verificación de lectura |
| Comprobación de reinicio | Tara, factor, referencia, ganancia y checksum recuperados sin tara automática |
| Checksum del perfil completo | `0BB1B7E2` |

Respaldo: [calibration/hx711_esp32_provisional.json](calibration/hx711_esp32_provisional.json). Los parámetros y el checksum del respaldo se comprobaron contra los leídos del ESP32.

El perfil se conservó al cargar el firmware de Wi-Fi. La telemetría recibida en Supabase mantuvo la misma tara, factor y checksum `0BB1B7E2`, y el peso se visualizó en el dispositivo Android instalada. No se volvió a tarar ni a recalibrar durante la integración con la app. En la consola se identifica como `kg_PROVISIONALES` y en Android como «Calibración provisional».

```text
peso_provisional_kg = (lectura_cruda - tara_guardada) / factor_cuentas_por_kg
peso_provisional_kg = (lectura_cruda + 46289) / (-373342,468750)
```

Un factor negativo es válido: corresponde al sentido observado al cargar. No es necesario intercambiar cables para cambiar ese signo.

## Uso por monitor serie

Conectar el ESP32 por USB UART/COM y abrir el monitor a 115200 baudios. Usar una sola consola a la vez; cerrar el monitor antes de cargar firmware.

```bash
cd apivance-monitor
.venv/bin/pio device monitor --port <PUERTO_SERIE> --baud 115200
```

| Comando | Cuándo usarlo |
|---|---|
| `s` | Consultar tara, factor, ganancia, checksum y estado del perfil |
| `t` | Plataforma vacía y quieta: promediar 25 muestras y guardar la tara |
| `c 0.511` | Después de tarar, con la masa de referencia centrada: calcular y guardar el factor provisional |

Los comandos necesitan Enter. No ejecutar `t` con la masa de referencia puesta. Después de completar la calibración, el firmware muestra `kg_PROVISIONALES` y conserva los parámetros al reiniciar. El comando de diagnóstico `v` requiere cables ADC adicionales; no se utiliza con el cableado normal.

## Persistencia del ESP32

NVS: espacio `bee-scale`, clave `profile`, formato 1 de 32 bytes, checksum FNV-1a de 32 bits. El registro guarda tara, factor, masa de referencia, lectura de calibración, ganancia y pines; se relee tras escribir y se comprueba al iniciar. Un registro incompatible o corrupto no se aplica. Los parámetros antiguos sin versión/ganancia no se importan automáticamente.

Se corrigió la condición anterior que desactivaba siempre la calibración al arrancar con ganancia 64. No se hace tara automática al encender: el arranque debe conservar el cero definido con la plataforma vacía.

Si posteriormente se ejecuta `t` o `c`, el registro del ESP32 puede cambiar y el respaldo JSON local no se actualiza automáticamente. Después de verificar un perfil nuevo, consultar `s` y sincronizar en el respaldo su tara, factor, lectura de referencia, ganancia, fecha, checksum y errores observados. No sustituir los valores de esta documentación por una lectura instantánea de la app.

## Limitaciones y corrección posterior

- La tara y el factor son provisionales por petición del usuario. La masa de referencia no es un patrón de masa certificado.
- Firmware compilado y cargado correctamente; guardado/relectura NVS y recuperación tras reiniciar comprobados. El valor usado para ajustar el factor equivale a 0,511 kg por construcción: no es una verificación independiente de precisión.
- Con la masa de referencia puesta, las lecturas posteriores cambiaron de 0,510 a 0,475 kg en unos 68 s, incluida la comprobación de reinicio. Es un cambio observado de unos 35 g; queda pendiente corregir su causa y comprobar el retorno al cero tras esta calibración.
- La señal de referencia actual fue de 190 778 cuentas, muy distinta de las 7260,20 cuentas de diferencia entre ventanas del primer ensayo con la masa de referencia. Falta verificar repetibilidad del montaje y la referencia.
- No hubo `NO_READY` ni saturación. En la comprobación vacía previa, el cero cambió +140 cuentas durante los últimos 25 s de una captura de unos 65 s.
- La plataforma y los apoyos son experimentales. Falta fijar un montaje rígido y verificar repetibilidad, retorno al cero, cuatro esquinas, linealidad y deriva prolongada. La capacidad nominal de las celdas no valida la capacidad real de la plataforma.
- Cambiar ganancia, alimentación, puente, plataforma o apoyos exige comprobar de nuevo el cero y el factor. No ajustar repetidamente el factor para ocultar desplazamientos del cero.

Para perfeccionarlo: fijar el montaje, usar masas verificadas, repetir ciclos vacío–carga–vacío sin reiniciar entre capturas, comprobar las cuatro esquinas y varios pesos, definir una tolerancia y guardar un perfil nuevo con sus errores observados.

## Comandos de consola interactiva

Conectar el ESP32 por USB UART/COM y abrir el monitor a 115200 baudios:

```bash
cd apivance-monitor
make monitor
```

| Comando | Función |
|---|---|
| `s` | Estado integral del sistema: báscula, acelerómetro, clima y audio |
| `t` | Báscula: registrar tara con plataforma vacía |
| `c <kg>` | Báscula: calibrar factor provisional con masa conocida |
| `v` | Báscula: voltajes orientativos del puente |
| `a` | Acelerómetro: ver lecturas actuales, magnitud y estado de calibración |
| `a cal` | Acelerómetro: calibrar offsets en reposo detectando automáticamente el eje de gravedad ($\pm 9{,}81\text{ m/s}^2$) |
| `a cal flat` | Acelerómetro: calibrar offsets asumiendo posición horizontal plana ($Z = +9{,}81\text{ m/s}^2$, $X=0$, $Y=0$) |
| `a reset` | Acelerómetro: borrar perfil NVS y restablecer a lecturas crudas |
| `m` | Audio: vúmetro en vivo (15 s) para comprobar individualmente el micrófono A (cría, canal 0) y B (piquera, canal 1) |
| `k` | Clima: reporte comparativo de temperatura y humedad relativa entre SHT31 cría y alza |
| `h` | Ayuda y lista de comandos |

## Calibración y validación de sensores secundarios

- **ADXL345**:
  - Calibración por software persistida en NVS (`bee-accel`, `profile` de 24 bytes con checksum FNV-1a).
  - En reposo, calcula los offsets promediando 50 muestras y los descuenta en cada eje ($a_{cal} = a_{raw} - offset$).
  - Corrige el error previo donde la magnitud estática rondaba $\sim 11\text{ m/s}^2$, ajustándola al valor de gravedad nominal ($9{,}807\text{ m/s}^2$).
- **INMP441**:
  - Eliminación de sesgo DC en cada ventana: $RMS = \sqrt{\frac{1}{N}\sum (x_i - \bar{x})^2}$, evitando lecturas de energía acústica artificiales en silencio.
  - El comando `m` permite estimulación sonora localizada para validar la correspondencia física de los canales L y R.
- **SHT31**:
  - El comando `k` evalúa la concordancia relativa ($\Delta T$ y $\Delta RH$) entre el bus principal (cría) y el secundario (alza). En reposo en banco la diferencia típica esperada es $\le 0{,}5\text{ °C}$ y $\le 3{,}0\text{ %RH}$.
