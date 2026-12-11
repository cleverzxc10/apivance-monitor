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

