# Conexiones vigentes

Placa: ESP32-S3-WROOM-1 N16R8 de 44 pines. Este archivo es la referencia única de cableado; corresponde a `include/board_config.h`. La calibración se trata en [CALIBRACION.md](CALIBRACION.md).

**Estado al 18 de noviembre de 2026:** este montaje entregó datos al firmware con Wi-Fi y a la app Bee instalada en el dispositivo Android. La transmisión no requirió cambiar el mapa de GPIO. Las ubicaciones en la colmena descritas a continuación son las previstas para la instalación; la comprobación actual corresponde al montaje experimental de banco.

## Alimentación y protoboard

Desconectar los USB antes de modificar conexiones. El ESP32 se alimenta por su USB UART/COM. Para el montaje completo en ESP32:

| Origen | Destino |
|---|---|
| ESP32 3V3 | Riel rojo: alimentación de sensores |
| ESP32 GND | Riel azul: tierra común de todos los módulos |

Los rieles de la protoboard del usuario son continuos: no necesitan puentes intermedios. Si se usan rieles de ambos lados, unir rojo con rojo y azul con azul. No unir ambos colores ni conectar 5 V al riel de sensores.

En la zona central, los agujeros a–e de una fila forman un grupo y f–j otro; la ranura los separa. Reservar grupos diferentes para señales diferentes y para alimentación/GND. Si el ESP32 tapa todos los agujeros disponibles, situarlo fuera de la protoboard y utilizar jumpers.

Los GPIO son los números impresos sobre la placa, no posiciones ordinales del conector. GPIO19/20 se reservan para USB nativo.

La telemetría utiliza Wi-Fi de 2,4 GHz. El USB no transporta datos hacia Supabase: se usa para alimentar, cargar firmware y consultar el diagnóstico serie. Las credenciales se configuran localmente; el cableado de sensores no cambia al activar Wi-Fi.

## Mapa del ESP32

| GPIO | Señal y destinos |
|---:|---|
| 8 | SDA: SHT31 cría y ADXL345 |
| 9 | SCL: SHT31 cría y ADXL345 |
| 10 | SDA: SHT31 alza, segundo bus I2C |
| 11 | SCL: SHT31 alza, segundo bus I2C |
| 4 | HX711 DT/DOUT |
| 5 | HX711 SCK/CLK |
| 16 | SCK/BCLK de ambos INMP441 |
| 17 | WS de ambos INMP441 |
| 6 | SD de ambos INMP441 |

## SHT31: cuatro pines por módulo

| Pin | SHT31 A: cría | SHT31 B: alza |
|---|---|---|
| VIN | Riel 3V3 | Riel 3V3 |
| GND | Riel GND | Riel GND |
| SDA | GPIO8 | GPIO10 |
| SCL | GPIO9 | GPIO11 |

Ambos mantienen su dirección de fábrica `0x44`, porque están en buses diferentes. Dejar `AD` sin modificar y `AL` libre en estos módulos. No unir SDA/SCL del segundo sensor a las tiras del primero.

Ubicación: A dentro de la cámara de cría y B dentro del alza superior o bajo el techo. Protegerlos de agua, contacto directo y propóleo sin impedir el intercambio de aire.

## ADXL345 GY-291

| Pin | Conexión |
|---|---|
| VCC | Riel 3V3 |
| GND | Riel GND |
| CS | Riel 3V3: modo I2C |
| SDO | Riel GND: dirección `0x53` |
| SDA | GPIO8, compartido con SHT31 cría |
| SCL | GPIO9, compartido con SHT31 cría |
| INT1 / INT2 | Sin conectar |

Fijarlo rígidamente a un elemento estructural de la colmena, protegido de humedad. Las lecturas de reposo requieren revisión de offsets y escala antes de interpretar vibraciones.

## INMP441: dos canales en el mismo bus I2S

| Pin | Micrófono A: interior/cría | Micrófono B: piquera protegida |
|---|---|---|
| VDD | Riel 3V3 | Riel 3V3 |
| GND | Riel GND | Riel GND |
| SCK/BCLK | GPIO16 | GPIO16 |
| WS | GPIO17 | GPIO17 |
| SD | GPIO6 | GPIO6 |
| L/R | GND: izquierdo | 3V3: derecho |

