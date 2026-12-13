"use client";

// "Try the SOS loop": the real demo, acted out in the browser for jurors without two phones.
// Hold SOS on the phone, watch the alert hop to Festival HQ and land on a mini organizer
// console, press Send help and Mark resolved, and see the phone follow. Fully local: see
// simulation.ts. Nothing here talks to the network (tests/try-sos.test.mjs checks this).

import { useCallback, useEffect, useLayoutEffect, useRef, useState } from "react";
import { ArrowDown, ArrowUpRight, Download, Volume2, VolumeX } from "lucide-react";
import SosScreen from "../phone/SosScreen";
import {
  actionLabel, elapsed, legDuration, message, nextAction, NAME, BATTERY, PHONE_STEPS,
  type Leg, type Packet, type PacketKind, type Sim,
} from "./simulation";
import { armChime, chime, tick, useSosSimulation } from "./useSosSimulation";
import "./try.css";

const HOLD_MS = 2000;
const DRAIN_MS = 360;

/** Wall-clock HH:MM for a performance.now() stamp. */
function clockOf(at: number | null) {
  if (at === null) return null;
  const date = new Date(Date.now() - (performance.now() - at));
  return date.toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit" });
}

/** Re-renders once a second while `on`, for the running timers. */
function useNow(on: boolean) {
  const [now, setNow] = useState(0);
  useEffect(() => {
    if (!on) return;
    setNow(performance.now());
    const id = window.setInterval(() => setNow(performance.now()), 1000);
    return () => clearInterval(id);
  }, [on]);
  return now;
}

/**
 * The 2 s press-and-hold, as HoldSosButton in SosScreen.kt: progress tracks time exactly
 * while held, a soft tick every half second, and on early release it drains back.
 */
function useHold(onComplete: () => void) {
  const [value, setValue] = useState(0);
  const [pressed, setPressed] = useState(false);
  const v = useRef(0);
  const mode = useRef<"idle" | "hold" | "drain">("idle");
  const start = useRef(0);
  const from = useRef(0);
  const ticks = useRef(0);
  const frame = useRef(0);
  const done = useRef(onComplete);
  done.current = onComplete;

  const set = (next: number) => { v.current = next; setValue(next); };
  const loop = useCallback((time: number) => {
    if (mode.current === "hold") {
      const p = Math.min(1, (time - start.current) / HOLD_MS);
      const n = Math.floor(p * 4);
      if (n > ticks.current && p < 1) { ticks.current = n; tick(); }
      set(p);
      if (p >= 1) {
        mode.current = "idle";
        setPressed(false);
        done.current();
        return;
      }
    } else if (mode.current === "drain") {
      const k = Math.min(1, (time - start.current) / DRAIN_MS);
      set(from.current * (1 - (1 - (1 - k) ** 3)));
      if (k >= 1) { mode.current = "idle"; return; }
    } else return;
    frame.current = requestAnimationFrame(loop);
  }, []);

  const press = useCallback(() => {
    cancelAnimationFrame(frame.current);
    // Resume from wherever a drain had got to, so a quick re-press never jumps.
    start.current = performance.now() - v.current * HOLD_MS;
    ticks.current = Math.floor(v.current * 4);
    mode.current = "hold";
    setPressed(true);
    frame.current = requestAnimationFrame(loop);
  }, [loop]);

  const release = useCallback(() => {
    if (mode.current !== "hold") return;
    cancelAnimationFrame(frame.current);
    mode.current = "drain";
    from.current = v.current;
    start.current = performance.now();
    setPressed(false);
    frame.current = requestAnimationFrame(loop);
  }, [loop]);

  const reset = useCallback(() => {
    cancelAnimationFrame(frame.current);
    mode.current = "idle";
    setPressed(false);
    set(0);
  }, []);

  useEffect(() => () => cancelAnimationFrame(frame.current), []);
  return { value, pressed, press, release, reset };
}

