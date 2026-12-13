"use client";

import { useLayoutEffect, useRef } from "react";
import { scenes, type SceneId } from "./story";

type Point = readonly [number, number];
const GREEN = "#4fd787";
const INK = "#f5f5f6";
const RED = "#ff6b57";
export const clamp = (value: number) => Math.min(1, Math.max(0, value));
export const ease = (value: number) => {
  const t = clamp(value);
  return t * t * (3 - 2 * t);
};
const mix = (a: number, b: number, t: number) => a + (b - a) * t;
const move = (a: Point, b: Point, t: number): Point => [mix(a[0], b[0], t), mix(a[1], b[1], t)];
const random = (seed: number) => {
  const n = Math.sin(seed * 721.13 + 19.7) * 43758.5453;
  return n - Math.floor(n);
};

// The same participants survive the camera moves. Only the highlighted routes change.
const CROWD = 330;
const crowd = Array.from({ length: CROWD }, (_, i): Point => {
  const angle = random(i + 100) * Math.PI * 2;
  const radius = Math.sqrt(random(i + 500));
  return [.48 + Math.cos(angle) * radius * .46, .52 + Math.sin(angle) * radius * .39];
});
const dotRadius = crowd.map((_, i) => 1 + random(i) * 1.6);
const dotBucket = crowd.map((_, i) => Math.min(2, Math.floor(random(i + 2) * 3)));
const camera: Record<SceneId, readonly [number, number, number]> = {
  signal: [.69, .50, .83], network: [.50, .61, .97], messages: [.72, .62, .68],
  sos: [.55, .66, .90], organizers: [.50, .53, 1.03], help: [.55, .66, .90],
  next: [.50, .60, .97], why: [.50, .55, 1.0], connected: [.50, .45, .90],
};
const ids = scenes.map((scene) => scene.id);
const at = (id: SceneId) => ids.indexOf(id);
const last = scenes.length - 1;
const route: Point[] = [[.13,.68],[.28,.53],[.43,.68],[.60,.55],[.75,.65],[.87,.46]];
const alternate: Point = [.52,.82];
const arc = (x: number, y: number, c1: Point, c2: Point, end: Point, t: number): Point =>
  move(move(move([x,y],c1,t),move(c1,c2,t),t),move(move(c1,c2,t),move(c2,end,t),t),t);

/**
 * Mesh topology depends only on the base crowd and the aspect ratio (camera moves are a
 * uniform zoom and pan), so neighbours are found once per resize, not every frame.
 * rank 0-1 = the everyday mesh, rank 2-3 = extra paths that appear as the crowd grows.
 */
function neighbours(aspect: number) {
  const pairs: number[] = [];
  const ranks: number[] = [];
  const zoom = .88;
  for (let i = 0; i < CROWD; i++) {
    let links = 0;
    for (let j = i + 1; j < CROWD && links < 4; j++) {
      const dx = (crowd[i][0] - crowd[j][0]) * zoom * aspect;
      const dy = (crowd[i][1] - crowd[j][1]) * zoom;
      const distance = dx * dx + dy * dy;
      if (distance > .0008 && distance < (links < 2 ? .008 : .012)) {
        pairs.push(i, j);
        ranks.push(links);
        links++;
      }
    }
  }
  return { pairs, ranks };
}

