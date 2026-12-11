import { adminClient, response } from "../_shared/server.ts";
import { release } from "./release-config.ts";

async function sha256(bytes: Uint8Array): Promise<string> {
  return Array.from(new Uint8Array(await crypto.subtle.digest("SHA-256", bytes)))
    .map((b) => b.toString(16).padStart(2, "0")).join("");
}

// Publicación privada de un único APK identificado por tamaño y hash.
// La capacidad de publicación es distinta de las de sensores y visor.
Deno.serve(async (req) => {
  if (req.method !== "POST") return response(404, { error: "No disponible" });
  const token = req.headers.get("x-release-token") ?? "";
  if (!/^[0-9a-f]{64}$/.test(token) || await sha256(new TextEncoder().encode(token)) !== release.upload_token_hash) {
    return response(401, { error: "Publicación no autorizada" });
  }
  try {
    if (Number(req.headers.get("content-length")) !== release.size) return response(413, { error: "Tamaño de APK no permitido" });
    const bytes = new Uint8Array(await req.arrayBuffer());
    if (bytes.byteLength !== release.size || await sha256(bytes) !== release.sha256) return response(400, { error: "El APK no coincide con la versión aprobada" });
    const db = adminClient();
    const bucketName = "bee-releases";
    const { data: bucket } = await db.storage.getBucket(bucketName);
    if (!bucket) {
      const { error } = await db.storage.createBucket(bucketName, {
        public: false, fileSizeLimit: 33554432,
        allowedMimeTypes: ["application/vnd.android.package-archive"],
      });
      if (error) return response(503, { error: "No se pudo preparar la descarga privada" });
    }
    const path = `${release.sha256}/${release.filename}`;
    const { error: uploadError } = await db.storage.from(bucketName).upload(path, bytes, {
      contentType: "application/vnd.android.package-archive", upsert: false,
    });
    if (uploadError && String(uploadError.statusCode) !== "409") return response(503, { error: "No se pudo guardar el APK" });
    const { data, error } = await db.storage.from(bucketName).createSignedUrl(path, 86400, { download: release.filename });
    if (error || !data) return response(503, { error: "No se pudo crear el enlace" });
    return response(200, {
      url: data.signedUrl, expires_in_seconds: 86400,
      filename: release.filename, sha256: release.sha256, size: release.size,
    });
  } catch {
    return response(503, { error: "Publicación temporalmente no disponible" });
  }
});
