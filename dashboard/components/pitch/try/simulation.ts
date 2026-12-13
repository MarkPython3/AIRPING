// The SOS loop, simulated in the browser. Pure: no React, no timers, no network.
//
// It mirrors the real two-phone demo step for step:
//   1. Holding SOS sends "SOS from <name> · <Category> · battery N%" as a mesh message that
//      hops phone to phone to Festival HQ (SosDemo.kt).
//   2. Festival HQ sends a delivery receipt back over the mesh (the phone then reads
//      "Organizers have it") and posts the alert online, where the dashboard shows it.
//   3. "Send help" and "Mark resolved" go online to Festival HQ, which relays them back over
//      the mesh, and the phone moves to "Help on the way" and then "Resolved".
//
// `reduce` returns the next state plus the timers to start. The hook (useSosSimulation.ts)
// owns the clock, so this file can be tested without one (tests/try-sos.test.mjs).

export const CATEGORIES = ["Not sure", "Medical", "Security", "Other"] as const;
export type Category = (typeof CATEGORIES)[number];

export const NAME = "You";
export const BATTERY = 64;
/** One mesh hop, in ms. Real hops take longer: the page says the timings are shortened. */
export const HOP_MS = 380;
export const MESH_HOPS = 3; // you -> relay -> relay -> Festival HQ
/** Festival HQ <-> dashboard over the internet. */
export const NET_MS = 620;

/** The legs a packet can travel. "mesh" is between the phones, "net" is HQ <-> dashboard. */
export type Leg = "mesh-out" | "mesh-back" | "net-up" | "net-down";
export type PacketKind = "sos" | "receipt" | "help" | "resolved";
export type Packet = { id: number; kind: PacketKind; leg: Leg };

/** What the organizer console shows. Same names as the dashboard's SosStatus where they exist. */
export type ConsoleStatus = "empty" | "BACKEND_RECEIVED" | "IN_PROGRESS" | "RESOLVED";
export type Update = "IN_PROGRESS" | "RESOLVED";

/** The phone's four steps, word for word (SosProgress.kt, lib/sos/types.ts PHONE_STEPS). */
export const PHONE_STEPS = ["Sent", "Organizers have it", "Help on the way", "Resolved"] as const;
export type Step = -1 | 0 | 1 | 2 | 3;

export type Sim = {
  category: Category;
  /** -1 until the hold completes, then the index into PHONE_STEPS. */
  step: Step;
  console: ConsoleStatus;
  /** A dashboard update on its way to Festival HQ (the console shows "Sending…"). */
  waiting: Update | null;
  packets: Packet[];
  nextId: number;
  /** When each phone step was reached, in ms (the hook's clock). */
  stepAt: [number | null, number | null, number | null, number | null];
  /** When the console saw each step: the alert's own time, received, help sent, resolved. */
  consoleAt: [number | null, number | null, number | null, number | null];
  /** Latest sentence for the live region. */
  announce: string;
  /** Bumped when the console receives a new alert, so the UI can chime once. */
  alerts: number;
};

export type SimEvent =
  | { type: "category"; category: Category }
  | { type: "send"; at: number }
  | { type: "arrive"; id: number; at: number }
  | { type: "action"; status: Update; at: number }
  | { type: "reset" };

export type Timer = { delay: number; event: SimEvent };
export type Result = { sim: Sim; timers: Timer[] };

export const initial = (category: Category = "Medical"): Sim => ({
  category,
  step: -1,
  console: "empty",
  waiting: null,
  packets: [],
  nextId: 1,
  stepAt: [null, null, null, null],
  consoleAt: [null, null, null, null],
  announce: "",
  alerts: 0,
});

/** The exact text the mesh carries (SosDemo.alert). */
export const message = (category: Category, name = NAME, battery = BATTERY) =>
  `SOS from ${name} · ${category} · battery ${battery}%`;

export const legDuration = (leg: Leg) => (leg.startsWith("mesh") ? HOP_MS * MESH_HOPS : NET_MS);

/** How long a full round takes, for tests and the e2e script. */
export const TIMING = {
  /** hold complete -> alert on the console */
  toConsole: HOP_MS * MESH_HOPS + NET_MS,
  /** hold complete -> phone reads "Organizers have it" */
  toReceipt: HOP_MS * MESH_HOPS * 2,
  /** dashboard action -> phone shows it */
  toPhone: NET_MS + HOP_MS * MESH_HOPS,
};

function launch(sim: Sim, kind: PacketKind, leg: Leg): { sim: Sim; timer: (at: number) => Timer } {
  const packet = { id: sim.nextId, kind, leg };
  return {
    sim: { ...sim, nextId: sim.nextId + 1, packets: [...sim.packets, packet] },
    timer: (at) => ({ delay: legDuration(leg), event: { type: "arrive", id: packet.id, at: at + legDuration(leg) } }),
  };
}

