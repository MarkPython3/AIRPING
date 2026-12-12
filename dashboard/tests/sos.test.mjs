import assert from "node:assert/strict";
import { randomBytes, randomUUID } from "node:crypto";
import { spawnSync } from "node:child_process";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { after, test } from "node:test";
import {
  changeIncident, confirmGatewayUpdate, dashboardSnapshot, findIncident, gatewayUpdates, ingest, listIncidents,
  readJson, requireGateway, requireLocal, requireSameOrigin,
} from "../lib/sos/server.ts";

const directory = mkdtempSync(join(tmpdir(), "airping-test-"));
process.env.AIRPING_SOS_DB = join(directory, "sos.sqlite");
// The database stays open until the process ends; on Windows it can only be deleted afterwards.
after(() => { try { rmSync(directory, { recursive: true, force: true }); } catch {} });

const gateway = randomUUID();
const second = randomUUID();
const token = randomBytes(32).toString("base64url");
process.env.AIRPING_GATEWAY_TOKENS = JSON.stringify({ [gateway]: token });
process.env.AIRPING_DASHBOARD_ORIGIN = "https://localhost:3443";
const url = "https://localhost:3443/api/sos";

function alert() {
  const now = Date.now();
  return {
    id: randomUUID(), participantId: randomUUID(), displayName: "Synthetic participant",
    category: "MEDICAL", createdAt: now - 1000, expiresAt: now + 30_000, gatewayReceivedAt: now,
    version: 1, proof: randomBytes(32).toString("hex"),
  };
}

test("gateways need their key; the dashboard only answers this computer", () => {
  const anonymous = new Request(url);
  assert.throws(() => requireGateway(anonymous), { status: 401 });
  assert.doesNotThrow(() => requireLocal(anonymous));
  assert.throws(() => requireLocal(new Request("https://festival.example/api/sos")), { status: 403 });
  const request = new Request(url, { headers: {
    origin: "https://localhost:3443", host: "localhost:3443", "x-airping-gateway": gateway, authorization: "Bearer " + token,
  } });
  assert.equal(requireGateway(request), gateway);
  assert.doesNotThrow(() => requireSameOrigin(request));
  assert.throws(() => requireSameOrigin(new Request(url, { headers: { origin: "https://evil.example", host: "localhost:3443" } })), { status: 403 });
  assert.throws(() => requireSameOrigin(new Request(url)), { status: 403 });
});

test("idempotent ingest with durable state and isolated gateway delivery cursors", () => {
  const packet = alert();
  const first = ingest(gateway, packet);
  assert.equal(first.created, true);
  assert.equal(first.data.status, "BACKEND_RECEIVED");
  assert.equal(first.data.location, null);
  assert.equal("proof" in first.data, false);
  assert.deepEqual(ingest(gateway, packet), { data: first.data, created: false });
  assert.deepEqual(ingest(second, packet), { data: first.data, created: false });
  assert.throws(() => ingest(gateway, { ...packet, proof: "0".repeat(64) }), { status: 409 });

  const ack = changeIncident(packet.id, 1, "ACKNOWLEDGE");
  assert.equal(ack.revision, 2);
  assert.equal(ack.status, "OPERATOR_ACKNOWLEDGED");
  assert.ok(ack.acknowledgedAt);
  assert.throws(() => changeIncident(packet.id, 1, "IN_PROGRESS"), { status: 409 });
  assert.equal(gatewayUpdates(gateway).find((row) => row.id === packet.id)?.revision, 2);
  confirmGatewayUpdate(gateway, packet.id, 2);
  confirmGatewayUpdate(gateway, packet.id, 1);
  assert.equal(gatewayUpdates(gateway).some((row) => row.id === packet.id), false);
  assert.equal(gatewayUpdates(second).some((row) => row.id === packet.id), true);
  const busy = changeIncident(packet.id, 2, "IN_PROGRESS");
  assert.equal(gatewayUpdates(gateway).find((row) => row.id === packet.id)?.revision, busy.revision);
  const resolved = changeIncident(packet.id, 3, "RESOLVED");
  assert.equal(resolved.acknowledgedAt, ack.acknowledgedAt);
  const worker = spawnSync(process.execPath, ["--input-type=module", "-e", `
    import { findIncident } from ${JSON.stringify(new URL("../lib/sos/server.ts", import.meta.url).href)};
    process.stdout.write(JSON.stringify(findIncident(process.argv[1])));
  `, packet.id], { encoding: "utf8" });
  assert.equal(worker.status, 0, worker.stderr);
  assert.deepEqual(JSON.parse(worker.stdout), resolved);
  assert.equal(listIncidents().filter((row) => row.id === packet.id).length, 1);
  assert.deepEqual(dashboardSnapshot().counts, { active: 0, pending: 0, resolved: 1 });
});

test("cancellation versions survive reordered retransmissions and organizer decisions", () => {
  const packet = alert();
  assert.throws(() => ingest(gateway, { ...packet, expiresAt: packet.createdAt }), { status: 400 });
  assert.throws(() => ingest(gateway, { ...packet, displayName: "Bad\u0000name" }), { status: 400 });

  const { data: first } = ingest(gateway, { ...packet, cancellationRevision: 1 });
  assert.equal(first.cancellationRequested, true);
  assert.deepEqual(ingest(gateway, packet).data, first);
  const rejected = changeIncident(packet.id, 1, "DECLINE_CANCEL");
  assert.equal(rejected.cancellationRequested, false);
  assert.deepEqual(ingest(second, { ...packet, cancellationRevision: 1 }).data, rejected);
  assert.throws(() => changeIncident(packet.id, 2, "CANCELLED"), { status: 409 });

  const other = alert();
  ingest(gateway, other);
  const pending = ingest(gateway, { ...other, cancellationRevision: 1 }).data;
  assert.equal(changeIncident(other.id, pending.revision, "CANCELLED").status, "CANCELLED");
  assert.equal(findIncident(other.id).cancellationRequested, false);
});

test("request bodies are bounded and strictly parsed", async () => {
  const request = (body) => new Request(url, { method: "POST", body,
    headers: { "content-type": "application/json" } });
  assert.deepEqual(await readJson(request('{"value":1}')), { value: 1 });
  await assert.rejects(readJson(request("[")), { status: 400 });
  await assert.rejects(readJson(request('{"value":"' + "x".repeat(5000) + '"}')), { status: 413 });
});
