// The "Try the SOS loop" sandbox on the pitch page: the pure simulation must walk the same
// steps as the real demo, ignore out-of-order input, and survive a reset mid-flight.
//   node --test tests/try-sos.test.mjs
import assert from "node:assert/strict";
import test from "node:test";
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { initial, message, nextAction, reduce, TIMING, NET_MS, PHONE_STEPS, elapsed } from "../components/pitch/try/simulation.ts";
import { PHONE_STEPS as CONSOLE_STEPS } from "../lib/sos/types.ts";

/** Runs events through the reducer with a fake clock, firing timers in time order. */
function run(events) {
  let sim = initial();
  let queue = [];
  const log = [];
  const apply = (event) => {
    const result = reduce(sim, event);
    sim = result.sim;
    queue.push(...result.timers.map((t) => t.event));
    queue.sort((a, b) => a.at - b.at);
    log.push({ type: event.type, step: sim.step, console: sim.console, at: event.at });
  };
  for (const event of events) {
    // Fire every timer due before this event.
    while (queue.length && event.at !== undefined && queue[0].at <= event.at) apply(queue.shift());
    if (event.type === "flush") continue;
    apply(event);
  }
  while (queue.length) apply(queue.shift());
  return { sim, log };
}

test("the phone uses the console's four step names", () => {
  assert.deepEqual([...PHONE_STEPS], [...CONSOLE_STEPS]);
});

test("the mesh message is the one SosDemo.alert builds", () => {
  assert.equal(message("Medical"), "SOS from You · Medical · battery 64%");
  assert.equal(message("Not sure", "Ana", 12), "SOS from Ana · Not sure · battery 12%");
});

test("a full loop: hold, HQ, console, send help, resolved", () => {
  const { sim, log } = run([
    { type: "send", at: 0 },
    { type: "flush", at: 10_000 },
    { type: "action", status: "IN_PROGRESS", at: 10_000 },
    { type: "flush", at: 20_000 },
    { type: "action", status: "RESOLVED", at: 20_000 },
  ]);
  assert.equal(sim.step, 3);
  assert.equal(sim.console, "RESOLVED");
  assert.equal(sim.packets.length, 0);
  assert.equal(sim.alerts, 1);
  // Order of what the juror sees.
  const consoleAt = log.find((l) => l.console === "BACKEND_RECEIVED").at;
  const receiptAt = log.find((l) => l.step === 1).at;
  assert.equal(consoleAt, TIMING.toConsole);
  assert.equal(receiptAt, TIMING.toReceipt);
  assert.equal(log.find((l) => l.step === 2).at, 10_000 + TIMING.toPhone);
  assert.equal(log.find((l) => l.step === 3).at, 20_000 + TIMING.toPhone);
  assert.deepEqual(sim.stepAt, [0, TIMING.toReceipt, 10_000 + TIMING.toPhone, 20_000 + TIMING.toPhone]);
  // The console moves first (when Festival HQ echoes the update), the phone after the mesh hops.
  assert.deepEqual(sim.consoleAt, [0, TIMING.toConsole, 10_000 + NET_MS, 20_000 + NET_MS]);
});

test("organizer actions only work in order, and one at a time", () => {
  let { sim } = run([{ type: "send", at: 0 }]);
  assert.equal(nextAction(sim), "IN_PROGRESS");
  // Resolve before help: ignored.
  assert.equal(reduce(sim, { type: "action", status: "RESOLVED", at: 5000 }).sim, sim);
  const first = reduce(sim, { type: "action", status: "IN_PROGRESS", at: 5000 });
  assert.equal(first.sim.waiting, "IN_PROGRESS");
  assert.equal(first.timers.length, 1);
  // A double click while the first is in flight: ignored.
  assert.equal(reduce(first.sim, { type: "action", status: "IN_PROGRESS", at: 5001 }).timers.length, 0);
  // Nothing to do on an empty console.
  assert.equal(nextAction(initial()), null);
  assert.equal(reduce(initial(), { type: "action", status: "IN_PROGRESS", at: 0 }).timers.length, 0);
});

test("sending twice does nothing; the category locks once sent", () => {
  const once = reduce(initial(), { type: "send", at: 0 });
  assert.equal(reduce(once.sim, { type: "send", at: 1 }).timers.length, 0);
  assert.equal(reduce(once.sim, { type: "category", category: "Security" }).sim.category, "Medical");
  const picked = reduce(initial(), { type: "category", category: "Security" }).sim;
  assert.match(reduce(picked, { type: "send", at: 0 }).sim.announce, /SOS from You · Security · battery 64%/);
});

test("a reset mid-flight drops packets, and stale timers are ignored", () => {
  const sent = reduce(initial(), { type: "send", at: 0 });
  const reset = reduce(sent.sim, { type: "reset" }).sim;
  assert.equal(reset.step, -1);
  assert.equal(reset.packets.length, 0);
  const late = reduce(reset, sent.timers[0].event);
  assert.equal(late.sim, reset);
  assert.equal(late.timers.length, 0);
});

test("elapsed reads like the dashboard", () => {
  assert.equal(elapsed(0), "0:00");
  assert.equal(elapsed(65_400), "1:05");
});

test("the sandbox never reaches the network", () => {
  // The pitch's try folder must not import the live SOS hook, the topic, or fetch anything.
  const dir = new URL("../components/pitch/try/", import.meta.url).pathname;
  for (const file of readdirSync(dir)) {
    const source = readFileSync(join(dir, file), "utf8");
    assert.doesNotMatch(source, /ntfy|EventSource|fetch\(|XMLHttpRequest|sendBeacon|WebSocket|\buseSos\b|MESH_TOPIC/, file);
  }
});
