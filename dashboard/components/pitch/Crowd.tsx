"use client";
import { useEffect, useRef, type RefObject } from "react";

const clamp = (n: number) => Math.max(0, Math.min(1, n));
const mix = (a: number, b: number, t: number) => a + (b - a) * t;
const random = (n: number) => { const v = Math.sin(n * 127.1 + 311.7) * 43758.5453; return v - Math.floor(v); };
const people = Array.from({ length: 270 }, (_, i) => {
  const angle = random(i + 1) * Math.PI * 2;
  const radius = Math.sqrt(random(i + 500));
  return { x: .5 + Math.cos(angle) * radius * .43, y: .49 + Math.sin(angle) * radius * .34, size: 1.1 + random(i + 1000) * 1.3 };
});
// These prominent participants belong to the same field throughout the story.
const friends = [{ x: .17, y: .62 }, { x: .32, y: .48 }, { x: .45, y: .57 }, { x: .58, y: .4 }, { x: .72, y: .49 }, { x: .84, y: .31 }];

export default function Crowd({ progress, reduced }: { progress: RefObject<number>; reduced: boolean }) {
  const canvas = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    const el = canvas.current;
    if (!el) return;
    const ctx = el.getContext("2d");
    if (!ctx) return;
    let raf = 0;
    function draw() {
      if (!el || !ctx) return;
      const { width: w, height: h } = el.getBoundingClientRect();
      const dpr = Math.min(devicePixelRatio || 1, 2);
      if (el.width !== Math.round(w * dpr) || el.height !== Math.round(h * dpr)) { el.width = Math.round(w * dpr); el.height = Math.round(h * dpr); }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, w, h);
      const track = el.closest(".pitch-track");
      const p = reduced ? 1 : Math.max(0, Math.min(8, -(track?.getBoundingClientRect().top ?? 0) / (innerHeight * 1.12)));
      const scene = Math.round(p);
      const local = clamp((p - scene + .45) / .9);
      const peers = friends.map((a, i) => ({
        x: a.x + Math.sin(p + i) * .012,
        y: a.y + Math.cos(p + i) * .012 + (scene === 4 && i === 5 ? local * .16 : 0),
      }));
      const signal = getComputedStyle(el).getPropertyValue("--signal").trim() || "#4fd787";
      const ink = "#f5f5f6";
      const xy = (point: { x: number; y: number }) => [point.x * w, point.y * h] as const;
      const line = (x1: number, y1: number, x2: number, y2: number, color: string, alpha = 1, width = 1) => { ctx!.globalAlpha = alpha; ctx!.strokeStyle = color; ctx!.lineWidth = width; ctx!.beginPath(); ctx!.moveTo(x1, y1); ctx!.lineTo(x2, y2); ctx!.stroke(); };
      const dot = (x: number, y: number, r: number, color: string, alpha = 1) => { ctx!.globalAlpha = alpha; ctx!.fillStyle = color; ctx!.beginPath(); ctx!.arc(x, y, r, 0, Math.PI * 2); ctx!.fill(); };
      const text = (value: string, x: number, y: number, color = "#8e8e93", size = 10, align: CanvasTextAlign = "left") => { ctx!.globalAlpha = 1; ctx!.fillStyle = color; ctx!.font = `500 ${size}px ui-monospace, monospace`; ctx!.textAlign = align; ctx!.fillText(value, x, y); };
      const ring = (x: number, y: number, radius: number, color: string, alpha: number) => { ctx!.globalAlpha = alpha; ctx!.strokeStyle = color; ctx!.lineWidth = 1; ctx!.beginPath(); ctx!.arc(x, y, radius, 0, Math.PI * 2); ctx!.stroke(); };
      const converge = clamp((p - 7.35) / .65);
      const network = clamp(p * 1.4) * (1 - converge);
      // A restrained site grid gives the crowd a physical scale, without invented telemetry.
      if (converge < .95 && scene !== 6) {
        ctx.globalAlpha = .18 * (1 - converge); ctx.strokeStyle = "#55555a"; ctx.lineWidth = .5;
        for (let x = .06 * w; x < w; x += w / 12) { ctx.beginPath(); ctx.moveTo(x, h * .14); ctx.lineTo(x, h * .86); ctx.stroke(); }
        for (let y = .14 * h; y < h * .88; y += h / 12) { ctx.beginPath(); ctx.moveTo(.06 * w, y); ctx.lineTo(.97 * w, y); ctx.stroke(); }
        text("MAIN STAGE", .48 * w, .145 * h, "#66666c", 9, "center");
        line(w * .38, h * .17, w * .62, h * .17, "#8e8e93", .4);
        text("GATE B", .1 * w, .82 * h, "#66666c", 9);
        text("SOUND DESK", .72 * w, .77 * h, "#66666c", 9);
      }
      // Density is explicitly conceptual: it is not the dashboard simulation or a recommendation algorithm.
      if (scene === 5 || scene === 7) {
        for (const [cx, cy, radius] of [[.5, .28, .23], [.76, .64, .16], [.23, .42, .13]]) {
          const gradient = ctx.createRadialGradient(cx * w, cy * h, 0, cx * w, cy * h, radius * w);
          gradient.addColorStop(0, "rgba(255,132,65,.24)"); gradient.addColorStop(.4, "rgba(236,177,70,.10)"); gradient.addColorStop(1, "rgba(236,177,70,0)");
          ctx.globalAlpha = 1; ctx.fillStyle = gradient; ctx.fillRect(0, 0, w, h);
        }
        text(scene === 5 ? "ILLUSTRATIVE CROWD DENSITY" : "DEMONSTRATION DATA", w * .5, h * .88, "#b3a581", 9, "center");
      }
      const moved = people.map((a, i) => ({ ...a, x: a.x + Math.sin(p * 1.3 + i) * .012 * network, y: a.y + Math.cos(p + i) * .012 * network }));
      let edges = 0;
      for (let i = 0; i < moved.length && edges < 250; i++) {
        for (let j = i + 1; j < moved.length && edges < 250; j++) {
          const a = moved[i], b = moved[j];
          const dist = Math.hypot(a.x - b.x, a.y - b.y);
          if (dist < .073 && dist > .025) {
            line(...xy(a), ...xy(b), signal, network * .17 * (scene === 6 ? .35 : 1)); edges++;
          }
        }
      }
      moved.forEach((a, i) => {
        let [x, y] = xy(a);
        // Every person becomes a point in the actual Android launcher mark: two arcs and one signal dot.
        const arc = i < 128 ? 0 : i < 250 ? 1 : 2;
        const t = arc === 0 ? i / 127 : (i - 128) / 121;
        const angle = -Math.PI * .76 + t * Math.PI * .52;
        const r = arc === 0 ? w * .21 : w * .125;
        const targetX = arc === 2 ? w * .5 + (random(i) - .5) * 8 : w * .5 + Math.cos(angle) * r;
        const targetY = arc === 2 ? h * .62 + (random(i + 40) - .5) * 8 : h * .62 + Math.sin(angle) * r;
        x = mix(x, targetX, converge); y = mix(y, targetY, converge);
        dot(x, y, mix(a.size, 1.8, converge), converge > .7 && arc === 2 ? signal : ink, mix(.2 + random(i + 4) * .45, .95, converge));
      });
      if (converge > .95) {
        // Resolve the illustrative participants to the exact existing launcher geometry.
        ctx.clearRect(0,0,w,h);
        ctx.save();
        const scale = w * .31 / 34;
        ctx.translate(w*.5 - 54*scale, h*.62 - 65*scale);
        ctx.scale(scale,scale); ctx.globalAlpha=1; ctx.strokeStyle=ink; ctx.lineWidth=3.2; ctx.lineCap="round";
        ctx.stroke(new Path2D("M37,47 C46.4,37.6 61.6,37.6 71,47 M44,55 C49.5,49.5 58.5,49.5 64,55"));
        ctx.fillStyle=signal; ctx.beginPath(); ctx.arc(54,65,3.5,0,Math.PI*2); ctx.fill(); ctx.restore();
        ctx.globalAlpha = 1; ctx.fillStyle = ink; ctx.font = `600 ${Math.min(w * .075, 46)}px system-ui, sans-serif`; ctx.textAlign = "center"; ctx.fillText("AirPing.", w * .5, h * .77); return;
      }
      const routeColor = scene === 6 ? "#ff453a" : signal;
      if (scene > 0) {
        peers.forEach((a, i) => {
          const [x, y] = xy(a);
          dot(x, y, 4, signal, (1 - converge)); ring(x, y, 11, signal, .3 * (1 - converge));
          if (i < peers.length - 1) {
            const b = peers[i + 1];
            // A disappearing connection has a visible alternate relay, synchronized to scroll.
            if (scene === 1 && i === 2 && local > .35) {
              const relay = { x: .51, y: .64 };
              ctx.setLineDash([3, 5]); line(x, y, ...xy(b), "#8e8e93", .25); ctx.setLineDash([]);
              line(x, y, ...xy(relay), signal, .75); line(...xy(relay), ...xy(b), signal, .75); dot(...xy(relay), 3, signal);
            } else line(x, y, ...xy(b), routeColor, .6 * (1 - converge), 1.3);
          }
        });
        if ([1, 2, 3, 6].includes(scene)) {
          const back = local > .7;
          const route = scene === 1 && local > .35 ? [...peers.slice(0, 3), { x: .51, y: .64 }, ...peers.slice(3)] : peers;
          const packet = back ? (1 - (local - .7) / .3) : local / .7;
          const distance = clamp(packet) * (route.length - 1);
          const part = Math.min(route.length - 2, Math.floor(distance));
          const a = route[part], b = route[part + 1], t = distance - part;
          const x = mix(a.x, b.x, t) * w, y = mix(a.y, b.y, t) * h;
          ring(x, y, 13, routeColor, .24); dot(x, y, 5, back ? ink : routeColor);
          text(back ? "ACKNOWLEDGEMENT ←" : scene === 6 ? "PRIORITY SOS →" : "MESSAGE →", x, y - 22, back ? ink : routeColor, 9, "center");
          if (scene === 3) peers.filter((_, i) => i % 2).forEach((a) => { ring(...xy(a), 23 * local + 9, signal, .5); text("CREW", a.x * w, a.y * h + 30, signal, 9, "center"); });
        }
      } else {
        const [x, y] = xy(peers[0]);
        ring(x, y, 30, ink, .35); dot(x, y, 5, ink);
        text("YOU", x, y + 49, ink, 10, "center");
        text("NO SIGNAL", w * .76, h * .31, "#8e8e93", 11, "center");
        for (let i = 0; i < 4; i++) line(w * .715 + i * 10, h * .26, w * .715 + i * 10, h * .26 - 5 - i * 5, "#55555a", .6, 5);
        line(w * .70, h * .27, w * .79, h * .20, ink, .7, 1.2);
      }
      if (scene === 4 || scene === 5) {
        const center = { x: .51, y: .62 }, [cx, cy] = xy(center);
        if (scene === 5) {
          peers.filter((_, i) => i % 2 === 0).forEach((a) => { ctx.setLineDash([3, 6]); line(...xy(a), cx, cy, ink, .4 * local); ctx.setLineDash([]); });
          ring(cx, cy, 21 + 9 * local, signal, .5); dot(cx, cy, 5, signal, clamp(local * 3));
          peers.filter((_, i) => i % 2 === 0).forEach((a) => {
            const [x,y] = xy(a), angle = Math.atan2(cy-y,cx-x)+Math.PI/2;
            ctx!.save(); ctx!.translate(mix(x,cx,local*.5),mix(y,cy,local*.5)); ctx!.rotate(angle);
            ctx!.globalAlpha = local; ctx!.fillStyle = signal; ctx!.beginPath(); ctx!.moveTo(0,-9); ctx!.lineTo(4,5); ctx!.lineTo(-4,5); ctx!.closePath(); ctx!.fill(); ctx!.restore();
          });
          text("PROPOSED MEETING POINT", cx, cy + 47, signal, 10, "center");
        } else {
          const [x, y] = xy(peers[0]);
          ring(x, y, w * .14, ink, .2); ring(x, y, w * .105, ink, .1);
          const angle = Math.atan2((peers[5].y - peers[0].y) * h, (peers[5].x - peers[0].x) * w) + Math.PI / 2;
          ctx.save(); ctx.translate(x, y); ctx.rotate(angle);
          ctx.globalAlpha = 1; ctx.fillStyle = signal; ctx.beginPath(); ctx.moveTo(0, -w * .09); ctx.lineTo(9, 14); ctx.lineTo(0, 7); ctx.lineTo(-9, 14); ctx.closePath(); ctx.fill(); ctx.restore();
          text("N", x, y - w * .16, ink, 10, "center");
          text("COMPASS / CONCEPT", x, y + w * .19, signal, 9, "center");
          text("FRIEND", peers[5].x * w, peers[5].y * h - 24, signal, 10, "center");
        }
      }
      if (scene === 6) {
        // Topology only. SOS has no participant position or location marker.
        const labels = ["PHONE", "RELAY", "GATEWAY", "BACKEND", "ORGANIZER"];
        labels.forEach((label, i) => {
          const x = w * (.12 + i * .19), y = h * .85;
          dot(x, y - 24, 3, i === 0 ? "#ff453a" : ink);
          if (i < 4) line(x + 9, y - 24, x + w * .19 - 9, y - 24, "#8e8e93", .45);
          text(label, x, y, i === 0 ? "#ff453a" : "#8e8e93", 8, "center");
        });
        const returning = local > .7;
        const travel = returning ? 1 - (local - .7) / .3 : local / .7;
        dot(w * (.12 + .76 * clamp(travel)), h * .85 - 24, 5, returning ? ink : "#ff453a");
        text(returning ? "ORGANIZER ACKNOWLEDGEMENT ←" : "PRIORITY PACKET →", w*.5, h*.89, returning ? ink : "#ff453a", 9, "center");
        text("PIPELINE SCHEMATIC / NO LOCATION", w * .5, h * .92, "#8e8e93", 9, "center");
      }
      ctx.globalAlpha = 1;
    }
    const schedule = () => { cancelAnimationFrame(raf); raf = requestAnimationFrame(draw); };
    const observer = new ResizeObserver(schedule); observer.observe(el);
    addEventListener("scroll", schedule, { passive: true });
    draw();
    return () => { cancelAnimationFrame(raf); observer.disconnect(); removeEventListener("scroll", schedule); };
  }, [progress, reduced]);
  return <canvas ref={canvas} aria-hidden="true" />;
}