L/R no debe quedar flotante. Ambos INMP441 pueden compartir SD porque liberan su salida fuera de su canal. La correspondencia con `canal0/canal1` impresa por el firmware aún debe confirmarse mediante sonido junto a cada micrófono.

Usar una resistencia de 100 kΩ entre SD y GND si los módulos no incluyen la descarga recomendada. Proteger la entrada acústica contra agua, propóleo y viento sin taparla herméticamente.

## Celdas de carga y HX711

Las cuatro celdas del usuario tienen **amarillo central** y extremos rojo/negro, identificados individualmente con divisores estables cercanos a 1,63 V al excitar rojo/negro a 3,3 V. No extrapolar estos colores a otros fabricantes.

```text
Frente de la colmena
S1 -------- S2
 |           |
S4 -------- S3
Posterior
```

Cuatro cables amarillos hacia el HX711:

| Cable | Borne |
|---|---|
| Amarillo S1 | E+ |
| Amarillo S2 | A+ |
| Amarillo S3 | E- |
| Amarillo S4 | A- |

Cuatro empalmes independientes, aislados entre sí:

- Rojo S1 con rojo S2.
- Rojo S3 con rojo S4.
- Negro S2 con negro S3.
- Negro S4 con negro S1.

No unir todos los rojos ni todos los negros. No usar el esquema descartado de rojo central. Dejar B+ y B- libres. Retirar los antiguos puentes de diagnóstico A+–A- y E-–GND, las derivaciones ADC y los cables de prueba individual antes de evaluar el conjunto.

### Conexión al controlador final ESP32

| HX711 de cuatro pines | ESP32 |
|---|---|
| VCC | Riel 3V3 |
| GND | Riel GND |
| DT/DOUT | GPIO4 |
| SCK/CLK | GPIO5 |

Comunicación y respuesta a colocar/retirar la masa de referencia comprobadas el 18 de noviembre de 2026 con el puente corregido y después de corregir los cables invertidos: entrega datos sin `NO_READY` ni saturación. El firmware mantiene ganancia 64 y un perfil provisional guardado en NVS, descrito en [CALIBRACION.md](CALIBRACION.md). Todavía falta validar estabilidad, repetibilidad y precisión. No alimentar este módulo a 5 V dejando DT directo a un GPIO del ESP32.

## Montaje mecánico y contactos

La carga debe pasar por plataforma superior rígida → apoyos de las cuatro celdas → brackets/base → superficie firme. Los cuatro apoyos deben tocar simultáneamente; no debe haber roces con la mesa o apoyos adicionales que eviten los sensores.

Fijar las posiciones de los brackets, permitir la flexión prevista por la celda y dejar holgura en los cables. El cuaderno de tapa rígida y el folder fueron soportes provisionales, sin precisión validada.

Usar cabeceras soldadas y empalmes firmes; no confiar en pines insertados sin soldar ni en hilos retorcidos sin sujeción. Mantener cables cortos y el HX711 alejado de I2S y la antena. Los pull-ups I2C, si existen, deben ir a 3V3; añadir un único par por bus solo si falta en los módulos.

## Comprobación inicial

El resultado verificado hasta esta etapa es la comunicación y visualización de las lecturas; la precisión física de cada sensor sigue sujeta a los ajustes de CALIBRACION.md.

- Primer bus I2C: `0x44` del SHT31 A y `0x53` del ADXL345.
- Segundo bus I2C: `0x44` del SHT31 B, inicializado por separado mediante Wire1.
- Audio y HX711 no aparecen en el escáner I2C.
- El peso debe cambiar con carga y volver al cero sin saltos ni extremos ADC antes de calibrar.

Referencias: [ESP32-S3](https://docs.espressif.com/projects/esp-dev-kits/en/latest/esp32s3/esp32-s3-devkitc-1/user_guide.html), [ADXL345](https://www.analog.com/media/en/technical-documentation/data-sheets/adxl345.pdf), [SHT3x](https://admin.sensirion.com/media/documents/213E6A3B/63A5A569/Datasheet_SHT3x_DIS.pdf), [INMP441](https://product.tdk.com/system/files/dam/doc/product/sw_piezo/mic/mems-mic/data_sheet/inmp441.pdf), [HX711](https://cdn.sparkfun.com/assets/b/f/5/a/e/hx711F_EN.pdf).
