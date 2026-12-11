import { authorize, response } from "../_shared/server.ts";
import { InputError, validatePacket } from "../_shared/validation.ts";

// Historial de mediciones.
//  POST (capacidad de escritura del ESP32): {"readings":[paquete, ...]} → inserción idempotente.
//  GET  (capacidad de lectura de la app): action = series | stats | rows | gaps | config.
//  PUT  (capacidad de lectura de la app): {"history_interval_s": n} → intervalo de registro.

const UNITS = new Set(["5min", "15min", "hour", "day", "week", "month"]);
const UNIT_SECONDS: Record<string, number> = {
  "5min": 300, "15min": 900, hour: 3600, day: 86400, week: 604800, month: 2678400,
};
const MAX_BATCH = 30;
const ROW_COLUMNS = "sampled_at,received_at,boot_id,sequence,brood_status,brood_temp_c,brood_rh," +
  "upper_status,upper_temp_c,upper_rh,weight_status,weight_kg,accel_status,accel_x,accel_y,accel_z,accel_mag," +
  "audio_status,audio_rms0,audio_rms1,rssi_dbm";

async function readBody(req: Request, limit: number): Promise<string> {
  const reader = req.body?.getReader();
  if (!reader) throw new InputError("Falta el cuerpo");
  const chunks: Uint8Array[] = [];
  let size = 0;
  while (true) {
    const next = await reader.read();
    if (next.done) break;
    size += next.value.byteLength;
    if (size > limit) { await reader.cancel(); throw new InputError("Cuerpo demasiado grande"); }
    chunks.push(next.value);
  }
  const bytes = new Uint8Array(size);
  let offset = 0;
  for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
  return new TextDecoder().decode(bytes);
}

function range(url: URL): { from: string; to: string; spanS: number } {
  const from = Date.parse(url.searchParams.get("from") ?? "");
  const to = Date.parse(url.searchParams.get("to") ?? "");
  if (!Number.isFinite(from) || !Number.isFinite(to) || to <= from) throw new InputError("Rango de fechas inválido");
  if (to - from > 400 * 86400_000) throw new InputError("El rango máximo es de 400 días");
  return { from: new Date(from).toISOString(), to: new Date(to).toISOString(), spanS: (to - from) / 1000 };
}

function timeZone(url: URL): string {
  const tz = url.searchParams.get("tz") ?? "UTC";
  try { new Intl.DateTimeFormat("en", { timeZone: tz }); } catch { throw new InputError("Zona horaria inválida"); }
  return tz;
}

