// The console's four-step progress must match the phone's SOS screen word for word.
//   node --test tests/progress.test.mjs
import assert from "node:assert/strict";
import test from "node:test";
import { formatElapsed, PHONE_STEPS, progressOf, responseSeconds, stageOf } from "../lib/sos/types.ts";

const base = {
  version: 1, id: "mesh-abc-1000", participantId: "abc", displayName: "Ana", category: "MEDICAL",
  createdAt: 1_000, expiresAt: 3_601_000, receivedAt: 4_000, acknowledgedAt: null, resolvedAt: null,
  cancellationRequested: false, cancellationRevision: 0, status: "BACKEND_RECEIVED", revision: 0, location: null,
};

test("labels are the phone's", () => {
  assert.deepEqual([...PHONE_STEPS], ["Sent", "Organizers have it", "Help on the way", "Resolved"]);
});

test("a new alert has reached the organizers and waits for help", () => {
  const p = progressOf(base);
  assert.equal(p.step, 1);
  assert.equal(p.stopped, false);
  assert.deepEqual(p.steps.map((s) => s.done), [true, true, false, false]);
  assert.deepEqual(p.steps.map((s) => s.at), [1_000, 4_000, null, null]);
  assert.equal(p.steps[2].next, true);
  assert.equal(stageOf(base).tone, "danger");
});

test("help on the way and resolved light the later steps with their times", () => {
  const helping = { ...base, status: "IN_PROGRESS", acknowledgedAt: 17_000 };
  assert.equal(progressOf(helping).step, 2);
  assert.equal(progressOf(helping).steps[2].at, 17_000);
  assert.equal(responseSeconds(helping), 13);
  assert.equal(stageOf(helping).label, "Help on the way");
  const done = { ...helping, status: "RESOLVED", resolvedAt: 60_000 };
  assert.equal(progressOf(done).step, 3);
  assert.deepEqual(progressOf(done).steps.map((s) => s.done), [true, true, true, true]);
  assert.equal(progressOf(done).steps.some((s) => s.next), false);
});

test("a stopped alert keeps the steps it reached and says who stopped it", () => {
  const stopped = { ...base, status: "CANCELLED", cancellationRequested: true, stoppedAt: 9_000 };
  const p = progressOf(stopped);
  assert.equal(p.stopped, true);
  assert.equal(p.step, 1);
  assert.equal(p.steps.some((s) => s.next), false);
  assert.equal(stageOf(stopped).label, "Stopped by sender");
  assert.equal(stageOf({ ...stopped, id: "server-1" }).label, "Cancelled");
  assert.equal(progressOf({ ...stopped, acknowledgedAt: 5_000 }).step, 2);
  assert.equal(responseSeconds(stopped), null);
});

test("elapsed time reads like a stopwatch", () => {
  assert.equal(formatElapsed(0), "0:00");
  assert.equal(formatElapsed(75), "1:15");
  assert.equal(formatElapsed(3725), "1:02:05");
  assert.equal(formatElapsed(-4), "0:00");
});
