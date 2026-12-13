"use client";
// Mesh traffic: messages hopping phone to phone across the crowd.
//
// About one person in six carries AirPing (the green points of the people layer). Every
// message picks a phone, then hops to another phone within Bluetooth range, heading roughly
// one way, three to six times; a packet of light runs each link, each phone it reaches gives
// a small ring, and the links fade once it lands. An open SOS sends its own red chain from
// the alert toward Festival HQ, over and over, the way the real relay carries it.
//
// The traffic is simulated (like the crowd itself, and labelled so on the map), but the rules
// follow the app: range-limited hops, a hop count cap, and HQ as the only phone online.
// One canvas, redrawn every frame only while something is in flight; it stops with the tab
// hidden, when the layer is off, and entirely under prefers-reduced-motion.
import L from "leaflet";
import { useEffect, useRef, type RefObject } from "react";
import { useMap } from "react-leaflet";
import type { Crowd } from "@/lib/simulation";
import type { Theme } from "@/lib/useTheme";
import { MAP_SIZE, toLatLng } from "@/lib/zonesConfig";

interface Props {
  crowd: RefObject<Crowd | null>;
  show: boolean;
  theme: Theme;
  /** Incident mode: chatter fades back, the SOS chain stays bright. */
  dim: boolean;
  /** Open alerts, in map pixels. */
  sos: { x: number; y: number }[];
  /** Where Festival HQ's phone is, in map pixels. */
  hq: [number, number];
  /** Hops relayed in the last minute, reported about once a second. */
  onRate?: (perMinute: number) => void;
}

/** Every sixth person carries the app: the same rule colours them in the people layer. */
export const carriesApp = (i: number) => i % 6 === 0;

const BUCKET = 40; // map px; one bucket is about 18 m
const GRID = Math.ceil(MAP_SIZE / BUCKET);
const RANGE_MIN = 16;
const RANGE_MAX = 58; // about 26 m: a phone-to-phone link in a crowd
const HOP_MS = 260;
const SOS_HOP_MS = 170;
const LINGER_MS = 1100;
const MAX_CHAT = 40;

interface Message {
  hops: number[]; // person indices; an SOS ends with -1, standing for HQ
  start: number;
  hopMs: number;
  sos: boolean;
}

