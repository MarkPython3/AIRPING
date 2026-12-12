import { createHash, createHmac, createPrivateKey, randomBytes, sign, timingSafeEqual, type KeyObject } from "node:crypto";
import { mkdirSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { DatabaseSync } from "node:sqlite";
import type { SosCategory, SosDashboardSnapshot, SosIncident, SosStatus } from "./types";

export class ApiError extends Error {
  readonly status: number;

  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
const validId = (id: string) => uuid.test(id) && id !== "00000000-0000-0000-0000-000000000000";
const secretHash = /^[a-f0-9]{64}$/;
const categories = new Set(["UNSPECIFIED", "MEDICAL", "SECURITY", "OTHER"]);
const sessionCookie = "airping_sos";
const sessionSeconds = 8 * 60 * 60;
const digest = (value: string) => createHash("sha256").update(value).digest();
const equals = (first: string, second: string) => timingSafeEqual(digest(first), digest(second));
const windows = new Map<string, { started: number; count: number }>();

function limit(key: string, capacity: number, interval: number) {
  const now = Date.now();
  const entry = windows.get(key);
  if (!entry || now >= entry.started + interval) {
    windows.set(key, { started: now, count: 1 });
  } else if (entry.count >= capacity) {
    throw new ApiError(429, "Too many requests");
  } else {
    entry.count++;
  }
}

function organizerKey(): string {
  const key = process.env.AIRPING_ORGANIZER_SECRET;
  if (!key || key.length < 24) throw new ApiError(503, "Organizer access requires configuration");
  return key;
}

function signSession(value: string) {
  return createHmac("sha256", organizerKey()).update("airping.sos.session/" + value).digest("base64url");
}

export function requireOrganizer(req: Request) {
  const cookies = req.headers.get("cookie")?.split(";").map((cookie) => cookie.trim()) ?? [];
  const session = cookies.find((cookie) => cookie.startsWith(sessionCookie + "="))?.slice(sessionCookie.length + 1);
  const [expires, nonce, signature, extra] = session?.split(".") ?? [];
  if (!expires || !nonce || !signature || extra !== undefined || !/^\d{10}$/.test(expires) ||
      !/^[\w-]{32}$/.test(nonce) || Number(expires) <= Date.now() / 1000 ||
      !equals(signature, signSession(expires + "." + nonce))) {
    throw new ApiError(401, "Organizer sign-in required");
  }
}

export function requireSameOrigin(req: Request) {
  const origin = process.env.AIRPING_DASHBOARD_ORIGIN ?? new URL(req.url).origin;
  if (req.headers.get("origin") !== origin) throw new ApiError(403, "Invalid request origin");
  const url = new URL(origin);
  if (url.protocol !== "https:" && !["localhost", "127.0.0.1", "[::1]"].includes(url.hostname)) {
    throw new ApiError(403, "Organizer HTTPS required");
  }
}

export function organizerLogin(req: Request, password: unknown): Response {
  requireSameOrigin(req);
  if (typeof password !== "string" || password.length > 256 || !equals(password, organizerKey())) {
    limit("failed-logins", 30, 60_000);
    throw new ApiError(401, "Organizer sign-in failed");
  }
  const value = Math.floor(Date.now() / 1000 + sessionSeconds) + "." + randomBytes(24).toString("base64url");
  return new Response(null, {
    status: 204,
    headers: {
      "Cache-Control": "no-store",
      "Set-Cookie": sessionCookie + "=" + value + "." + signSession(value) +
        "; HttpOnly; Secure; SameSite=Strict; Path=/api/sos; Max-Age=" + sessionSeconds,
    },
  });
}

export function organizerLogout(req: Request): Response {
  requireSameOrigin(req);
  return new Response(null, { status: 204, headers: {
    "Cache-Control": "no-store",
    "Set-Cookie": sessionCookie + "=; HttpOnly; Secure; SameSite=Strict; Path=/api/sos; Max-Age=0",
  } });
}

export function requireGateway(req: Request): string {
  const id = req.headers.get("x-airping-gateway");
  const token = req.headers.get("authorization");
  if (!id || !validId(id) || !token || !/^Bearer [A-Za-z0-9_-]{32,128}$/.test(token)) {
    throw new ApiError(401, "Gateway authentication required");
  }
  let gateways: Record<string, unknown>;
  try {
    gateways = JSON.parse(process.env.AIRPING_GATEWAY_TOKENS ?? "{}");
  } catch {
    throw new ApiError(503, "Gateway authentication requires configuration");
  }
  const expected = gateways?.[id];
  if (typeof expected !== "string" || expected.length < 32 || !equals(token.slice(7), expected)) {
    throw new ApiError(401, "Gateway authentication required");
  }
  limit("gateway:" + id, 300, 60_000);
  return id;
}

let authorityKey: KeyObject | undefined;

export function gatewaySnapshot(incident: SosIncident): SosIncident & { backendSignature: string } {
  if (!authorityKey) {
    try {
      const encoded = process.env.AIRPING_SOS_SIGNING_KEY ?? "";
      authorityKey = createPrivateKey({ key: Buffer.from(encoded, "base64url"), format: "der", type: "pkcs8" });
      if (authorityKey.asymmetricKeyType !== "rsa" || authorityKey.asymmetricKeyDetails?.modulusLength !== 3072) {
        authorityKey = undefined;
        throw new Error();
      }
    } catch {
      throw new ApiError(503, "SOS signing requires configuration");
    }
  }
  const bytes = Buffer.from([
    "AIRPING-SOS-STATUS/1", incident.id, incident.participantId, incident.status,
    incident.revision, incident.acknowledgedAt ?? 0, incident.cancellationRequested ? 1 : 0,
    incident.cancellationRevision,
  ].join("\n"), "utf8");
  return { ...incident, backendSignature: sign("sha256", bytes, authorityKey).toString("base64url") };
}

function database(): DatabaseSync {
  const global = globalThis as typeof globalThis & { airpingSosDb?: DatabaseSync };
  if (global.airpingSosDb) return global.airpingSosDb;
  const path = resolve(process.env.AIRPING_SOS_DB ?? ".airping/sos.sqlite");
  mkdirSync(dirname(path), { recursive: true, mode: 0o700 });
  const db = new DatabaseSync(path);
  db.exec(`
    PRAGMA busy_timeout = 5000;
    PRAGMA journal_mode = WAL;
    PRAGMA foreign_keys = ON;
    CREATE TABLE IF NOT EXISTS incidents (
      id TEXT PRIMARY KEY, participantId TEXT NOT NULL, displayName TEXT NOT NULL,
      category TEXT NOT NULL, createdAt INTEGER NOT NULL, expiresAt INTEGER NOT NULL,
      battery INTEGER, proof TEXT NOT NULL, receivedAt INTEGER NOT NULL,
      acknowledgedAt INTEGER, resolvedAt INTEGER, cancellationRequested INTEGER NOT NULL DEFAULT 0,
      cancellationRevision INTEGER NOT NULL DEFAULT 0, status TEXT NOT NULL,
      revision INTEGER NOT NULL DEFAULT 1
    );
    CREATE INDEX IF NOT EXISTS incident_receipt ON incidents(receivedAt DESC);
    CREATE INDEX IF NOT EXISTS incident_participant ON incidents(participantId, receivedAt);
    CREATE TABLE IF NOT EXISTS gateway_routes (
      gatewayId TEXT NOT NULL, id TEXT NOT NULL REFERENCES incidents(id), confirmedRevision INTEGER NOT NULL DEFAULT 0,
      PRIMARY KEY(gatewayId, id)
    );
  `);
  global.airpingSosDb = db;
  return db;
}

type Row = Omit<SosIncident, "battery" | "cancellationRequested" | "location" | "version"> & {
  proof: string; battery: number | null; cancellationRequested: number;
};

function incident(row: Row): SosIncident {
  const { proof: _proof, battery, cancellationRequested, ...data } = row;
  return { ...data, version: 1, ...(battery === null ? {} : { battery }),
    cancellationRequested: !!cancellationRequested, location: null };
}

function getRow(db: DatabaseSync, id: string): Row | undefined {
  return db.prepare("SELECT * FROM incidents WHERE id = ?").get(id) as Row | undefined;
}

function atomic<T>(action: (db: DatabaseSync) => T): T {
  const db = database();
  db.exec("BEGIN IMMEDIATE");
  try {
    const result = action(db);
    db.exec("COMMIT");
    return result;
  } catch (error) {
    db.exec("ROLLBACK");
    throw error;
  }
}

export async function readJson(req: Request): Promise<Record<string, unknown>> {
  if (req.headers.get("content-type")?.split(";")[0] !== "application/json") {
    throw new ApiError(415, "JSON required");
  }
  const reader = req.body?.getReader();
  if (!reader) throw new ApiError(400, "JSON body required");
  const decoder = new TextDecoder("utf-8", { fatal: true });
  let size = 0;
  let text = "";
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > 4096) {
        await reader.cancel();
        throw new ApiError(413, "Request too large");
      }
      text += decoder.decode(value, { stream: true });
    }
    const value = JSON.parse(text + decoder.decode());
    if (!value || Array.isArray(value) || typeof value !== "object") throw new Error();
    return value;
  } catch (error) {
    if (error instanceof ApiError) throw error;
    throw new ApiError(400, "Invalid JSON");
  } finally {
    reader.releaseLock();
  }
}

