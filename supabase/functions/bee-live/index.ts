import { AUDIO_REQUEST_MS, audioChannelName, authorize, response } from "../_shared/server.ts";

Deno.serve(async (req) => {
  if (req.method !== "GET") return response(405, { error: "Usar GET" });
  try {
    const authorized = await authorize(req, "read");
    if (!authorized) return response(401, { error: "Visor no autorizado" });
    const { db, device } = authorized;
    const snapshot = async () => {
      const { data, error } = await db.from("bee_latest_readings").select("*").eq("device_id", device.id).maybeSingle();
      if (error) throw new Error("snapshot_unavailable");
      return { type: "snapshot", server_time: new Date().toISOString(), device: { id: device.id, name: device.name }, reading: data };
    };
    if (req.headers.get("upgrade")?.toLowerCase() !== "websocket") {
      return response(200, await snapshot());
    }
    const { socket, response: upgrade } = Deno.upgradeWebSocket(req);
    let closed = false;
    let lastReceived = -Infinity;
    let heartbeat: number | undefined;
    let lifetime: number | undefined;
    const send = (value: unknown) => {
      if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify(value));
    };
    const channel = db.channel(`bee-${device.id}-${crypto.randomUUID()}`)
      .on("postgres_changes", { event: "*", schema: "public", table: "bee_latest_readings", filter: `device_id=eq.${device.id}` }, (change) => {
        const reading = change.new as { received_at?: string };
        const received = Date.parse(reading.received_at ?? "");
        if (Number.isFinite(received) && received > lastReceived) {
          lastReceived = received;
          send({ type: "telemetry", server_time: new Date().toISOString(), device: { id: device.id, name: device.name }, reading });
        }
      });
    // Audio remoto: solo se reenvía a esta conexión mientras la app renueva "audio_listen".
    let audioChannel: ReturnType<typeof db.channel> | null = null;
    let listenUntil = 0;
    let lastRequestWrite = 0;
    const requestAudio = async () => {
      listenUntil = Date.now() + AUDIO_REQUEST_MS;
      if (!audioChannel) {
        audioChannel = db.channel(audioChannelName(device.id), { config: { private: true } })
          .on("broadcast", { event: "audio" }, (message) => {
            if (Date.now() > listenUntil) return;
            const payload = message.payload as { seq?: number; data?: string };
            if (typeof payload?.data === "string") send({ type: "audio", seq: payload.seq ?? 0, data: payload.data });
          })
          .subscribe();
      }
      if (Date.now() - lastRequestWrite > 4000) {
        lastRequestWrite = Date.now();
        const until = new Date(Date.now() + AUDIO_REQUEST_MS).toISOString();
        const { error } = await db.from("bee_devices").update({ audio_requested_until: until }).eq("id", device.id);
        if (error) console.error("audio_request_error", error.code);
      }
    };
    socket.onmessage = (event) => {
      if (typeof event.data !== "string" || event.data.length > 256) return;
      let message: { type?: string };
      try { message = JSON.parse(event.data); } catch { return; }
      if (message.type === "audio_listen") requestAudio().catch(() => {});
      else if (message.type === "audio_stop") listenUntil = 0;
    };
    const cleanup = () => {
      if (closed) return;
      closed = true;
      clearInterval(heartbeat); clearTimeout(lifetime);
      db.removeChannel(channel).catch(() => {});
      if (audioChannel) db.removeChannel(audioChannel).catch(() => {});
    };
    socket.onopen = () => {
      heartbeat = setInterval(() => send({ type: "heartbeat", server_time: new Date().toISOString() }), 15000);
      lifetime = setTimeout(() => { send({ type: "reconnect" }); socket.close(1000, "refresh"); }, 90000);
      channel.subscribe(async (status) => {
        if (closed) return;
        if (status === "SUBSCRIBED") {
          try {
            const current = await snapshot();
            const received = current.reading ? Date.parse(current.reading.received_at) : -Infinity;
            if (received >= lastReceived) { lastReceived = received; send(current); }
          } catch { socket.close(1011, "snapshot unavailable"); }
        } else if (status === "CHANNEL_ERROR" || status === "TIMED_OUT") {
          send({ type: "error", message: "Reconectando con la colmena" });
          socket.close(1011, "realtime unavailable");
        }
      });
    };
    socket.onclose = cleanup;
    socket.onerror = cleanup;
    return upgrade;
  } catch {
    console.error("live_unavailable");
    return response(503, { error: "Servicio temporalmente no disponible" });
  }
});
