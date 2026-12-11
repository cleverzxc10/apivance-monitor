import test from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { InputError, validatePacket } from "../functions/_shared/validation.ts";

const fixture = JSON.parse(readFileSync(new URL("../../android/app/src/test/resources/telemetry.json", import.meta.url), "utf8"));
const packet = () => structuredClone(fixture.reading.payload);

test("acepta una captura real sin cambiar unidades", () => {
  const p = packet();
  const result = validatePacket(p, p.device_id);
  assert.equal((result.weight as Record<string, unknown>).kg, p.weight.kg);
  assert.equal((result.acceleration as Record<string, unknown>).x_ms2, p.acceleration.x_ms2);
});
test("no convierte sensores ausentes en ceros", () => {
  const p = packet();
  p.brood = { status: "unavailable", temperature_c: null, humidity_rh: null };
  const result = validatePacket(p, p.device_id);
  assert.equal((result.brood as Record<string, unknown>).temperature_c, null);
});
test("rechaza una humedad imposible", () => {
  const p = packet(); p.upper.humidity_rh = 101;
  assert.throws(() => validatePacket(p, p.device_id), InputError);
});
test("rechaza peso en kg si el ADC está saturado", () => {
  const p = packet(); p.weight.status = "saturated";
  assert.throws(() => validatePacket(p, p.device_id), InputError);
});
test("rechaza un dispositivo distinto al autenticado", () => {
  const p = packet();
  assert.throws(() => validatePacket(p, "00000000-0000-4000-8000-000000000000"), InputError);
});
test("rechaza aceleración incompleta marcada como correcta", () => {
  const p = packet(); p.acceleration.x_ms2 = null;
  assert.throws(() => validatePacket(p, p.device_id), InputError);
});
test("rechaza valores no finitos y reloj adelantado", () => {
  const p = packet(); p.audio.rms_channel1 = NaN;
  assert.throws(() => validatePacket(p, p.device_id), InputError);
  const p2 = packet(); p2.sampled_at = new Date(Date.now() + 3600000).toISOString();
  assert.throws(() => validatePacket(p2, p2.device_id), InputError);
});