export async function respond(action: () => Response | Promise<Response>): Promise<Response> {
  try {
    return await action();
  } catch (error) {
    const known = error instanceof ApiError;
    return json({ error: known ? error.message : "SOS storage unavailable" }, known ? error.status : 503);
  }
}

export function json(data: unknown, status = 200) {
  return Response.json(data, { status, headers: { "Cache-Control": "no-store" } });
}

export function listIncidents(): SosIncident[] {
  return (database().prepare(`
    SELECT * FROM incidents
    ORDER BY status IN ('RESOLVED', 'CANCELLED'), receivedAt DESC LIMIT 500
  `).all() as Row[]).map(incident);
}

export function dashboardSnapshot(): SosDashboardSnapshot {
  const counts = database().prepare(`
    SELECT COUNT(*) FILTER(WHERE status NOT IN ('CANCELLED', 'RESOLVED')) AS active,
           COUNT(*) FILTER(WHERE status = 'BACKEND_RECEIVED') AS pending,
           COUNT(*) FILTER(WHERE status = 'RESOLVED') AS resolved
    FROM incidents
  `).get() as SosDashboardSnapshot["counts"];
  return { incidents: listIncidents(), counts: { ...counts } };
}

export function findIncident(id: string): SosIncident {
  const row = validId(id) ? getRow(database(), id) : undefined;
  if (!row) throw new ApiError(404, "Incident not found");
  return incident(row);
}

