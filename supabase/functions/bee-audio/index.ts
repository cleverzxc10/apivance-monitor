import { audioChannelName, authorize, response } from "../_shared/server.ts";

// Recibe bloques de audio del ESP32 (1 s, estéreo, IMA-ADPCM) y los retransmite por un canal
// Realtime privado al que solo bee-live (rol de servicio) está suscrito.
const MAX_BYTES = 40_000;

function toBase64(bytes: Uint8Array): string {
  let binary = "";
  for (let i = 0; i < bytes.length; i += 0x8000) {
    binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  }
  return btoa(binary);
}

/** Valida la cabecera "BA" v1 y devuelve la secuencia, o null si el bloque no es coherente. */
export function inspectChunk(bytes: Uint8Array): { seq: number; channels: number; rate: number; frames: number } | null {
  if (bytes.length < 16 || bytes[0] !== 0x42 || bytes[1] !== 0x41 || bytes[2] !== 1) return null;
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const channels = bytes[3];
  const seq = view.getUint32(4, true);
  const rate = view.getUint16(8, true);
  const frames = view.getUint16(10, true);
  if (channels < 1 || channels > 2 || rate !== 16000 || frames < 1600 || frames > 32000) return null;
  const expected = 12 + 4 * channels + channels * Math.ceil(frames / 2);
  return bytes.length === expected ? { seq, channels, rate, frames } : null;
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return response(405, { error: "Usar POST" });
  try {
    const authorized = await authorize(req, "write");
    if (!authorized) return response(401, { error: "Dispositivo no autorizado" });
    const reader = req.body?.getReader();
    if (!reader) return response(400, { error: "Falta el bloque" });
    const chunks: Uint8Array[] = [];
    let size = 0;
    while (true) {
      const next = await reader.read();
      if (next.done) break;
      size += next.value.byteLength;
      if (size > MAX_BYTES) { await reader.cancel(); return response(413, { error: "Bloque demasiado grande" }); }
      chunks.push(next.value);
    }
    const bytes = new Uint8Array(size);
    let offset = 0;
    for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
    const info = inspectChunk(bytes);
    if (!info) return response(400, { error: "Bloque de audio inválido" });

    const { db, device } = authorized;
    const listen = Date.parse(device.audio_requested_until ?? "") > Date.now();
    if (listen) {
      const channel = db.channel(audioChannelName(device.id), { config: { private: true } });
      const payload = { seq: info.seq, data: toBase64(bytes) };
      // Sin suscribirse, el envío usa la API REST de Realtime (un mensaje por bloque).
      const sender = channel as unknown as { httpSend?: (event: string, payload: unknown) => Promise<unknown> };
      if (typeof sender.httpSend === "function") await sender.httpSend("audio", payload);
      else await channel.send({ type: "broadcast", event: "audio", payload });
      await db.removeChannel(channel);
    }
    return response(200, { listen });
  } catch {
    console.error("audio_unavailable");
    return response(503, { error: "Servicio temporalmente no disponible" });
  }
});