Deno.serve(async (req) => {
  try {
    const url = new URL(req.url);
    if (req.method === "POST") {
      const auth = await authorize(req, "write");
      if (!auth) return response(401, { error: "Dispositivo no autorizado" });
      let body: unknown;
      try { body = JSON.parse(await readBody(req, 160_000)); } catch (e) {
        if (e instanceof InputError) throw e;
        return response(400, { error: "JSON inválido" });
      }
      const list = (body as { readings?: unknown })?.readings;
      if (!Array.isArray(list) || list.length === 0 || list.length > MAX_BATCH) throw new InputError("Lote inválido");
      // Valida cada paquete con el mismo contrato que bee-ingest; uno inválido no bloquea el resto.
      const valid: unknown[] = [];
      let rejected = 0;
      for (const item of list) {
        try { valid.push(validatePacket(item, auth.device.id)); } catch { rejected++; }
      }
      let stored = 0;
      if (valid.length) {
        const { data, error } = await auth.db.rpc("bee_store_history", { p_device_id: auth.device.id, p_payloads: valid });
        if (error) { console.error("history_store_error", error.code); return response(503, { error: "No se pudo guardar el historial" }); }
        stored = Number(data ?? 0);
      }
      return response(200, {
        received: list.length, stored, duplicates: valid.length - stored, rejected,
        history_interval_s: auth.device.history_interval_s,
      });
    }

    const auth = await authorize(req, "read");
    if (!auth) return response(401, { error: "Visor no autorizado" });
    const { db, device } = auth;

    if (req.method === "PUT") {
      let body: { history_interval_s?: unknown };
      try { body = JSON.parse(await readBody(req, 512)); } catch { return response(400, { error: "JSON inválido" }); }
      const seconds = body.history_interval_s;
      if (typeof seconds !== "number" || !Number.isInteger(seconds) || seconds < 30 || seconds > 3600) {
        throw new InputError("El intervalo debe estar entre 30 y 3600 s");
      }
      const { error } = await db.from("bee_devices").update({ history_interval_s: seconds }).eq("id", device.id);
      if (error) { console.error("history_config_error", error.code); return response(503, { error: "No se pudo guardar" }); }
      return response(200, { history_interval_s: seconds });
    }
    if (req.method !== "GET") return response(405, { error: "Método no permitido" });

    const action = url.searchParams.get("action") ?? "";
    switch (action) {
      case "config": {
        const { data: last } = await db.from("bee_reading_history").select("sampled_at,received_at")
          .eq("device_id", device.id).order("sampled_at", { ascending: false }).limit(1).maybeSingle();
        const { count } = await db.from("bee_reading_history").select("*", { count: "estimated", head: true })
          .eq("device_id", device.id);
        return response(200, {
          device: { id: device.id, name: device.name },
          history_interval_s: device.history_interval_s,
          last_record: last ?? null,
          total_records: count ?? 0,
          server_time: new Date().toISOString(),
        });
      }
      case "series": {
        const { from, to, spanS } = range(url);
        const unit = url.searchParams.get("unit") ?? "hour";
        if (!UNITS.has(unit)) throw new InputError("Unidad inválida");
        if (spanS / UNIT_SECONDS[unit] > 3000) throw new InputError("Demasiados intervalos: elige una unidad mayor");
        const { data, error } = await db.rpc("bee_history_series", {
          p_device_id: device.id, p_from: from, p_to: to, p_unit: unit, p_tz: timeZone(url),
        });
        if (error) throw new Error(error.message);
        return response(200, { unit, from, to, points: data ?? [] });
      }
      case "stats": {
        const { from, to } = range(url);
        const { data, error } = await db.rpc("bee_history_stats", { p_device_id: device.id, p_from: from, p_to: to });
        if (error) throw new Error(error.message);
        return response(200, { from, to, history_interval_s: device.history_interval_s, stats: (data ?? [])[0] ?? null });
      }
      case "gaps": {
        const { from, to } = range(url);
        const threshold = Math.max(60, Math.round(device.history_interval_s * 2.5));
        const { data, error } = await db.rpc("bee_history_gaps", {
          p_device_id: device.id, p_from: from, p_to: to, p_threshold_s: threshold,
        });
        if (error) throw new Error(error.message);
        return response(200, { from, to, threshold_s: threshold, gaps: data ?? [] });
      }
      case "rows": {
        const { from, to } = range(url);
        const limit = Math.min(Math.max(Number(url.searchParams.get("limit") ?? 50) | 0, 1), 1000);
        const before = url.searchParams.get("before");
        let query = db.from("bee_reading_history").select(ROW_COLUMNS)
          .eq("device_id", device.id).gte("sampled_at", from).lt("sampled_at", to);
        if (before) {
          if (!Number.isFinite(Date.parse(before))) throw new InputError("Cursor inválido");
          query = query.lt("sampled_at", new Date(Date.parse(before)).toISOString());
        }
        const { data, error } = await query.order("sampled_at", { ascending: false }).limit(limit + 1);
        if (error) throw new Error(error.message);
        const rows = data ?? [];
        const more = rows.length > limit;
        const page = more ? rows.slice(0, limit) : rows;
        return response(200, { rows: page, next_before: more ? page[page.length - 1].sampled_at : null });
      }
      default:
        throw new InputError("Acción desconocida");
    }
  } catch (error) {
    if (error instanceof InputError) return response(400, { error: error.message });
    console.error("history_unavailable", error instanceof Error ? error.message : "");
    return response(503, { error: "Servicio temporalmente no disponible" });
  }
});