/** The keyboard and screen-reader path, as the app's "Activate SOS?" dialog. */
function Confirm({ onCancel, onSend }: { onCancel: () => void; onSend: () => void }) {
  const [ready, setReady] = useState(false);
  const box = useRef<HTMLDivElement>(null);
  useEffect(() => {
    box.current?.querySelector<HTMLButtonElement>("button")?.focus();
    const id = window.setTimeout(() => setReady(true), HOLD_MS);
    return () => clearTimeout(id);
  }, []);
  const keys = (event: React.KeyboardEvent) => {
    if (event.key === "Escape") { event.stopPropagation(); onCancel(); return; }
    if (event.key !== "Tab") return;
    const buttons = [...(box.current?.querySelectorAll<HTMLButtonElement>("button:not(:disabled)") ?? [])];
    if (!buttons.length) return;
    const i = buttons.indexOf(document.activeElement as HTMLButtonElement);
    const next = event.shiftKey ? (i <= 0 ? buttons.length - 1 : i - 1) : (i + 1) % buttons.length;
    event.preventDefault();
    buttons[next].focus();
  };
  return (
    <div className="try-confirm" onKeyDown={keys}>
      <div ref={box} className="try-confirm-card" role="dialog" aria-modal="true" aria-labelledby="try-confirm-title" aria-describedby="try-confirm-text">
        <h4 id="try-confirm-title">Activate SOS?</h4>
        <p id="try-confirm-text" role="status">
          {ready ? "Confirm to send your emergency request." : "Confirmation is available in two seconds."}
        </p>
        <div className="try-confirm-actions">
          <button type="button" className="try-quiet" onClick={onCancel}>Cancel</button>
          <button type="button" className="try-ink" disabled={!ready} onClick={onSend} data-testid="try-confirm-send">Send SOS</button>
        </div>
      </div>
    </div>
  );
}

// The strip between the phone and the console: you, two relay phones, Festival HQ, and the
// internet hop to the dashboard. x is in % of the strip.
const NODES = [
  { x: 0, label: "You" },
  { x: 24, label: "Relay" },
  { x: 47, label: "Relay" },
  { x: 70, label: "Festival HQ" },
  { x: 100, label: "Dashboard" },
] as const;
// Other phones in the crowd around the path, for texture only (y in px, the path is at 80).
const CROWD: [number, number][] = [
  [5, 28], [12, 126], [18, 46], [27, 144], [33, 18], [39, 112], [44, 150], [52, 34],
  [59, 132], [63, 10], [76, 30], [80, 140], [89, 116], [94, 40], [36, 64], [57, 98],
];
const CROWD_LINKS: [number, number, number, number][] = (() => {
  const main = [0, 24, 47, 70].map((x): [number, number] => [x, 80]);
  const distance = (a: [number, number], b: [number, number]) => Math.hypot((a[0] - b[0]) * 4, a[1] - b[1]);
  const links: [number, number, number, number][] = [];
  CROWD.forEach((point, i) => {
    // Each phone in the crowd links to the nearest phone on the path: a quiet star of relays.
    const [near] = [...main].sort((a, b) => distance(point, a) - distance(point, b));
    // Only phones close to the path link to it; the rest stay as quiet dots.
    if (Math.abs(near[0] - point[0]) <= 9) links.push([point[0], point[1], near[0], near[1]]);
  });
  return links;
})();

const ROUTE: Record<Leg, number[]> = { "mesh-out": [0, 1, 2, 3], "mesh-back": [3, 2, 1, 0], "net-up": [3, 4], "net-down": [4, 3] };
const TONE: Record<PacketKind, string> = { sos: "danger", receipt: "ink", help: "ink", resolved: "ink" };

function Travel({ packet, reduced, rings }: { packet: Packet; reduced: boolean; rings: React.RefObject<(HTMLSpanElement | null)[]> }) {
  const dot = useRef<HTMLSpanElement>(null);
  const route = ROUTE[packet.leg];
  const a = NODES[route[0]].x;
  const b = NODES[route[route.length - 1]].x;

  useLayoutEffect(() => {
    if (reduced || !dot.current) return;
    const total = legDuration(packet.leg);
    const hops = route.length - 1;
    // Store and forward: each hop eases in and out of the phone that carries it.
    const motion = dot.current.animate(
      route.map((node, i) => ({ transform: `translate3d(${NODES[node].x}%, 0, 0)`, offset: i / hops, easing: "cubic-bezier(.45, 0, .25, 1)" })),
      { duration: total, fill: "forwards" },
    );
    const pulses = route.slice(1).map((node, i) => {
      const ring = rings.current?.[node];
      if (!ring) return null;
      ring.dataset.tone = TONE[packet.kind];
      return ring.animate(
        [{ transform: "scale(1)", opacity: .9 }, { transform: "scale(2.6)", opacity: 0 }],
        { duration: 700, delay: ((i + 1) / hops) * total - 40, easing: "cubic-bezier(.2, .8, .2, 1)" },
      );
    });
    return () => { motion.cancel(); pulses.forEach((p) => p?.cancel()); };
    // A packet's route never changes: animate once, when it appears.
  }, []);

  return (
    <>
      <span className="try-leg" data-tone={TONE[packet.kind]} style={{ left: `${Math.min(a, b)}%`, width: `${Math.abs(b - a)}%` }} />
      {!reduced && (
        <span className="try-packet" ref={dot} data-tone={TONE[packet.kind]} data-dir={b > a ? "right" : "left"}
          style={{ transform: `translate3d(${a}%, 0, 0)` }}>
          <i />
        </span>
      )}
    </>
  );
}

