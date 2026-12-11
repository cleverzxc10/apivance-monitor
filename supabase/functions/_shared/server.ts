import { createClient } from "npm:@supabase/supabase-js@2.119.1";
import { isUuid } from "./validation.ts";

export const response = (status: number, body: unknown) => new Response(JSON.stringify(body), {
  status, headers: { "Content-Type": "application/json", "Cache-Control": "no-store" },
});
export function adminClient() {
  const url = Deno.env.get("SUPABASE_URL");
  const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !key) throw new Error("Configuración de servidor no disponible");
  return createClient(url, key, { auth: { persistSession: false, autoRefreshToken: false } });
}
export async function authorize(req: Request, mode: "read" | "write") {
  const deviceId = new URL(req.url).searchParams.get("device_id") ?? "";
  const token = req.headers.get("x-bee-token") ?? "";
  if (!isUuid(deviceId) || !/^[0-9a-f]{64}$/.test(token)) return null;
  const hash = Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(token))))
    .map((b) => b.toString(16).padStart(2, "0")).join("");
  const db = adminClient();
  const { data, error } = await db.from("bee_devices").select("id,name,audio_requested_until,history_interval_s")
    .eq("id", deviceId).eq("enabled", true)
    .eq(mode === "read" ? "read_token_hash" : "write_token_hash", hash).maybeSingle();
  if (error) throw new Error("No se pudo verificar el dispositivo");
  return data ? { db, device: data } : null;
}

/** Canal Realtime privado por dispositivo para el audio remoto (solo rol de servicio). */
export const audioChannelName = (deviceId: string) => `bee-audio:${deviceId}`;
/** Duración de cada solicitud de audio; las apps la renuevan cada pocos segundos. */
export const AUDIO_REQUEST_MS = 15_000;
