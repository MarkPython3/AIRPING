import assert from "node:assert/strict";
import { createPrivateKey, createPublicKey, randomBytes, randomUUID, verify } from "node:crypto";

const origin = process.env.AIRPING_DASHBOARD_ORIGIN;
const authority = createPublicKey(createPrivateKey({
  key: Buffer.from(process.env.AIRPING_SOS_SIGNING_KEY ?? "", "base64url"),
  format: "der", type: "pkcs8",
}));
const [gateway, token] = Object.entries(JSON.parse(process.env.AIRPING_GATEWAY_TOKENS ?? "{}"))[0] ?? [];
assert.ok(origin && gateway && token && process.env.AIRPING_ORGANIZER_SECRET, "Load the local demo environment");
const gatewayHeaders = { "x-airping-gateway": gateway, authorization: "Bearer " + token };
const send = (path, method, headers, body) => fetch(origin + path, {
  method, headers: body === undefined ? headers : { ...headers, "content-type": "application/json" },
  body: body === undefined ? undefined : JSON.stringify(body),
  signal: AbortSignal.timeout(20_000),
});

assert.equal((await send("/api/sos", "GET", {})).status, 401);
const login = await send("/api/sos/session", "POST", { origin }, { password: process.env.AIRPING_ORGANIZER_SECRET });
assert.equal(login.status, 204);
const operator = { origin, cookie: login.headers.get("set-cookie").split(";")[0] };
const stream = await send("/api/sos/stream", "GET", operator);
assert.equal(stream.status, 200);
assert.match(stream.headers.get("content-type"), /text\/event-stream/);
const reader = stream.body.getReader();
let pending = "";
const decoder = new TextDecoder();
async function observe(id, status) {
  while (true) {
    const boundary = pending.indexOf("\n\n");
    if (boundary < 0) {
      const chunk = await reader.read();
      assert.equal(chunk.done, false);
      pending += decoder.decode(chunk.value, { stream: true });
    } else {
      const event = pending.slice(0, boundary);
      pending = pending.slice(boundary + 2);
      if (event.startsWith("data: ")) {
        const match = JSON.parse(event.slice(6)).incidents.find((incident) => incident.id === id);
        if (match?.status === status) return match;
      }
    }
  }
}

try {
  const now = Date.now();
  const id = randomUUID();
  const message = {
    id, participantId: randomUUID(), displayName: "Synthetic SOS API smoke test", category: "MEDICAL",
    version: 1, createdAt: now, expiresAt: now + 60_000, gatewayReceivedAt: now,
    proof: randomBytes(32).toString("hex"),
  };
  assert.equal((await send("/api/sos", "POST", gatewayHeaders, message)).status, 201);
  assert.equal((await send("/api/sos", "POST", gatewayHeaders, message)).status, 200);
  const seen = await observe(id, "BACKEND_RECEIVED");
  assert.equal(seen.location, null);
  const ack = await send(`/api/sos/${id}/acknowledge`, "POST", operator, { revision: seen.revision });
  assert.equal(ack.status, 200);
  const acknowledged = await observe(id, "OPERATOR_ACKNOWLEDGED");
  const pull = await send("/api/sos/gateway", "GET", gatewayHeaders);
  assert.equal(pull.status, 200);
  const revision = (await pull.json()).find((row) => row.id === id && row.revision === acknowledged.revision);
  assert.ok(revision);
  const bytes = Buffer.from(["AIRPING-SOS-STATUS/1", id, message.participantId, "OPERATOR_ACKNOWLEDGED",
    revision.revision, revision.acknowledgedAt, 0, 0].join("\n"), "utf8");
  assert.ok(verify("sha256", bytes, authority, Buffer.from(revision.backendSignature, "base64url")));
  assert.equal((await send("/api/sos/gateway", "POST", gatewayHeaders, { id, revision: acknowledged.revision })).status, 200);
  const after = await send("/api/sos/gateway", "GET", gatewayHeaders);
  assert.equal((await after.json()).some((row) => row.id === id && row.revision === acknowledged.revision), false);
  assert.equal((await send(`/api/sos/${id}/status`, "PATCH", operator,
    { action: "RESOLVED", revision: acknowledged.revision })).status, 200);
  await observe(id, "RESOLVED");
  process.stdout.write("SOS HTTP smoke test passed through real API, SSE, organizer acknowledgement and gateway polling.\n");
} finally {
  await reader.cancel();
}