function Mesh({ sim, reduced }: { sim: Sim; reduced: boolean }) {
  const rings = useRef<(HTMLSpanElement | null)[]>([]);
  const open = sim.step >= 0 && sim.step < 3;
  const atHq = sim.console !== "empty";
  return (
    <div className="try-mesh" role="img"
      aria-label="Path of the message: your phone, two relay phones, Festival HQ, then online to the organizer dashboard.">
      <div className="try-mesh-track">
        <div className="try-crowd" aria-hidden="true">
          <svg viewBox="0 0 100 160" preserveAspectRatio="none">
            {CROWD_LINKS.map(([x1, y1, x2, y2], i) => <line key={i} x1={x1} y1={y1} x2={x2} y2={y2} vectorEffect="non-scaling-stroke" />)}
          </svg>
          {CROWD.map(([x, y], i) => <i key={i} style={{ left: `${x}%`, top: y }} />)}
        </div>
        <span className="try-line" style={{ left: 0, width: `${NODES[3].x}%` }} />
        <span className="try-line is-net" style={{ left: `${NODES[3].x}%`, width: `${100 - NODES[3].x}%` }} />
        <span className="try-net-label" style={{ left: `${(NODES[3].x + 100) / 2}%` }}>online</span>
        {sim.packets.map((packet) => <Travel key={packet.id} packet={packet} reduced={reduced} rings={rings} />)}
        {NODES.map((node, i) => (
          <span key={i} className={`try-node try-node-${i}`} style={{ left: `${node.x}%` }}
            data-state={i === 0 && open ? "sos" : i === 3 ? "hq" : i === 4 && atHq ? "lit" : undefined}>
            <span className="try-ring" ref={(el) => { rings.current[i] = el; }} />
            <i />
            <b>{node.label}</b>
          </span>
        ))}
      </div>
    </div>
  );
}

function Banner({ sim, now }: { sim: Sim; now: number }) {
  const sentAt = sim.consoleAt[0];
  const end = sim.console === "RESOLVED" ? sim.consoleAt[3] : now;
  const timer = sentAt !== null && end !== null ? elapsed(Math.max(0, end - sentAt)) : "0:00";
  if (sim.console === "empty") {
    return <div className="try-banner is-empty"><span>No open alerts</span></div>;
  }
  if (sim.console === "BACKEND_RECEIVED") {
    return (
      <div className="try-banner is-loud">
        <b className="try-banner-badge" aria-hidden="true"><span />SOS</b>
        <span className="try-banner-text"><strong>{NAME}</strong> · {sim.category} · battery {BATTERY}%</span>
        <span className="try-banner-time" aria-hidden="true">{timer}</span>
      </div>
    );
  }
  const helping = sim.console === "IN_PROGRESS";
  return (
    <div className="try-banner is-calm">
      <i aria-hidden="true" />
      <span className="try-banner-text"><strong>{NAME}</strong> · <em className={helping ? "is-signal" : ""}>{helping ? "Help on the way" : "Resolved"}</em></span>
      <span className="try-banner-time" aria-hidden="true">{timer}</span>
    </div>
  );
}