export default function MeshLayer(props: Props) {
  const map = useMap();
  const settings = useRef(props);
  settings.current = props;

  useEffect(() => {
    const pane = map.getPane("mesh") ?? map.createPane("mesh");
    pane.style.zIndex = "360";
    pane.style.pointerEvents = "none";
    const canvas = document.createElement("canvas");
    canvas.style.position = "absolute";
    canvas.style.transition = "opacity 450ms cubic-bezier(0.2, 0.8, 0.2, 1)";
    pane.appendChild(canvas);
    const ctx = canvas.getContext("2d")!;
    const calm = window.matchMedia("(prefers-reduced-motion: reduce)");

    // Spatial index of the app carriers, rebuilt a few times a second as people walk.
    let counts = new Int32Array(GRID * GRID + 1);
    let members = new Int32Array(0);
    let indexedAt = -1;
    const index = (c: Crowd, now: number) => {
      if (now - indexedAt < 400) return;
      indexedAt = now;
      counts = new Int32Array(GRID * GRID + 1);
      const { x, y, here } = c;
      const cell = (i: number) => Math.min(GRID - 1, Math.max(0, (y[i] / BUCKET) | 0)) * GRID + Math.min(GRID - 1, Math.max(0, (x[i] / BUCKET) | 0));
      for (let i = 0; i < x.length; i += 6) if (here[i]) counts[cell(i) + 1]++;
      for (let k = 1; k <= GRID * GRID; k++) counts[k] += counts[k - 1];
      members = new Int32Array(counts[GRID * GRID]);
      const fill = counts.slice();
      for (let i = 0; i < x.length; i += 6) if (here[i]) members[fill[cell(i)]++] = i;
    };

    /** A neighbour of `from` in range, as far as possible along `angle` (with some wobble). */
    const nextHop = (c: Crowd, from: number, angle: number, used: Set<number>) => {
      const fx = c.x[from], fy = c.y[from];
      const bx = (fx / BUCKET) | 0, by = (fy / BUCKET) | 0;
      let best = -1, bestScore = -Infinity;
      const dx0 = Math.cos(angle), dy0 = Math.sin(angle);
      for (let gy = by - 2; gy <= by + 2; gy++) {
        if (gy < 0 || gy >= GRID) continue;
        for (let gx = bx - 2; gx <= bx + 2; gx++) {
          if (gx < 0 || gx >= GRID) continue;
          const k = gy * GRID + gx;
          for (let m = counts[k]; m < counts[k + 1]; m++) {
            const j = members[m];
            if (used.has(j)) continue;
            const dx = c.x[j] - fx, dy = c.y[j] - fy;
            const d = Math.hypot(dx, dy);
            if (d < RANGE_MIN || d > RANGE_MAX) continue;
            const along = (dx * dx0 + dy * dy0) / d;
            if (along < 0.45) continue;
            const score = along * d + Math.random() * 14;
            if (score > bestScore) { bestScore = score; best = j; }
          }
        }
      }
      return best;
    };

    const randomCarrier = () => (members.length ? members[(Math.random() * members.length) | 0] : -1);

    const nearestCarrier = (c: Crowd, x: number, y: number) => {
      const bx = (x / BUCKET) | 0, by = (y / BUCKET) | 0;
      let best = -1, bestD = Infinity;
      for (let gy = by - 1; gy <= by + 1; gy++) for (let gx = bx - 1; gx <= bx + 1; gx++) {
        if (gx < 0 || gy < 0 || gx >= GRID || gy >= GRID) continue;
        const k = gy * GRID + gx;
        for (let m = counts[k]; m < counts[k + 1]; m++) {
          const j = members[m];
          const d = Math.hypot(c.x[j] - x, c.y[j] - y);
          if (d < bestD) { bestD = d; best = j; }
        }
      }
      return best;
    };

    const chat = (c: Crowd, now: number): Message | null => {
      const first = randomCarrier();
      if (first < 0) return null;
      const angle = Math.random() * Math.PI * 2;
      const hops = [first];
      const used = new Set(hops);
      const length = 3 + ((Math.random() * 4) | 0);
      for (let h = 0; h < length; h++) {
        const j = nextHop(c, hops[hops.length - 1], angle + (Math.random() - 0.5) * 0.6, used);
        if (j < 0) break;
        hops.push(j);
        used.add(j);
      }
      return hops.length >= 3 ? { hops, start: now, hopMs: HOP_MS * (0.8 + Math.random() * 0.5), sos: false } : null;
    };

    const sosChain = (c: Crowd, x: number, y: number, now: number): Message | null => {
      const [hx, hy] = settings.current.hq;
      const first = nearestCarrier(c, x, y);
      if (first < 0) return null;
      const hops = [first];
      const used = new Set(hops);
      for (let h = 0; h < 30; h++) {
        const at = hops[hops.length - 1];
        if (Math.hypot(c.x[at] - hx, c.y[at] - hy) < RANGE_MAX) break;
        const j = nextHop(c, at, Math.atan2(hy - c.y[at], hx - c.x[at]), used);
        if (j < 0) break;
        hops.push(j);
        used.add(j);
      }
      hops.push(-1);
      return { hops, start: now, hopMs: SOS_HOP_MS, sos: true };
    };

    let messages: Message[] = [];
    const sosTimers = new Map<string, number>();
    const landed: number[] = []; // timestamps of hops, for the rate
    let lastRate = 0;
    let since = 0; // when the layer started counting
    let frame = 0;
    let shown = false;

    const draw = (now: number) => {
      frame = requestAnimationFrame(draw);
      const { crowd, show, theme, dim, sos, hq, onRate } = settings.current;
      const c = crowd.current;
      const off = !show || !c || document.hidden || calm.matches;
      if (off) {
        if (shown) { ctx.clearRect(0, 0, canvas.width, canvas.height); shown = false; }
        messages = [];
        since = 0;
        landed.length = 0;
        return;
      }
      index(c, now);
      if (!since) since = now;

      // Spawn chatter, and one SOS chain per open alert every couple of seconds.
      const chatting = messages.filter((m) => !m.sos).length;
      if (chatting < MAX_CHAT && Math.random() < 0.4) {
        const m = chat(c, now);
        if (m) messages.push(m);
      }
      const live = new Set<string>();
      for (const s of sos) {
        const key = `${Math.round(s.x)}:${Math.round(s.y)}`;
        live.add(key);
        if ((sosTimers.get(key) ?? 0) <= now) {
          const m = sosChain(c, s.x, s.y, now);
          if (m) messages.push(m);
          sosTimers.set(key, now + Math.max(1800, (m?.hops.length ?? 8) * SOS_HOP_MS + 500));
        }
      }
      for (const key of sosTimers.keys()) if (!live.has(key)) sosTimers.delete(key);

      const size = map.getSize();
      const ratio = window.devicePixelRatio || 1;
      const width = Math.round(size.x * ratio), height = Math.round(size.y * ratio);
      if (canvas.width !== width || canvas.height !== height) {
        canvas.width = width;
        canvas.height = height;
        canvas.style.width = `${size.x}px`;
        canvas.style.height = `${size.y}px`;
      }
      L.DomUtil.setPosition(canvas, map.containerPointToLayerPoint([0, 0]));
      const origin = map.latLngToContainerPoint(toLatLng(0, 0));
      const scale = (map.latLngToContainerPoint(toLatLng(MAP_SIZE, 0)).x - origin.x) / MAP_SIZE;
      const k = ratio * scale, ox = ratio * origin.x, oy = ratio * origin.y;
      const px = (i: number) => (i < 0 ? hq[0] : c.x[i]) * k + ox;
      const py = (i: number) => (i < 0 ? hq[1] : c.y[i]) * k + oy;

      ctx.setTransform(1, 0, 0, 1, 0, 0);
      ctx.clearRect(0, 0, width, height);
      const dark = theme === "dark";
      ctx.globalCompositeOperation = dark ? "lighter" : "source-over";
      ctx.lineCap = "round";
      const green = dark ? "79,215,135" : "19,137,74";
      const red = dark ? "255,107,87" : "196,50,31";
      const u = ratio * Math.min(1.8, Math.max(1, scale * 1.6));

      // Festival HQ: the one phone with internet, breathing slowly.
      const hx = px(-1), hy = py(-1);
      const breath = (now % 2400) / 2400;
      ctx.strokeStyle = `rgba(${green},${0.5 * (1 - breath)})`;
      ctx.lineWidth = 1.2 * u;
      ctx.beginPath(); ctx.arc(hx, hy, (6 + breath * 22) * u, 0, Math.PI * 2); ctx.stroke();
      ctx.fillStyle = `rgba(${green},0.95)`;
      ctx.beginPath(); ctx.arc(hx, hy, 3.4 * u, 0, Math.PI * 2); ctx.fill();
      ctx.globalCompositeOperation = "source-over";
      ctx.font = `600 ${10 * ratio}px var(--font-mono, ui-monospace), ui-monospace, monospace`;
      ctx.fillStyle = dark ? "rgba(245,245,246,0.82)" : "rgba(11,11,12,0.8)";
      ctx.textAlign = "center";
      ctx.fillText("FESTIVAL HQ", hx, hy + 20 * u);
      ctx.textAlign = "start";
      ctx.globalCompositeOperation = dark ? "lighter" : "source-over";

      const keep: Message[] = [];
      for (const m of messages) {
        const legs = m.hops.length - 1;
        const elapsed = now - m.start;
        const travel = legs * m.hopMs;
        if (elapsed > travel + LINGER_MS) continue;
        keep.push(m);
        const reached = Math.min(legs, Math.floor(elapsed / m.hopMs));
        const fade = elapsed > travel ? 1 - (elapsed - travel) / LINGER_MS : 1;
        const tint = m.sos ? red : green;
        const quiet = dim && !m.sos ? 0.3 : 1;

        // Links already crossed.
        ctx.strokeStyle = `rgba(${tint},${(m.sos ? 0.85 : 0.62) * fade * quiet})`;
        ctx.lineWidth = (m.sos ? 1.8 : 1.3) * u;
        ctx.beginPath();
        ctx.moveTo(px(m.hops[0]), py(m.hops[0]));
        for (let h = 1; h <= reached; h++) ctx.lineTo(px(m.hops[h]), py(m.hops[h]));
        ctx.stroke();

        // A ring where the packet just arrived; a bigger one where it lands.
        for (let h = 0; h <= reached; h++) {
          const since = elapsed - h * m.hopMs;
          const end = h === legs;
          const life = end ? 900 : 420;
          if (since < 0 || since > life) continue;
          const t = since / life;
          ctx.strokeStyle = `rgba(${tint},${(end ? 0.9 : 0.7) * (1 - t) * quiet})`;
          ctx.lineWidth = 1.1 * u;
          ctx.beginPath();
          ctx.arc(px(m.hops[h]), py(m.hops[h]), (2 + t * (end ? 16 : 7)) * u, 0, Math.PI * 2);
          ctx.stroke();
        }

        // The packet itself, with a short comet tail along the current link.
        if (reached < legs) {
          const p = (elapsed - reached * m.hopMs) / m.hopMs;
          const a = m.hops[reached], b = m.hops[reached + 1];
          const ax = px(a), ay = py(a), bx = px(b), by = py(b);
          const x = ax + (bx - ax) * p, y = ay + (by - ay) * p;
          const tail = Math.max(0, p - 0.45);
          ctx.strokeStyle = `rgba(${tint},${0.85 * quiet})`;
          ctx.lineWidth = (m.sos ? 1.8 : 1.4) * u;
          ctx.beginPath();
          ctx.moveTo(ax + (bx - ax) * tail, ay + (by - ay) * tail);
          ctx.lineTo(x, y);
          ctx.stroke();
          ctx.fillStyle = `rgba(${tint},${0.3 * quiet})`;
          ctx.beginPath(); ctx.arc(x, y, (m.sos ? 8 : 6) * u, 0, Math.PI * 2); ctx.fill();
          ctx.fillStyle = dark ? `rgba(255,255,255,${0.95 * quiet})` : `rgba(${tint},${quiet})`;
          ctx.beginPath(); ctx.arc(x, y, (m.sos ? 2.6 : 2.1) * u, 0, Math.PI * 2); ctx.fill();
        }
      }
      // Count hops as they land, for the rate.
      for (const m of messages) {
        const was = Math.min(m.hops.length - 1, Math.floor((now - 16 - m.start) / m.hopMs));
        const is = Math.min(m.hops.length - 1, Math.floor((now - m.start) / m.hopMs));
        for (let h = Math.max(1, was + 1); h <= is; h++) landed.push(now);
      }
      messages = keep;
      ctx.globalCompositeOperation = "source-over";
      shown = true;

      if (onRate && now - lastRate > 1000) {
        lastRate = now;
        while (landed.length && landed[0] < now - 60_000) landed.shift();
        // Until a full minute has passed, scale up what we have so far.
        const span = Math.min(60_000, Math.max(3000, now - since));
        onRate(Math.round((landed.length * 60_000) / span));
      }
    };
    frame = requestAnimationFrame(draw);

    return () => {
      cancelAnimationFrame(frame);
      canvas.remove();
    };
  }, [map]);

  useEffect(() => {
    const canvas = map.getPane("mesh")?.querySelector("canvas");
    if (canvas) canvas.style.opacity = props.show ? "1" : "0";
  }, [map, props.show]);

  return null;
}
