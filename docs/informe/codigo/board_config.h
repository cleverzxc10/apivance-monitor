#pragma once

// =============================================================================
// APIVANCE · Configuración de Hardware ESP32-S3 N16R8 (16 MB Flash + 8 MB PSRAM OPI)
// Arquitectura Edge AI con Fusión Multimodal de Sensores
// =============================================================================

namespace BoardConfig {

// Habilitación de subsistemas de banco
constexpr bool ENABLE_I2C_SENSORS = true;
constexpr bool ENABLE_AUDIO = true;
constexpr bool ENABLE_HX711 = true;
constexpr bool ENABLE_EDGE_AI = true;

// -----------------------------------------------------------------------------
// 1. Topología de Doble Bus I2C (Hardware Físico del Banco):
// - Bus 0 (Wire): SDA = GPIO 8, SCL = GPIO 9 (SHT31 Cría 0x45 / ADXL345 0x53)
// - Bus 1 (Wire1): SDA = GPIO 10, SCL = GPIO 11 (SHT31 Alza 0x44)
// -----------------------------------------------------------------------------
constexpr int I2C_SDA = 8;
constexpr int I2C_SCL = 9;
constexpr int I2C_UPPER_SDA = 10;
constexpr int I2C_UPPER_SCL = 11;
constexpr uint32_t I2C_FREQUENCY = 400000; // 400 kHz Fast Mode

// Pin de interrupción de hardware del acelerómetro ADXL345 (Wake-up por impacto/robo)
constexpr int ADXL345_INT1_PIN = 10;

// -----------------------------------------------------------------------------
// 2. Bus I2S Compartido (Micrófonos Duales INMP441 Estéreo 16 kHz):
// - INMP441 Nido de Cría (L/R -> GND): Canal Izquierdo (Interior)
// - INMP441 Piquera (L/R -> VDD 3.3V): Canal Derecho (Cancelación Ruido Exterior)
// -----------------------------------------------------------------------------
constexpr int I2S_BCLK = 16;
constexpr int I2S_WS = 17;          // LRCLK (Word Select)
constexpr int I2S_DATA_IN = 6;      // SD (Serial Data Input)
constexpr uint32_t I2S_SAMPLE_RATE = 16000;

// -----------------------------------------------------------------------------
// 3. Báscula Gravimétrica HX711 (Celdas de Carga de Alza / Colmena):
// -----------------------------------------------------------------------------
constexpr int HX711_DOUT = 4;
constexpr int HX711_SCK = 5;
constexpr uint8_t HX711_GAIN = 64;  // Ganancia 64 (Canal A, rango completo)

// -----------------------------------------------------------------------------
// 4. Parámetros de Telemetría Edge AI y Temporización:
// -----------------------------------------------------------------------------
constexpr unsigned long SERIAL_BAUD = 115200;
constexpr unsigned long SENSOR_INTERVAL_MS = 2000;
constexpr unsigned long AUDIO_REPORT_INTERVAL_MS = 2000;
constexpr unsigned long TELEMETRY_INTERVAL_MS = 15 * 60 * 1000; // 15 minutos (Modo Normal)
constexpr unsigned long RAPID_ALERT_INTERVAL_MS = 10 * 1000;    // 10 seg (Modo Alerta Crítica)

// Umbrales de Fusión Multimodal para Enjambrazón
constexpr float SWARM_TEMP_SURGE_THRESHOLD_C = 35.5f;     // Temp cría previa a salida
constexpr float SWARM_WEIGHT_DROP_MIN_KG = 1.20f;         // Caída mínima de peso en enjambre
constexpr float SWARM_WEIGHT_DROP_MAX_KG = 3.20f;         // Caída típica (1.5 - 3 kg)
constexpr float ROBBING_ACOUSTIC_RATIO_MIN = 2.0f;        // Piquera acústicamente dominante

}  // namespace BoardConfig