function Console({ sim, now, muted, onMute, onAct, onClear, id }: {
  sim: Sim; now: number; muted: boolean; onMute: () => void; onAct: () => void; onClear: () => void; id: string;
}) {
  const action = nextAction(sim);
  const reached = sim.console === "empty" ? -1 : sim.console === "BACKEND_RECEIVED" ? 1 : sim.console === "IN_PROGRESS" ? 2 : 3;
  const label = sim.waiting ? "Sending…" : action ? actionLabel(action) : sim.console === "RESOLVED" ? "Resolved" : "Send help";
  return (
    <section className="try-console" data-status={sim.console} aria-labelledby={`${id}-title`} tabIndex={-1} id={id}>
      <header className="try-console-bar">
        <span className="try-console-title" id={`${id}-title`}>Organizer console</span>
        <span className="try-chip">Simulation</span>
        <button type="button" className="try-mute" onClick={onMute} aria-pressed={!muted}
          aria-label={muted ? "Alert sound off. Turn on" : "Alert sound on. Turn off"} title={muted ? "Sound off" : "Sound on"}>
          {muted ? <VolumeX size={16} aria-hidden="true" /> : <Volume2 size={16} aria-hidden="true" />}
        </button>
      </header>
      <div className="try-map">
        <img src="/pitch/try-map.webp" alt="" width={960} height={540} loading="lazy" decoding="async" />
        {sim.console === "empty"
          ? <p className="try-map-empty"><i aria-hidden="true" />Listening for SOS</p>
          : (
            <span className={`try-pin ${sim.console === "RESOLVED" ? "is-closed" : ""}`} style={{ left: "59%", top: "53%" }}>
              <i aria-hidden="true" /><b>simulated spot</b>
            </span>
          )}
      </div>
      <Banner sim={sim} now={now} />
      <ol className="try-steps" aria-label="Progress, as on the phone">
        {PHONE_STEPS.map((step, i) => (
          <li key={step} data-done={i <= reached || undefined} data-next={(i === reached + 1 && reached >= 1 && reached < 3) || undefined}>
            <span className="try-step-dot" aria-hidden="true" />
            <span className="try-step-label">{step}</span>
            <time>{i <= reached ? clockOf(sim.consoleAt[i]) : ""}</time>
          </li>
        ))}
      </ol>
      <div className="try-actions">
        <button type="button" className="try-primary" data-testid="try-primary" onClick={onAct}
          disabled={!action || !!sim.waiting} aria-busy={!!sim.waiting || undefined}>
          {sim.waiting && <span className="try-spinner" aria-hidden="true" />}
          {label}
        </button>
        <button type="button" className="try-ghost" data-testid="try-clear" onClick={onClear}
          disabled={sim.console === "empty" && sim.step === -1}>Clear</button>
      </div>
      <p className="try-wire">
        <span>Mesh message</span>
        <code>{sim.step >= 0 ? message(sim.category) : "–"}</code>
      </p>
    </section>
  );
}

const COACH = {
  // The keyboard route is only offered where there is a keyboard (see .try-kbd in try.css).
  idle: <>Press and hold SOS for 2 seconds<span className="try-kbd"> · or Tab to it and press Enter</span></>,
  holding: "Keep holding…",
  hopping: "Hopping phone to phone…",
  console: "On the console. Press Send help",
  helping: "Help is on its way back. Press Mark resolved",
  waiting: "Festival HQ relays it through the mesh…",
  done: "Resolved. Press Done or Clear to run it again",
};

