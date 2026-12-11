export type JsonObject = Record<string, unknown>;
export class InputError extends Error {}
const states = new Set(["ok", "unavailable", "timeout", "saturated", "stuck_low", "invalid", "no_data"]);
export const isUuid = (value: string) => /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);

function object(value: unknown, name: string): JsonObject {
  if (!value || typeof value !== "object" || Array.isArray(value)) throw new InputError(`${name}: se requiere un objeto`);
  return value as JsonObject;
}
function number(value: unknown, name: string, min: number, max: number, nullable = false): number | null {
  if (nullable && value === null) return null;
  if (typeof value !== "number" || !Number.isFinite(value) || value < min || value > max) throw new InputError(`${name}: valor inválido`);
  return value;
}
function integer(value: unknown, name: string, min: number, max: number): number {
  const result = number(value, name, min, max)!;
  if (!Number.isSafeInteger(result)) throw new InputError(`${name}: se requiere un entero`);
  return result;
}
function state(value: unknown, name: string): string {
  if (typeof value !== "string" || !states.has(value)) throw new InputError(`${name}: estado inválido`);
  return value;
}
function boolean(value: unknown, name: string): boolean {
  if (typeof value !== "boolean") throw new InputError(`${name}: se requiere booleano`);
  return value;
}
function climate(value: unknown, name: string): JsonObject {
  const c = object(value, name);
  const status = state(c.status, name);
  const temperature_c = number(c.temperature_c, name, -50, 150, true);
  const humidity_rh = number(c.humidity_rh, name, 0, 100, true);
  if (status === "ok" && (temperature_c === null || humidity_rh === null)) throw new InputError(`${name}: lectura incompleta`);
  return { status, temperature_c, humidity_rh };
}

export function validatePacket(input: unknown, deviceId: string): JsonObject {
  const p = object(input, "paquete");
  if (p.schema_version !== 1 || p.device_id !== deviceId) throw new InputError("Dispositivo o versión de paquete inválido");
  if (typeof p.boot_id !== "string" || !/^[0-9a-f]{8,32}$/i.test(p.boot_id)) throw new InputError("boot_id inválido");
  if (typeof p.sampled_at !== "string" || !Number.isFinite(Date.parse(p.sampled_at))) throw new InputError("Fecha de muestra inválida");
  if (Date.parse(p.sampled_at) > Date.now() + 300_000) throw new InputError("El reloj del dispositivo está adelantado");
  const w = object(p.weight, "peso");
  const a = object(p.acceleration, "aceleración");
  const audio = object(p.audio, "audio");
  const network = object(p.network, "red");
  const weight = {
    status: state(w.status, "peso"),
    kg: number(w.kg, "kg", -1000, 1000, true),
    raw: number(w.raw, "crudo", -8388608, 8388607, true),
    min: number(w.min, "mínimo", -8388608, 8388607, true),
    max: number(w.max, "máximo", -8388608, 8388607, true),
    range: number(w.range, "rango", 0, 16777215, true),
    tare: integer(w.tare, "tara", -8388607, 8388606),
    counts_per_kg: number(w.counts_per_kg, "factor", -1e12, 1e12, true),
    reference_kg: number(w.reference_kg, "masa de referencia", 0, 1000),
    gain: integer(w.gain, "ganancia", 64, 128),
    calibrated: boolean(w.calibrated, "calibración"),
    provisional: boolean(w.provisional, "provisional"),
    profile_version: integer(w.profile_version, "versión del perfil", 0, 255),
    profile_checksum: typeof w.profile_checksum === "string" && /^[0-9A-F]{8}$/.test(w.profile_checksum) ? w.profile_checksum : null,
  };
  if (![64, 128].includes(weight.gain)) throw new InputError("Ganancia no soportada");
  if (weight.status === "ok" && [weight.raw, weight.min, weight.max, weight.range].some((x) => x === null)) throw new InputError("Lectura de peso incompleta");
  if (weight.calibrated && (weight.counts_per_kg === null || Math.abs(weight.counts_per_kg) <= 1)) throw new InputError("Factor de calibración inválido");
  if (!weight.calibrated && weight.kg !== null) throw new InputError("Un peso sin calibrar debe indicar kg=null");
  if (weight.status !== "ok" && weight.kg !== null) throw new InputError("Un peso inválido debe indicar kg=null");
  const acceleration = {
    status: state(a.status, "aceleración"),
    x_ms2: number(a.x_ms2, "X", -100, 100, true),
    y_ms2: number(a.y_ms2, "Y", -100, 100, true),
    z_ms2: number(a.z_ms2, "Z", -100, 100, true),
    magnitude_ms2: number(a.magnitude_ms2, "magnitud", 0, 200, true),
    output_rate_hz: integer(a.output_rate_hz, "frecuencia ADXL", 1, 3200),
  };
  const sound = {
    status: state(audio.status, "audio"),
    rms_channel0: number(audio.rms_channel0, "RMS 0", 0, 8388608, true),
    rms_channel1: number(audio.rms_channel1, "RMS 1", 0, 8388608, true),
    sample_rate_hz: integer(audio.sample_rate_hz, "frecuencia audio", 8000, 48000),
    words: integer(audio.words, "palabras audio", 0, 8192),
  };
  if (acceleration.status === "ok" && [acceleration.x_ms2, acceleration.y_ms2, acceleration.z_ms2, acceleration.magnitude_ms2].some((x) => x === null)) throw new InputError("Lectura de aceleración incompleta");
  if (sound.status === "ok" && (sound.words === 0 || sound.rms_channel0 === null || sound.rms_channel1 === null)) throw new InputError("Ventana de audio incompleta");
  return {
    schema_version: 1, device_id: deviceId, boot_id: p.boot_id,
    sequence: integer(p.sequence, "secuencia", 0, 4294967295),
    uptime_ms: integer(p.uptime_ms, "tiempo encendido", 0, Number.MAX_SAFE_INTEGER),
    sampled_at: p.sampled_at,
    interval_ms: integer(p.interval_ms, "intervalo", 500, 60000),
    brood: climate(p.brood, "cría"), upper: climate(p.upper, "alza"),
    weight, acceleration, audio: sound,
    network: {
      rssi_dbm: number(network.rssi_dbm, "señal Wi-Fi", -127, 0),
      ...(typeof network.ip === "string" && /^(\d{1,3}\.){3}\d{1,3}$/.test(network.ip) ? { ip: network.ip } : {}),
    },
  };
}