export function ingest(gateway: string, body: Record<string, unknown>) {
  const { id, participantId, displayName, category, version, createdAt, expiresAt,
    gatewayReceivedAt, proof, battery = null, cancellationRevision = 0 } = body;
  const now = Date.now();
  const safeTime = (value: unknown): value is number =>
    typeof value === "number" && Number.isSafeInteger(value) && value > 0;
  if (typeof id !== "string" || !validId(id) || typeof participantId !== "string" ||
      !validId(participantId) || typeof displayName !== "string" || displayName !== displayName.trim() ||
      displayName.length < 1 || displayName.length > 32 || /[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]/u.test(displayName) ||
      typeof category !== "string" || !categories.has(category) || version !== 1 ||
      typeof proof !== "string" || !secretHash.test(proof) ||
      !safeTime(createdAt) || !safeTime(expiresAt) || !safeTime(gatewayReceivedAt) ||
      createdAt > gatewayReceivedAt + 300_000 || gatewayReceivedAt > now + 300_000 ||
      expiresAt <= createdAt || expiresAt - createdAt > 3_600_000 || gatewayReceivedAt >= expiresAt ||
      (battery !== null && (typeof battery !== "number" || !Number.isInteger(battery) || battery < 0 || battery > 100)) ||
      (cancellationRevision !== 0 && cancellationRevision !== 1)) {
    throw new ApiError(400, "Invalid SOS envelope");
  }

  return atomic((db) => {
    const old = getRow(db, id);
    if (old) {
      if (old.participantId !== participantId || old.displayName !== displayName || old.category !== category ||
          old.createdAt !== createdAt || old.expiresAt !== expiresAt || old.battery !== battery ||
          !equals(old.proof, proof)) throw new ApiError(409, "Conflicting incident data");
      if (cancellationRevision > old.cancellationRevision &&
          old.status !== "CANCELLED" && old.status !== "RESOLVED") {
        db.prepare(`UPDATE incidents SET cancellationRequested = 1, cancellationRevision = ?,
          revision = revision + 1 WHERE id = ?`).run(cancellationRevision, id);
      }
    } else {
      const recent = db.prepare("SELECT COUNT(*) AS count FROM incidents WHERE participantId = ? AND receivedAt > ?")
        .get(participantId, now - 60 * 60_000);
      if (Number(recent?.count) >= 5) throw new ApiError(429, "Participant incident limit reached");
      db.prepare(`INSERT INTO incidents
        (id, participantId, displayName, category, createdAt, expiresAt, battery, proof, receivedAt,
          cancellationRequested, cancellationRevision, status)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'BACKEND_RECEIVED')`)
        .run(id, participantId, displayName, category as SosCategory, createdAt, expiresAt, battery, proof, now,
          cancellationRevision, cancellationRevision);
    }
    db.prepare("INSERT OR IGNORE INTO gateway_routes (gatewayId, id) VALUES (?, ?)").run(gateway, id);
    return { data: incident(getRow(db, id)!), created: !old };
  });
}

