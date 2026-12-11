import { authorize, response } from "../_shared/server.ts";
import { InputError, validatePacket } from "../_shared/validation.ts";

Deno.serve(async (req) => {
  if (req.method !== "POST") return response(405, { error: "Usar POST" });
  try {
    const authorized = await authorize(req, "write");
    if (!authorized) return response(401, { error: "Dispositivo no autorizado" });
    const reader = req.body?.getReader();
    if (!reader) return response(400, { error: "Falta el paquete" });
    const chunks: Uint8Array[] = [];
    let size = 0;
    while (true) {
      const next = await reader.read();
      if (next.done) break;
      size += next.value.byteLength;
      if (size > 16384) { await reader.cancel(); return response(413, { error: "Paquete demasiado grande" }); }
      chunks.push(next.value);
    }
    const bytes = new Uint8Array(size);
    let offset = 0;
    for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
    let body: unknown;
    try { body = JSON.parse(new TextDecoder().decode(bytes)); }
    catch { return response(400, { error: "JSON inválido" }); }
    const payload = validatePacket(body, authorized.device.id);
    const { data, error } = await authorized.db.rpc("bee_ingest_reading", {
      p_device_id: authorized.device.id, p_payload: payload,
    });
    if (error) { console.error("ingest_database_error", error.code); return response(503, { error: "No se pudo guardar la lectura" }); }
    const audio = Date.parse(authorized.device.audio_requested_until ?? "") > Date.now();
    return response(200, { accepted: data.length > 0, received_at: data[0]?.received_at ?? null, audio,
      history_interval_s: authorized.device.history_interval_s });
  } catch (error) {
    if (error instanceof InputError) return response(400, { error: error.message });
    console.error("ingest_unavailable");
    return response(503, { error: "Servicio temporalmente no disponible" });
  }
});