function reach(sim: Sim, step: Step, at: number): Sim {
  if (step <= sim.step) return sim;
  const stepAt = [...sim.stepAt] as Sim["stepAt"];
  for (let i = sim.step + 1; i <= step; i++) stepAt[i] = at;
  return { ...sim, step, stepAt };
}

const ignore = (sim: Sim): Result => ({ sim, timers: [] });

export function reduce(sim: Sim, event: SimEvent): Result {
  switch (event.type) {
    case "reset":
      return { sim: { ...initial(sim.category), alerts: sim.alerts, announce: "Simulation reset. Hold SOS to start again." }, timers: [] };

    case "category":
      // The category is chosen before sending, as in the app.
      return sim.step === -1 ? { sim: { ...sim, category: event.category }, timers: [] } : ignore(sim);

    case "send": {
      if (sim.step !== -1) return ignore(sim);
      const sent = reach({ ...sim, announce: `SOS sent: ${message(sim.category)}. It hops phone to phone toward Festival HQ.` }, 0, event.at);
      const { sim: next, timer } = launch(sent, "sos", "mesh-out");
      return { sim: next, timers: [timer(event.at)] };
    }

    case "action": {
      const allowed = (event.status === "IN_PROGRESS" && sim.console === "BACKEND_RECEIVED") ||
        (event.status === "RESOLVED" && sim.console === "IN_PROGRESS");
      if (!allowed || sim.waiting) return ignore(sim);
      const label = event.status === "IN_PROGRESS" ? "Send help" : "Mark resolved";
      const { sim: next, timer } = launch(
        { ...sim, waiting: event.status, announce: `${label}: the dashboard posts it to Festival HQ.` },
        event.status === "IN_PROGRESS" ? "help" : "resolved", "net-down");
      return { sim: next, timers: [timer(event.at)] };
    }

    case "arrive": {
      const packet = sim.packets.find((p) => p.id === event.id);
      if (!packet) return ignore(sim); // a stale timer from before a reset
      const rest = { ...sim, packets: sim.packets.filter((p) => p.id !== event.id) };
      const at = event.at;

      if (packet.kind === "sos" && packet.leg === "mesh-out") {
        // Festival HQ: a receipt back to the phone, and the alert up to the dashboard.
        const a = launch({ ...rest, announce: "Festival HQ received it over the mesh and posts it online." }, "receipt", "mesh-back");
        const b = launch(a.sim, "sos", "net-up");
        return { sim: b.sim, timers: [a.timer(at), b.timer(at)] };
      }
      if (packet.kind === "sos" && packet.leg === "net-up") {
        return { sim: { ...rest, console: "BACKEND_RECEIVED", consoleAt: [sim.stepAt[0], at, null, null], alerts: sim.alerts + 1,
          announce: `New SOS on the organizer console: ${NAME}, ${sim.category}, battery ${BATTERY}%. Send help is ready.` }, timers: [] };
      }
      if (packet.kind === "receipt") {
        return { sim: { ...reach(rest, 1, at), announce: "On the phone: Organizers have it." }, timers: [] };
      }
      if (packet.leg === "net-down") {
        // The update reached Festival HQ: the console shows the new status, and HQ relays it.
        const status: Update = packet.kind === "help" ? "IN_PROGRESS" : "RESOLVED";
        const consoleAt = [...sim.consoleAt] as Sim["consoleAt"];
        consoleAt[status === "IN_PROGRESS" ? 2 : 3] = at;
        const { sim: next, timer } = launch({ ...rest, console: status, waiting: null, consoleAt,
          announce: "Festival HQ relays it back through the mesh." }, packet.kind, "mesh-back");
        return { sim: next, timers: [timer(at)] };
      }
      if (packet.leg === "mesh-back") {
        const step: Step = packet.kind === "help" ? 2 : 3;
        return { sim: { ...reach(rest, step, at), announce: `On the phone: ${PHONE_STEPS[step]}.` }, timers: [] };
      }
      return { sim: rest, timers: [] };
    }
  }
}

/** The one thing the organizer can do next, as on the dashboard (components/sos/actions.ts). */
export const nextAction = (sim: Sim): Update | null =>
  sim.console === "BACKEND_RECEIVED" ? "IN_PROGRESS" : sim.console === "IN_PROGRESS" ? "RESOLVED" : null;

export const actionLabel = (status: Update) => (status === "IN_PROGRESS" ? "Send help" : "Mark resolved");

/** m:ss, as the dashboard's formatElapsed. */
export function elapsed(ms: number) {
  const s = Math.max(0, Math.floor(ms / 1000));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}