export function changeIncident(id: string, expectedRevision: unknown, action: unknown): SosIncident {
  if (!validId(id) || typeof expectedRevision !== "number" || !Number.isSafeInteger(expectedRevision)) {
    throw new ApiError(400, "Incident revision required");
  }
  return atomic((db) => {
    const row = getRow(db, id);
    if (!row) throw new ApiError(404, "Incident not found");
    if (row.revision !== expectedRevision) throw new ApiError(409, "Incident changed. Reload and retry");
    let status: SosStatus = row.status;
    let { acknowledgedAt, resolvedAt, cancellationRequested } = row;
    if (action === "ACKNOWLEDGE" && row.status === "BACKEND_RECEIVED") {
      status = "OPERATOR_ACKNOWLEDGED";
      acknowledgedAt = Date.now();
    } else if (action === "IN_PROGRESS" && row.status === "OPERATOR_ACKNOWLEDGED") {
      status = "IN_PROGRESS";
    } else if (action === "RESOLVED" && (row.status === "IN_PROGRESS" || row.status === "OPERATOR_ACKNOWLEDGED")) {
      status = "RESOLVED";
      resolvedAt = Date.now();
      cancellationRequested = 0;
    } else if (cancellationRequested && action === "CANCELLED") {
      status = "CANCELLED";
      cancellationRequested = 0;
    } else if (cancellationRequested && action === "DECLINE_CANCEL") {
      cancellationRequested = 0;
    } else {
      throw new ApiError(409, "Incident action is unavailable");
    }
    db.prepare(`UPDATE incidents SET status = ?, acknowledgedAt = ?, resolvedAt = ?,
      cancellationRequested = ?, revision = revision + 1 WHERE id = ?`)
      .run(status, acknowledgedAt, resolvedAt, cancellationRequested, id);
    return incident(getRow(db, id)!);
  });
}

export function gatewayUpdates(gateway: string): SosIncident[] {
  return (database().prepare(`SELECT incidents.* FROM gateway_routes
    JOIN incidents USING (id) WHERE gatewayId = ? AND incidents.revision > confirmedRevision
    ORDER BY incidents.receivedAt LIMIT 64`).all(gateway) as Row[]).map(incident);
}

export function confirmGatewayUpdate(gateway: string, id: unknown, revision: unknown) {
  if (typeof id !== "string" || !validId(id) || typeof revision !== "number" ||
      !Number.isSafeInteger(revision) || revision < 1) throw new ApiError(400, "Invalid confirmation");
  const updated = database().prepare(`UPDATE gateway_routes
    SET confirmedRevision = MAX(confirmedRevision, ?)
    WHERE gatewayId = ? AND id = ? AND ? <= (SELECT revision FROM incidents WHERE id = ?)`)
    .run(revision, gateway, id, revision, id);
  if (!updated.changes) throw new ApiError(404, "Gateway route or revision not found");
}
