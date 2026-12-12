// Rehearsal without a phone: sends one synthetic SOS to the running local dashboard.
//   node scripts/fake-sos.mjs [config-directory] ["Name"]
import { randomBytes, randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { request } from "node:https";
import { resolve } from "node:path";
import { loadEnvFile } from "node:process";

const dir = resolve(process.argv[2] ?? ".airping/demo");
loadEnvFile(resolve(dir, "backend.env"));
const [gateway, token] = Object.entries(JSON.parse(process.env.AIRPING_GATEWAY_TOKENS))[0];
const now = Date.now();
const body = JSON.stringify({
  id: randomUUID(), participantId: randomUUID(), displayName: process.argv[3] ?? "Rehearsal (no phone)",
  category: "UNSPECIFIED", version: 1, createdAt: now, expiresAt: now + 600_000, gatewayReceivedAt: now,
  proof: randomBytes(32).toString("hex"),
});

request("https://127.0.0.1:3443/api/sos", {
  method: "POST",
  ca: readFileSync(resolve(dir, "tls-cert.pem")),
  headers: {
    "content-type": "application/json", "content-length": Buffer.byteLength(body),
    "x-airping-gateway": gateway, authorization: "Bearer " + token,
  },
}, (res) => {
  console.log(res.statusCode === 201 ? "SOS sent" : "Failed with status " + res.statusCode);
  res.resume();
}).end(body);
