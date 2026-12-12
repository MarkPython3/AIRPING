"use client";

import { useLayoutEffect, useRef } from "react";

type Point = readonly [number, number];
const GREEN = "#5ce79a";
const INK = "#f5f5f6";
const RED = "#ff665b";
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
const crowd = Array.from({ length: 330 }, (_, i): Point => {
  const angle = random(i + 100) * Math.PI * 2;
  const radius = Math.sqrt(random(i + 500));
  return [.48 + Math.cos(angle) * radius * .46, .52 + Math.sin(angle) * radius * .39];
});
const camera = [
  [.69, .50, .83], [.50, .61, .97], [.72, .62, .68],
  [.50, .61, .97], [.35, .57, .81], [.68, .55, .81],
  [.55, .66, .90], [.50, .53, 1.03], [.50, .45, .90],
];
const route: Point[] = [[.13,.68],[.28,.53],[.43,.68],[.60,.55],[.75,.65],[.87,.46]];
const alternate: Point = [.52,.82];
const arc = (x: number, y: number, c1: Point, c2: Point, end: Point, t: number): Point =>
  move(move(move([x,y],c1,t),move(c1,c2,t),t),move(move(c1,c2,t),move(c2,end,t),t),t);

export default function Crowd({ position, reduced }: { position: number; reduced: boolean }) {
  const ref = useRef<HTMLCanvasElement>(null);
  const redraw = useRef<() => void>(() => {});

  useLayoutEffect(() => {
    if (!ref.current) return;
    const resize = new ResizeObserver(() => redraw.current());
    resize.observe(ref.current);
    return () => resize.disconnect();
  }, []);

  useLayoutEffect(() => {
    const canvas = ref.current;
    const ctx = canvas?.getContext("2d");
    if (!canvas || !ctx) return;

    const draw = () => {
      const { width, height } = canvas.getBoundingClientRect();
      if (!width || !height) return;
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const pixelWidth = Math.round(width * dpr);
      const pixelHeight = Math.round(height * dpr);
      if (canvas.width !== pixelWidth) canvas.width = pixelWidth;
      if (canvas.height !== pixelHeight) canvas.height = pixelHeight;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, width, height);

      const p = reduced ? 1 : position;
      const scene = Math.round(p);
      const local = clamp(p - scene + .5);
      const emphasis = reduced ? 1 : ease((.5 - Math.abs(p - scene)) / .22);
      const mobile = width < 650;
      const compact = width < 1000;
      const unit = Math.min(width, height);
      const fontSize = mobile ? 10 : width < 1200 ? 13 : 15;
      const px = ([x,y]: Point): Point => [x * width, y * height];
      const line = (start: Point, end: Point, color: string, alpha = 1, weight = 1) => {
        ctx.globalAlpha = alpha;
        ctx.strokeStyle = color;
        ctx.lineWidth = weight;
        ctx.lineCap = "round";
        ctx.beginPath();
        ctx.moveTo(...px(start));
        ctx.lineTo(...px(end));
        ctx.stroke();
      };
      const circle = (at: Point, radius: number, color: string, alpha = 1, stroke = false) => {
        ctx.globalAlpha = alpha;
        ctx.beginPath();
        ctx.arc(...px(at), radius, 0, Math.PI * 2);
        if (stroke) {
          ctx.strokeStyle = color;
          ctx.lineWidth = 1.5;
          ctx.stroke();
        } else {
          ctx.fillStyle = color;
          ctx.fill();
        }
      };
      const label = (at: Point, value: string, color = INK, alpha = 1) => {
        const [x,y] = px(at);
        ctx.globalAlpha = alpha;
        ctx.font = `600 ${fontSize}px ui-monospace, monospace`;
        ctx.textAlign = "center";
        ctx.lineJoin = "round";
        ctx.lineWidth = 5;
        ctx.strokeStyle = "#080a09";
        ctx.strokeText(value, x, y);
        ctx.fillStyle = color;
        ctx.fillText(value, x, y);
      };
      const node = (at: Point, color: string, alpha = 1, primary = false) => {
        circle(at, primary ? 18 : 11, color, .16 * alpha);
        circle(at, primary ? 14 : 9, color, .65 * alpha, true);
        circle(at, primary ? 6 : 4, color, alpha);
      };
      const packet = (path: Point[], time: number, color: string, alpha = 1) => {
        const along = (progress: number) => {
          const t = clamp(progress) * (path.length - 1);
          const edge = Math.min(path.length - 2, Math.floor(t));
          return move(path[edge], path[edge + 1], t - edge);
        };
        for (let i = 9; i > 0; i--) {
          circle(along(time - i * .013), 3 + (9 - i) * .3, color, (10 - i) * .055 * alpha);
        }
        const head = along(time);
        circle(head, 19, color, .17 * alpha);
        circle(head, 10, color, .85 * alpha, true);
        circle(head, 5, INK, alpha);
        return head;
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

      const start = Math.floor(p);
      const end = Math.min(8, start + 1);
      const transition = ease((p - start - .18) / .64);
      const [cx, cy, zoom] = camera[start].map((v, i) => mix(v, camera[end][i], transition));
      const dissolve = ease(p / .94);
      const assemble = ease((p - 7.47) / .45);
      const logoCenter: Point = mobile ? [.5,.53] : [.5,.38];
      const logoScale = Math.min(width * .32, height * .32) / 34;
      const logoPoint = ([x,y]: Point): Point => [
        logoCenter[0] + (x-54) * logoScale / width,
        logoCenter[1] + (y-65) * logoScale / height,
      ];
      const points = crowd.map((point, i): Point => {
        const source: Point = [
          (mobile ? .5 : cx) + (point[0] - .5) * zoom + Math.sin(p * 2 + i) * .013,
          (mobile ? Math.max(.64, cy) : cy) + (point[1] - .5) * zoom + Math.cos(p + i) * .013,
        ];
        let destination: Point;
        if (i < 145) destination = arc(37,47,[46.4,37.6],[61.6,37.6],[71,47],i/144);
        else if (i < 285) destination = arc(44,55,[49.5,49.5],[58.5,49.5],[64,55],(i-145)/139);
        else destination = [54 + (random(i) - .5)*5, 65 + (random(i+1) - .5)*5];
        return move(source, logoPoint(destination), assemble);
      });
      const landscape = 1 - .63 * (
        Math.max(0, 1 - Math.abs(p-2)*2) + Math.max(0, 1 - Math.abs(p-6)*2) + Math.max(0, 1 - Math.abs(p-7)*2)
      );
      const meshAlpha = dissolve * (1 - assemble) * landscape;
      if (meshAlpha > .015) {
        for (let i = 0; i < points.length; i++) {
          const a = points[i];
          let links = 0;
          for (let j = i + 1; j < points.length && links < 2; j++) {
            const b = points[j];
            const distance = ((a[0]-b[0]) * width/height) ** 2 + (a[1]-b[1]) ** 2;
            if (distance > .0008 && distance < .008) {
              line(a,b,GREEN,.19 * meshAlpha);
              links++;
            }
          }
        }
      }
      points.forEach((point,i) => {
        const alpha = mix(.13 + dissolve * .32 + random(i+2)*.22, .97, assemble) * landscape;
        circle(point, mix(1 + random(i)*1.6, 2.8, assemble), i >= 285 && assemble > .4 ? GREEN : INK, alpha * (1 - ease((assemble - .82)/.18)));
      });

      if (p > 7.47 && !reduced) {
        const [x,y] = px(logoPoint([54,65]));
        const mark = ease((assemble - .66) / .34);
        ctx.save();
        ctx.translate(x - 54*logoScale,y - 65*logoScale);
        ctx.scale(logoScale,logoScale);
        ctx.strokeStyle = INK;
        ctx.fillStyle = GREEN;
        ctx.lineWidth = 2.1;
        ctx.globalAlpha = mark;
        ctx.stroke(new Path2D("M37,47 C46.4,37.6 61.6,37.6 71,47 M44,55 C49.5,49.5 58.5,49.5 64,55"));
        ctx.fill(new Path2D("M54,61.5 A3.5,3.5 0,1 0,54,68.5 A3.5,3.5 0,1 0,54,61.5 Z"));
        ctx.restore();
        const wave = clamp((p-7.77)/.23);
        if (wave > 0 && wave < 1) circle(logoCenter, 16 + wave * unit * .36,GREEN,Math.sin(wave*Math.PI)*.74,true);
      }

      if (scene === 0) {
        const at: Point = mobile ? [.65,.68] : [.74,.52];
        node(at, INK, emphasis * (.6 + .4 * local), true);
        const drop = ease((local-.52)/.38);
        for (let i=0; i<4; i++) {
          const x = at[0] + (i*9-14)/width;
          const y = at[1] - 33/height;
          line([x,y],[x,y-(5+i*4)/height], INK, emphasis * (i === 0 ? 1 : 1 - drop),4);
        }
        label([at[0],at[1]+35/height],"NO SIGNAL",INK,emphasis);
      }

      if (scene === 1) {
        const fit = ([x,y]: Point): Point => [x, mobile ? .32 + y*.64 : y];
        const peers = route.map((point,i) => fit(move(point,[point[0]+Math.sin(i)*.026,point[1]+Math.cos(i)*.049],local)));
        const detour = fit(alternate);
        const breakage = ease((local-.31)/.13);
        const open = ease((local-.38)/.11);
        for (let i=0;i<peers.length-1;i++) {
          if (i===2) continue;
          line(peers[i],peers[i+1],GREEN,.89*emphasis,2.4);
        }
        ctx.setLineDash([6,8]);
        line(peers[2],peers[3],INK,.66*breakage*emphasis,2);
        ctx.setLineDash([]);
        line(peers[2],peers[3],GREEN,(1-breakage)*.9*emphasis,2.4);
        line(peers[2],detour,GREEN,open*emphasis,2.4);
        line(detour,peers[3],GREEN,open*emphasis,2.4);
        peers.forEach((point,i)=>node(point,GREEN,emphasis,i===0 || i===5));
        node(detour,GREEN,open*emphasis);
        const at = local < .33
          ? packet(peers.slice(0,3),local/.33,GREEN,emphasis)
          : packet([peers[2],detour,...peers.slice(3)],(local-.33)/.67,GREEN,emphasis);
        label([peers[0][0],peers[0][1]+34/height],"SENDER",INK,emphasis);
        label([peers[5][0],peers[5][1]-27/height],"RECIPIENT",INK,emphasis);
        label([at[0],at[1]-21/height],"MESSAGE",GREEN,emphasis);
        label([detour[0],detour[1]+28/height],"ALTERNATE RELAY",GREEN,open*emphasis);
      }

      if (scene === 2) {
        const y = mobile ? .83 : .72;
        const path: Point[] = [[mobile ? .12:.49,y],[.61,y+.065],[.72,y+.045],[.83,y-.045],[mobile ? .88:.93,y]];
        for (let i=0;i<path.length-1;i++) line(path[i],path[i+1],GREEN,.48*emphasis,2);
        path.forEach((point,i)=>node(point,GREEN,emphasis,i===0 || i===4));
        const returning = local >= .65;
        const at = packet(returning ? [...path].reverse() : path, returning ? (local-.65)/.35 : local/.65,returning?INK:GREEN,emphasis);
        label([at[0],at[1]+29/height],returning?"RECEIPT":"MESSAGE",returning?INK:GREEN,emphasis);
      }

      if (scene === 3) {
        const sender: Point = [.5,mobile ? .61 : .56];
        const hub: Point = [.5,mobile ? .72 : .67];
        const recipients: Point[] = [[.19,.76],[.5,.84],[.81,.76]];
        line(sender,hub,GREEN,.85*emphasis,2.8);
        node(sender,INK,emphasis,true);
        node(hub,GREEN,emphasis);
        label([sender[0],sender[1]-27/height],"ONE GROUP MESSAGE",INK,emphasis);
        if (local < .36) packet([sender,hub],local/.36,GREEN,emphasis);
        recipients.forEach((point,i)=>{
          const arrive = clamp((local-.30-i*.045)/.23);
          line(hub,point,GREEN,.72*emphasis,2.4);
          node(point,arrive>=1?GREEN:INK,emphasis,true);
          if (arrive>0 && arrive<1) packet([hub,point],arrive,GREEN,emphasis);
          label([point[0],point[1]+31/height],["MAIN STAGE","FOOD COURT","GATE B"][i],INK,emphasis);
          if (arrive>=1) label([point[0],point[1]+51/height],"RECEIVED",GREEN,emphasis);
        });
      }

      if (scene === 4) {
        const at: Point = mobile ? [.42,.65] : [.34,.58];
        const friend: Point = mobile ? [.79,.60+local*.17] : [.56,.38+local*.40];
        const radius = unit * (mobile ? .22 : .21);
        const [x,y] = px(at);
        circle(at,radius+14,INK,.09*emphasis);
        circle(at,radius, "#111814", .96*emphasis);
        circle(at,radius,INK,.66*emphasis,true);
        circle(at,radius*.76,INK,.26*emphasis,true);
        for (let i=0;i<48;i++) {
          const direction = i/48*Math.PI*2;
          const inner = radius - (i%12===0?15:i%4===0?10:5);
          const tick = (r: number): Point => [(x+Math.cos(direction)*r)/width,(y+Math.sin(direction)*r)/height];
          line(tick(inner),tick(radius-2),INK,(i % 4 === 0 ? .85 : .40)*emphasis);
        }
        const cardinal: [number,number,string][] = [[0,-1,"N"],[1,0,"E"],[0,1,"S"],[-1,0,"W"]];
        cardinal.forEach(([dx,dy,name])=>label([(x+dx*radius*.62)/width,(y+dy*radius*.62+5)/height],name,INK,emphasis));
        ctx.setLineDash([5,8]);
        line(at,friend,GREEN,.60*emphasis,2);
        ctx.setLineDash([]);
        arrow(at,friend,radius*.63,GREEN,emphasis);
        circle(at,5,INK,emphasis);
        node(friend,GREEN,emphasis,true);
        label([friend[0],friend[1]-27/height],"FRIEND",GREEN,emphasis);
      }

      if (scene === 5) {
        const people: Point[] = mobile ? [[.15,.66],[.82,.64],[.51,.85]] : [[.51,.48],[.87,.36],[.81,.79]];
        const midpoint: Point = [people.reduce((sum,point)=>sum+point[0],0)/3,people.reduce((sum,point)=>sum+point[1],0)/3];
        const suggested: Point = mobile ? [.35,.58] : [.70,.77];
        const density = ease((local-.08)/.25) * emphasis;
        const decision = ease((local-.34)/.32);
        const guide = ease((local-.57)/.30);
        const [x,y] = px(midpoint);
        const heat = ctx.createRadialGradient(x,y,0,x,y,unit*.18);
        heat.addColorStop(0,"#ed9551a0");
        heat.addColorStop(.50,"#df773c57");
        heat.addColorStop(1,"#df773c00");
        ctx.globalAlpha = density;
        ctx.fillStyle = heat;
        ctx.fillRect(x-unit*.18,y-unit*.18,unit*.36,unit*.36);
        const target = move(midpoint,suggested,decision);
        people.forEach((at,i)=>{
          ctx.setLineDash([4,7]);
          line(at,target,INK,.62*emphasis,1.7);
          ctx.setLineDash([]);
          node(at,INK,emphasis);
          label([at[0],at[1]+27/height],`FRIEND ${i+1}`,INK,emphasis);
          if (guide>0) arrow(move(at,target,guide*.5),target,16,GREEN,guide*emphasis);
        });
        circle(midpoint,18,"#ffc18d",density,true);
        label([midpoint[0],midpoint[1]+37/height],"CROWDED MIDPOINT","#ffc18d",density);
        node(target,GREEN,emphasis,true);
        if (decision>.35) label([target[0],target[1]-30/height],"MEET HERE",GREEN,decision*emphasis);
      }

      if (scene === 6) {
        const labels = compact ? ["PHONE","RELAYS","GATEWAY","ORGANIZER"] : ["PARTICIPANT","RELAY PHONES","GATEWAY","ORGANIZER DASHBOARD"];
        const y = mobile ? .85 : .83;
        const path: Point[] = labels.map((_,i)=>[.12+i*.25,y]);
        for(let i=0;i<path.length-1;i++) line(path[i],path[i+1],RED,.68*emphasis,2.4);
        path.forEach((point,i)=>{
          node(point,i === 0 ? RED : INK,emphasis,true);
          label([point[0],point[1]+34/height],labels[i],INK,emphasis);
        });
        const returning = local>.61;
        const at = packet(returning?[...path].reverse():path,returning?(local-.61)/.39:local/.61,returning?INK:RED,emphasis);
        label([Math.max(.17,Math.min(.83,at[0])),at[1]-29/height],returning?"ACKNOWLEDGEMENT":"PRIORITY SOS",returning?INK:RED,emphasis);
      }
      ctx.globalAlpha = 1;
    };

    redraw.current = draw;
    draw();
  }, [position, reduced]);

  return <canvas ref={ref} aria-hidden="true" />;
}