export default function Crowd({ position, reduced }: { position: number; reduced: boolean }) {
  const ref = useRef<HTMLCanvasElement>(null);
  const redraw = useRef<() => void>(() => {});
  const topology = useRef<{ aspect: number; pairs: number[]; ranks: number[] }>({ aspect: 0, pairs: [], ranks: [] });
  const family = useRef("ui-monospace, monospace");
  const cache = useRef<{ key: string; canvas: HTMLCanvasElement } | null>(null);
  const pending = useRef("");

  useLayoutEffect(() => {
    const canvas = ref.current;
    if (!canvas) return;
    const readFont = () => {
      const value = getComputedStyle(canvas).getPropertyValue("--font-mono").trim();
      if (value) family.current = `${value}, ui-monospace, monospace`;
    };
    readFont();
    document.fonts?.ready.then(() => { readFont(); redraw.current(); });
    const resize = new ResizeObserver(() => redraw.current());
    resize.observe(canvas);
    return () => resize.disconnect();
  }, []);

  useLayoutEffect(() => {
    const canvas = ref.current;
    const ctx = canvas?.getContext("2d");
    if (!canvas || !ctx) return;

    const draw = () => {
      const { width, height } = canvas.getBoundingClientRect();
      if (!width || !height) return;
      const mobile = width < 650;
      const dpr = Math.min(window.devicePixelRatio || 1, mobile ? 1.5 : 2);
      const pixelWidth = Math.round(width * dpr);
      const pixelHeight = Math.round(height * dpr);
      if (canvas.width !== pixelWidth) canvas.width = pixelWidth;
      if (canvas.height !== pixelHeight) canvas.height = pixelHeight;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, width, height);

      const aspect = width / height;
      if (Math.abs(topology.current.aspect - aspect) > .01) topology.current = { aspect, ...neighbours(aspect) };

      const p = reduced ? 1 : position;
      const scene = Math.min(last, Math.round(p));
      const id = ids[scene];
      const local = clamp(p - scene + .5);
      const emphasis = reduced ? 1 : ease((.5 - Math.abs(p - scene)) / .22);
      const compact = width < 1000;
      // A phone held sideways: the bottom rows of labels would sit on the footer.
      const short = !mobile && height < 500;
      const unit = Math.min(width, height);
      const fontSize = mobile ? 10 : width < 1200 ? 12 : 13;
      ctx.font = `600 ${fontSize}px ${family.current}`;
      if ("letterSpacing" in ctx) ctx.letterSpacing = "0.08em";
      ctx.textAlign = "center";
      ctx.lineJoin = "round";
      ctx.lineCap = "round";
      const px = ([x,y]: Point): Point => [x * width, y * height];
      const line = (start: Point, end: Point, color: string, alpha = 1, weight = 1) => {
        ctx.globalAlpha = alpha;
        ctx.strokeStyle = color;
        ctx.lineWidth = weight;
        ctx.beginPath();
        ctx.moveTo(...px(start));
        ctx.lineTo(...px(end));
        ctx.stroke();
      };
      const circle = (center: Point, radius: number, color: string, alpha = 1, stroke = false, weight = 1.5) => {
        if (alpha <= .004) return;
        ctx.globalAlpha = alpha;
        ctx.beginPath();
        ctx.arc(...px(center), radius, 0, Math.PI * 2);
        if (stroke) {
          ctx.strokeStyle = color;
          ctx.lineWidth = weight;
          ctx.stroke();
        } else {
          ctx.fillStyle = color;
          ctx.fill();
        }
      };
      const label = (center: Point, value: string, color = INK, alpha = 1) => {
        if (alpha <= .01) return;
        const [x,y] = px(center);
        ctx.globalAlpha = alpha;
        ctx.lineWidth = 5;
        ctx.strokeStyle = "#000";
        ctx.strokeText(value, x, y);
        ctx.fillStyle = color;
        ctx.fillText(value, x, y);
      };
      const node = (center: Point, color: string, alpha = 1, primary = false) => {
        circle(center, primary ? 18 : 11, color, .14 * alpha);
        circle(center, primary ? 14 : 9, color, .6 * alpha, true);
        circle(center, primary ? 6 : 4, color, alpha);
      };
      const along = (path: Point[], progress: number) => {
        const t = clamp(progress) * (path.length - 1);
        const edge = Math.min(path.length - 2, Math.floor(t));
        return move(path[edge], path[edge + 1], t - edge);
      };
      const packet = (path: Point[], time: number, color: string, alpha = 1) => {
        for (let i = 9; i > 0; i--) {
          circle(along(path, time - i * .013), 3 + (9 - i) * .3, color, (10 - i) * .05 * alpha);
        }
        const head = along(path, time);
        circle(head, 19, color, .16 * alpha);
        circle(head, 10, color, .85 * alpha, true);
        circle(head, 5, INK, alpha);
        return head;
      };
      const ping = (center: Point, t: number, color: string, alpha: number, reach = 46) => {
        if (t <= 0 || t >= 1) return;
        circle(center, 14 + t * reach, color, (1 - t) * .7 * alpha, true, 1.2);
      };
      const arrow = (from: Point, toward: Point, size: number, color: string, alpha: number) => {
        const [x,y] = px(from);
        const [tx,ty] = px(toward);
        ctx.save();
        ctx.translate(x,y);
        ctx.rotate(Math.atan2(ty-y,tx-x) + Math.PI/2);
        ctx.globalAlpha = alpha;
        ctx.fillStyle = color;
        ctx.beginPath();
        ctx.moveTo(0,-size);
        ctx.lineTo(size * .26,size * .5);
        ctx.lineTo(0,size * .25);
        ctx.lineTo(-size * .26,size * .5);
        ctx.closePath();
        ctx.fill();
        ctx.restore();
      };

      // ── The crowd ──────────────────────────────────────────────────────────────────
      const start = Math.floor(p);
      const end = Math.min(last, start + 1);
      const transition = ease((p - start - .18) / .64);
      const from = camera[ids[start]], to = camera[ids[end]];
      const cx = mix(from[0], to[0], transition), cy = mix(from[1], to[1], transition), zoom = mix(from[2], to[2], transition);
      const dissolve = ease(p / .94);
      const assemble = ease((p - (last - .53)) / .45);
      const logoCenter: Point = mobile ? [.5,.215] : [.5,.325];
      const logoScale = Math.min(width * .2, height * .135) / 34;
      const logoPoint = ([x,y]: Point): Point => [
        logoCenter[0] + (x-54) * logoScale / width,
        logoCenter[1] + (y-65) * logoScale / height,
      ];
      // Phones skip the idle wobble so the crowd layer can be cached while the camera rests,
      // and draw a lighter crowd until the logo needs every dot.
      const still = mobile && assemble <= 0;
      const count = still ? 230 : CROWD;
      const points = crowd.slice(0, count).map((point, i): Point => {
        const wobble = still ? 0 : .013;
        const source: Point = [
          (mobile ? .5 : cx) + (point[0] - .5) * zoom + Math.sin(p * 2 + i) * wobble,
          (mobile ? Math.max(.64, cy) : cy) + (point[1] - .5) * zoom + Math.cos(p + i) * wobble,
        ];
        if (assemble <= 0) return source;
        let destination: Point;
        if (i < 145) destination = arc(37,47,[46.4,37.6],[61.6,37.6],[71,47],i/144);
        else if (i < 285) destination = arc(44,55,[49.5,49.5],[58.5,49.5],[64,55],(i-145)/139);
        else destination = [54 + (random(i) - .5)*5, 65 + (random(i+1) - .5)*5];
        return move(source, logoPoint(destination), assemble);
      });
      // Dim the crowd behind the product shots so phones and console read cleanly.
      const behindProduct = Math.max(0, ...(["messages", "sos", "organizers", "help"] as SceneId[])
        .map((sceneId) => 1 - Math.abs(p - at(sceneId)) * 2));
      const landscape = 1 - .63 * behindProduct;
      const grow = id === "why" ? ease((local - .15) / .6) * emphasis : 0;
      const fade = 1 - ease((assemble - .82) / .18);

      // Lines and dots share one alpha factor (landscape), so they can be painted once at full
      // strength and composited with globalAlpha: a cached layer stays exact.
      const paintCrowd = (g: CanvasRenderingContext2D, dim: number) => {
        const meshAlpha = dissolve * (1 - assemble) * dim;
        const { pairs, ranks } = topology.current;
        if (meshAlpha > .015) {
          // One path, one stroke: hundreds of links cost a single draw call.
          const base = new Path2D();
          const extra = new Path2D();
          for (let k = 0; k < ranks.length; k++) {
            const i = pairs[k * 2], j = pairs[k * 2 + 1];
            if (j >= count || (ranks[k] >= 2 && grow <= 0)) continue;
            const a = points[i], b = points[j];
            const target = ranks[k] < 2 ? base : extra;
            target.moveTo(a[0] * width, a[1] * height);
            target.lineTo(b[0] * width, b[1] * height);
          }
          g.strokeStyle = GREEN;
          g.lineWidth = 1;
          g.globalAlpha = (.19 + grow * .12) * meshAlpha;
          g.stroke(base);
          if (grow > 0) {
            g.globalAlpha = .2 * grow * meshAlpha;
            g.stroke(extra);
          }
        }
        if (fade > 0) {
          const buckets = [new Path2D(), new Path2D(), new Path2D()];
          const green = new Path2D();
          points.forEach((point, i) => {
            const target = i >= 285 && assemble > .4 ? green : buckets[dotBucket[i]];
            const r = mix(dotRadius[i], 2.8, assemble);
            const [x, y] = [point[0] * width, point[1] * height];
            target.moveTo(x + r, y);
            target.arc(x, y, r, 0, Math.PI * 2);
          });
          const lift = grow * .18;
          g.fillStyle = INK;
          buckets.forEach((path, b) => {
            g.globalAlpha = mix(.13 + dissolve * .32 + (b + .5) / 3 * .22 + lift, .97, assemble) * dim * fade;
            g.fill(path);
          });
          if (assemble > .4) {
            g.fillStyle = GREEN;
            g.globalAlpha = .97 * dim * fade;
            g.fill(green);
          }
        }
      };
      if (still) {
        // Cache only once the camera has rested for two frames; while it moves, paint directly.
        const key = [cx, cy, zoom, dissolve, grow].map((v) => v.toFixed(4)).join() + `|${pixelWidth}x${pixelHeight}|${topology.current.aspect}`;
        let layer = cache.current;
        if (layer?.key !== key && pending.current === key) {
          const surface = layer?.canvas ?? document.createElement("canvas");
          surface.width = pixelWidth;
          surface.height = pixelHeight;
          const g = surface.getContext("2d");
          if (g) {
            g.setTransform(dpr, 0, 0, dpr, 0, 0);
            g.lineCap = "round";
            paintCrowd(g, 1);
          }
          layer = cache.current = { key, canvas: surface };
        }
        pending.current = key;
        if (layer?.key === key) {
          ctx.save();
          ctx.setTransform(1, 0, 0, 1, 0, 0);
          ctx.globalAlpha = landscape;
          ctx.drawImage(layer.canvas, 0, 0);
          ctx.restore();
        } else {
          paintCrowd(ctx, landscape);
        }
      } else {
        paintCrowd(ctx, landscape);
      }

      if (p > last - .53 && !reduced) {
        const [x,y] = px(logoPoint([54,65]));
        const mark = ease((assemble - .66) / .34);
        ctx.save();
        ctx.translate(x - 54*logoScale,y - 65*logoScale);
        ctx.scale(logoScale,logoScale);
        ctx.strokeStyle = INK;
        ctx.fillStyle = GREEN;
        ctx.lineWidth = 2.6;
        ctx.globalAlpha = mark;
        ctx.stroke(new Path2D("M37,47 C46.4,37.6 61.6,37.6 71,47 M44,55 C49.5,49.5 58.5,49.5 64,55"));
        ctx.fill(new Path2D("M54,61.5 A3.5,3.5 0,1 0,54,68.5 A3.5,3.5 0,1 0,54,61.5 Z"));
        ctx.restore();
        const wave = clamp((p - (last - .23)) / .23);
        if (wave > 0 && wave < 1) circle(logoPoint([54,65]), 10 + wave * unit * .3, GREEN, Math.sin(wave*Math.PI)*.6, true);
      }

      // ── The scene's own diagram ─────────────────────────────────────────────────────
      if (id === "signal") {
        const center: Point = mobile ? [.65,.68] : [.74,.52];
        node(center, INK, emphasis * (.6 + .4 * local), true);
        const drop = ease((local-.52)/.38);
        for (let i=0; i<4; i++) {
          const x = center[0] + (i*9-14)/width;
          const y = center[1] - 33/height;
          line([x,y],[x,y-(5+i*4)/height], INK, emphasis * (i === 0 ? 1 : 1 - drop),4);
        }
        label([center[0],center[1]+38/height],"NO SIGNAL",INK,emphasis);
      }

      if (id === "network") {
        const fit = ([x,y]: Point): Point => [x, mobile ? .40 + y*.56 : y];
        const peers = route.map((point,i) => fit(move(point,[point[0]+Math.sin(i)*.026,point[1]+Math.cos(i)*.049],local)));
        const detour = fit(alternate);
        const breakage = ease((local-.31)/.13);
        const open = ease((local-.38)/.11);
        for (let i=0;i<peers.length-1;i++) {
          if (i===2) continue;
          line(peers[i],peers[i+1],GREEN,.89*emphasis,2.4);
        }
        ctx.setLineDash([6,8]);
        line(peers[2],peers[3],INK,.5*breakage*emphasis,2);
        ctx.setLineDash([]);
        line(peers[2],peers[3],GREEN,(1-breakage)*.9*emphasis,2.4);
        line(peers[2],detour,GREEN,open*emphasis,2.4);
        line(detour,peers[3],GREEN,open*emphasis,2.4);
        peers.forEach((point,i)=>node(point,GREEN,emphasis,i===0 || i===5));
        node(detour,GREEN,open*emphasis);
        const head = local < .33
          ? packet(peers.slice(0,3),local/.33,GREEN,emphasis)
          : packet([peers[2],detour,...peers.slice(3)],(local-.33)/.67,GREEN,emphasis);
        label([peers[0][0],peers[0][1]+36/height],"SENDER",INK,emphasis);
        label([peers[5][0],peers[5][1]-29/height],"RECIPIENT",INK,emphasis);
        label([head[0],head[1]-23/height],"MESSAGE",GREEN,emphasis);
        label([detour[0],detour[1]+30/height],"NEW ROUTE",GREEN,open*emphasis);
      }

      if (id === "messages") {
        // In step with the phones: sent at .30, at Ioana at .65, receipt home at .83.
        const y = mobile ? .87 : short ? .72 : .8;
        const path: Point[] = mobile
          ? [[.14,y],[.33,y+.025],[.5,y-.012],[.67,y+.02],[.86,y]]
          : [[.52,y],[.62,y+.05],[.72,y+.03],[.82,y-.035],[.91,y]];
        for (let i=0;i<path.length-1;i++) line(path[i],path[i+1],GREEN,.42*emphasis,2);
        path.forEach((point,i)=>node(point,GREEN,emphasis,i===0 || i===4));
        if (!mobile) {
          label([path[0][0],path[0][1]+36/height],"MARA",INK,emphasis);
          label([path[4][0],path[4][1]+36/height],"IOANA",INK,emphasis);
        }
        if (local < .30) ping(path[0], (local % .15) / .15, GREEN, emphasis);
        else if (local < .65) {
          const head = packet(path,(local-.30)/.35,GREEN,emphasis);
          label([head[0],head[1]-24/height],"MESSAGE",GREEN,emphasis);
        } else if (local < .83) {
          const head = packet([...path].reverse(),(local-.65)/.18,INK,emphasis);
          label([head[0],head[1]-24/height],"RECEIPT",INK,emphasis);
        } else {
          ping(path[0], (local-.83)/.17, GREEN, emphasis);
          label([path[0][0],path[0][1]-26/height],"DELIVERED",GREEN,emphasis);
        }
      }

      if (id === "sos" || id === "help") {
        const y = mobile ? .862 : short ? .74 : .84;
        const xs = mobile ? [.11,.3,.45,.66,.89] : [.12,.29,.43,.62,.85];
        const path: Point[] = xs.map((x, i) => [x, y + (i === 1 ? -.012 : i === 2 ? .01 : 0)]);
        const names = compact ? ["YOU","RELAYS","HQ","DASHBOARD"] : ["YOU","NEARBY PHONES","FESTIVAL HQ","DASHBOARD"];
        const labelAt = [path[0][0], (path[1][0] + path[2][0]) / 2, path[3][0], path[4][0]];
        const outbound = id === "sos";
        const travel = outbound ? clamp((local - .44) / .46) : clamp((local - .06) / .4);
        const color = outbound ? RED : GREEN;
        // Mesh hops are solid; the one internet hop (Festival HQ to the dashboard) is dashed.
        for (let i = 0; i < path.length - 1; i++) {
          if (i === 3) ctx.setLineDash([5, 7]);
          line(path[i], path[i+1], INK, .22*emphasis, 1.6);
          ctx.setLineDash([]);
        }
        const head = travel > 0 && travel < 1
          ? packet(outbound ? path : [...path].reverse(), travel, color, emphasis)
          : null;
        // The stretch the packet has crossed lights up behind it.
        const reach = travel * (path.length - 1);
        for (let i = 0; i < path.length - 1; i++) {
          const segment = outbound ? clamp(reach - i) : clamp(reach - (path.length - 2 - i));
          if (segment <= 0) continue;
          const a = outbound ? path[i] : path[i + 1];
          const b = outbound ? path[i + 1] : path[i];
          if (i === 3) ctx.setLineDash([5, 7]);
          line(a, move(a, b, segment), color, .75*emphasis, 2.2);
          ctx.setLineDash([]);
        }
        path.forEach((point, i) => {
          const isYou = i === 0;
          const relay = i === 1 || i === 2;
          const tint = isYou ? (outbound ? RED : (local > .46 ? GREEN : INK)) : i === 3 ? GREEN : INK;
          node(point, tint, emphasis * (relay ? .8 : 1), !relay);
        });
        names.forEach((name, i) => label([labelAt[i], y + 38/height], name, i === 0 && outbound ? RED : INK, emphasis));
        if (outbound) {
          const hold = clamp((local - .10) / .32);
          if (hold > 0 && local < .44) circle(path[0], 14 + hold * 16, RED, .55 * emphasis, true, 2);
          if (head) label([Math.max(.08, Math.min(.92, head[0])), head[1] - 26/height], "SOS", RED, emphasis);
          if (travel >= 1) ping(path[4], (local - .9) / .1, RED, emphasis);
        } else {
          if (head) label([Math.max(.14, Math.min(.86, head[0])), head[1] - 26/height], "HELP ON THE WAY", GREEN, emphasis);
          if (local > .46) ping(path[0], ((local - .46) % .2) / .2, GREEN, emphasis, 38);
        }
      }

      if (id === "next") {
        // Three concepts, side by side, drawn in the same ink as the real diagrams.
        const r = unit * .085;
        const y = mobile ? .7 : .66;
        const columns = mobile ? [.2,.5,.8] : [.24,.5,.76];
        const names = mobile ? ["GROUPS","COMPASS","MEET UP"] : ["GROUP CHAT","FRIEND COMPASS","MEETING POINTS"];
        const off = (center: Point, dx: number, dy: number): Point => [center[0] + dx * r / width, center[1] + dy * r / height];
        columns.forEach((x, k) => {
          const show = ease((local - .06 - k * .1) / .22) * emphasis;
          if (show <= 0) return;
          const center: Point = [x, y + (1 - show) * 14 / height];
          circle(center, r * 1.32, INK, .1 * show, true, 1);
          if (k === 0) {
            const sender = off(center, 0, -.95), hub = off(center, 0, -.1);
            const crew = [off(center, -.95, .75), off(center, 0, .95), off(center, .95, .75)];
            line(sender, hub, GREEN, .8 * show, 2);
            crew.forEach((point, i) => {
              line(hub, point, GREEN, .6 * show, 1.8);
              const arrive = clamp((local - .32 - i * .05) / .2);
              circle(point, 5, arrive >= 1 ? GREEN : INK, show);
              if (arrive > 0 && arrive < 1) circle(move(hub, point, arrive), 4, GREEN, show);
            });
            circle(hub, 4, GREEN, show);
            circle(sender, 6, INK, show);
          }
          if (k === 1) {
            const [ux, uy] = px(center);
            for (let i = 0; i < 24; i++) {
              const direction = i / 24 * Math.PI * 2;
              const tick = (rr: number): Point => [(ux + Math.cos(direction) * rr) / width, (uy + Math.sin(direction) * rr) / height];
              line(tick(r * (i % 6 === 0 ? .78 : .86)), tick(r * .95), INK, (i % 6 === 0 ? .8 : .35) * show, 1);
            }
            circle(center, r * .95, INK, .5 * show, true, 1);
            const angle = -.9 + local * 1.1;
            const friend: Point = off(center, Math.cos(angle) * 1.6, Math.sin(angle) * 1.15);
            arrow(center, friend, r * .62, GREEN, show);
            circle(center, 3.5, INK, show);
            node(friend, GREEN, show);
          }
          if (k === 2) {
            const people = [off(center, -.9, -.55), off(center, .9, -.65), off(center, .1, .95)];
            const crowded = off(center, .03, -.08);
            const meet = off(center, -.75, .55);
            const decide = ease((local - .45) / .25);
            const target = move(crowded, meet, decide);
            circle(crowded, r * .42, INK, .12 * show);
            circle(crowded, r * .42, INK, .35 * show, true, 1);
            people.forEach((point) => {
              ctx.setLineDash([3, 5]);
              line(point, target, INK, .5 * show, 1.3);
              ctx.setLineDash([]);
              circle(point, 4.5, INK, show);
            });
            node(target, GREEN, show * (.4 + decide * .6));
          }
          label([x, y + (r * 1.32 + 26) / height], names[k], INK, show);
        });
      }
      ctx.globalAlpha = 1;
    };

    redraw.current = draw;
    draw();
  }, [position, reduced]);

  return <canvas ref={ref} aria-hidden="true" />;
}