export default function TrySos({ reduced, downloadUrl, apkSize }: { reduced: boolean; downloadUrl: string | null; apkSize: string }) {
  const { sim, send, act, choose, reset } = useSosSimulation();
  const [confirming, setConfirming] = useState(false);
  const [muted, setMuted] = useState(false);
  const [clock, setClock] = useState("22:45");
  const holdButton = useRef<HTMLButtonElement>(null);
  const consoleId = "try-console";
  const active = sim.step >= 0;
  const now = useNow(active && sim.step < 3);
  const hold = useHold(send);

  // The status bar shows the juror's own time (client only, so the server HTML stays stable).
  useEffect(() => {
    const set = () => setClock(new Date().toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit" }));
    set();
    const id = window.setInterval(set, 15_000);
    return () => clearInterval(id);
  }, []);

  // One chime per new alert on the console.
  const heard = useRef(0);
  useEffect(() => {
    if (sim.alerts > heard.current) {
      heard.current = sim.alerts;
      if (!muted) chime();
    }
  }, [sim.alerts, muted]);

  const restart = useCallback(() => {
    reset();
    hold.reset();
    setConfirming(false);
    requestAnimationFrame(() => holdButton.current?.focus({ preventScroll: true }));
  }, [reset, hold]);

  const sendFromDialog = () => {
    armChime();
    setConfirming(false);
    hold.reset();
    send();
    // Focus moves to the console, where the next action will appear.
    requestAnimationFrame(() => document.getElementById(consoleId)?.focus({ preventScroll: true }));
  };

  const stateKey = !active ? (hold.pressed ? "holding" : "idle")
    : sim.waiting ? "waiting"
    : sim.console === "empty" ? "hopping"
    : sim.console === "BACKEND_RECEIVED" ? "console"
    : sim.console === "IN_PROGRESS" ? "helping" : sim.step >= 3 ? "done" : "waiting";

  const sentAt = sim.stepAt[0];
  const phoneElapsed = sentAt === null ? "0:00 since SOS"
    : sim.step >= 3 ? `Closed after ${elapsed((sim.stepAt[3] ?? sentAt) - sentAt)}`
    : `${elapsed(Math.max(0, now - sentAt))} since SOS`;

  const button = (
    <button ref={holdButton} type="button" className="try-hold" data-testid="try-hold"
      aria-label="SOS. Press and hold for two seconds, or press Enter to confirm."
      onPointerDown={(event) => {
        if (event.pointerType === "mouse" && event.button !== 0) return;
        event.currentTarget.setPointerCapture?.(event.pointerId);
        armChime();
        hold.press();
      }}
      onPointerUp={hold.release}
      onPointerCancel={hold.release}
      onLostPointerCapture={hold.release}
      onContextMenu={(event) => event.preventDefault()}
      // Keyboard and assistive tech fire click with detail 0: they get the confirmation dialog.
      onClick={(event) => { if (event.detail === 0) setConfirming(true); }}
    >
      {active && <span className="try-bloom" aria-hidden="true" />}
    </button>
  );

  return (
    <section id="try" className="try" aria-labelledby="try-title" data-reduced={reduced}>
      <div className="try-head">
        <div className="pitch-eyebrow">
          <span className="pitch-eyebrow-text">Try it</span>
          <span className="try-chip try-chip-lg">Simulation · nothing is sent</span>
        </div>
        <h2 id="try-title" className="try-title">Try the SOS loop. <span className="pitch-soft">No phones needed.</span></h2>
        <p className="try-lede">
          Hold SOS for two seconds. Watch it hop through the crowd to Festival HQ, land on the organizer console,
          and come back to the phone when you send help.
        </p>
      </div>

      <div className="try-stage" data-state={stateKey}>
        <div className="try-phone">
          <SosScreen hold={active ? 1 : hold.value} active={active ? 1 : 0} step={Math.max(0, sim.step)}
            live={{
              holdButton: button,
              pressed: hold.pressed,
              category: sim.category,
              onCategory: choose,
              onStop: restart,
              times: sim.stepAt.map(clockOf),
              elapsed: phoneElapsed,
              clock,
              overlay: confirming ? <Confirm onCancel={() => { setConfirming(false); holdButton.current?.focus(); }} onSend={sendFromDialog} /> : null,
            }} />
          <p className="try-phone-caption" data-testid="try-phone-step">
            Phone <span className={sim.step >= 1 ? "is-live" : ""}>{active ? PHONE_STEPS[Math.max(0, sim.step)] : hold.pressed ? "Holding…" : "Ready"}</span>
          </p>
        </div>

        <div className="try-middle">
          <Mesh sim={sim} reduced={reduced} />
          {stateKey === "console" || stateKey === "helping" ? (
            // On a phone the console is below the fold: the hint takes you there.
            <button type="button" className="try-coach is-action" data-testid="try-coach" key={stateKey}
              onClick={() => document.getElementById(consoleId)?.scrollIntoView({ block: "nearest", behavior: reduced ? "auto" : "smooth" })}>
              {COACH[stateKey]}<ArrowDown size={14} aria-hidden="true" />
            </button>
          ) : (
            <p className="try-coach" data-testid="try-coach" key={stateKey}>{COACH[stateKey]}</p>
          )}
        </div>

        <Console id={consoleId} sim={sim} now={now} muted={muted} onMute={() => setMuted((m) => !m)}
          onAct={() => { const a = nextAction(sim); if (a) act(a); }} onClear={restart} />
      </div>

      <p className="try-honesty">
        Simulation in your browser. Nothing is sent, the map spot is made up and the timings are shortened.
        The real loop runs phone to phone on Android.
      </p>
      <p className="pitch-sr" role="status" aria-live="polite" data-testid="try-live">{sim.announce}</p>

      <div className="try-outro">
        <h3>Now run it for real.</h3>
        <p>Two Android phones, one named Festival HQ, and the dashboard open on a laptop.</p>
        <div className="try-outro-actions">
          <a className="pitch-cta pitch-cta-primary" href={downloadUrl ?? "/airping.apk"} download="AirPing.apk">
            <Download size={19} strokeWidth={2.2} aria-hidden="true" />
            <span>Download for Android<small>APK · {apkSize} · Android 8+</small></span>
          </a>
          <a className="pitch-cta" href="/dashboard">
            <span>Open the dashboard<small>Organizer console, no login</small></span>
            <ArrowUpRight size={19} aria-hidden="true" />
          </a>
        </div>
      </div>
      <footer className="try-footer">
        <span>AirPing · Festival Connectivity · NIBIRU 2027</span>
        <a href="#signal">Back to the start</a>
      </footer>
    </section>
  );
}
