"use client";
// Two canvases over the site map: the heatmap, and one dot per person on top.
// They redraw only when something changed (people moved, the grid was recounted, the map
// moved, or a layer was switched), so a paused dashboard costs almost nothing.
// The dots are written straight into a pixel buffer, which is many times faster than
// drawing 30,000 rectangles one by one.
import L from "leaflet";
import { useEffect, useRef, type RefObject } from "react";
import { useMap } from "react-leaflet";
import { COLS, heatRgba, SITE_CELLS, smooth } from "@/lib/crowd";
import type { Crowd } from "@/lib/simulation";
import type { Theme } from "@/lib/useTheme";
import { CELL, MAP_SIZE, toLatLng } from "@/lib/zonesConfig";

interface Props {
  crowd: RefObject<Crowd | null>;
  threshold: number;
  showHeat: boolean;
  showPeople: boolean;
  theme: Theme;
  /** Incident mode: the crowd fades back so the SOS is the only loud thing. */
  dim: boolean;
}

// Pixel colours are stored as ABGR. People are soft white points; the one in six who carries
// AirPing is a brighter point of signal green (see MeshLayer, which relays between them).
const WHITE = 0x8cffffff;
const INK = 0xb30c0b0b; // #0b0b0c
const SIGNAL_DARK = 0xa887d74f; // #4fd787 at 66%
const SIGNAL_LIGHT = 0xcc4a8913; // #13894a at 80%

function addCanvas(pane: HTMLElement) {
  const canvas = document.createElement("canvas");
  canvas.style.position = "absolute";
  // Dimming for incident mode is a plain opacity change: no redraw, no cost with 30,000 dots.
  canvas.style.transition = "opacity 450ms cubic-bezier(0.2, 0.8, 0.2, 1)";
  pane.appendChild(canvas);
  return canvas;
}

export default function CrowdLayer(props: Props) {
  const map = useMap();
  const settings = useRef(props);
  settings.current = props;
  const canvases = useRef<HTMLCanvasElement[]>([]);

  useEffect(() => {
    const [heat, dots] = canvases.current;
    if (heat) heat.style.opacity = props.dim ? "0.28" : "1";
    if (dots) dots.style.opacity = props.dim ? "0.32" : "1";
  }, [props.dim]);

  useEffect(() => {
    const pane = map.getPane("crowd") ?? map.createPane("crowd");
    pane.style.zIndex = "350";
    pane.style.pointerEvents = "none";
    const heatCanvas = addCanvas(pane);
    const dotCanvas = addCanvas(pane);
    canvases.current = [heatCanvas, dotCanvas];
    if (settings.current.dim) {
      heatCanvas.style.opacity = "0.28";
      dotCanvas.style.opacity = "0.32";
    }
    const heatContext = heatCanvas.getContext("2d")!;
    const dotContext = dotCanvas.getContext("2d")!;

    // One pixel per heatmap square, softened once at this size and then scaled up smoothly,
    // so density reads as a glow over the plan rather than a grid of tiles.
    const raw = document.createElement("canvas");
    raw.width = raw.height = COLS;
    const rawContext = raw.getContext("2d")!;
    const bitmapPixels = rawContext.createImageData(COLS, COLS);
    const bitmap = document.createElement("canvas");
    bitmap.width = bitmap.height = COLS;
    const bitmapContext = bitmap.getContext("2d")!;
    let bitmapOf: { crowd: Crowd | null; grid: number; threshold: number } = { crowd: null, grid: -1, threshold: -1 };

    let dots: ImageData | null = null;
    let dotPixels = new Uint32Array(0);

    let moved = true;
    const onMove = () => {
      moved = true;
    };
    map.on("move zoom viewreset resize", onMove);

    let drawn = { crowd: null as Crowd | null, version: -1, grid: -1, threshold: -1, heat: false, people: false, theme: "" };
    let frame = 0;

    const draw = () => {
      frame = requestAnimationFrame(draw);
      const { crowd, threshold, showHeat, showPeople, theme } = settings.current;
      const c = crowd.current;
      if (!c) return;
      const layers = showHeat !== drawn.heat || showPeople !== drawn.people || theme !== drawn.theme;
      const heatStale =
        c !== drawn.crowd || c.gridVersion !== drawn.grid || threshold !== drawn.threshold;
      const peopleStale = c !== drawn.crowd || c.version !== drawn.version;
      if (!moved && !layers && !heatStale && !peopleStale) return;

      const size = map.getSize();
      const ratio = window.devicePixelRatio || 1;
      const width = Math.round(size.x * ratio);
      const height = Math.round(size.y * ratio);
      if (moved) {
        for (const canvas of [heatCanvas, dotCanvas]) {
          if (canvas.width !== width || canvas.height !== height) {
            canvas.width = width;
            canvas.height = height;
            canvas.style.width = `${size.x}px`;
            canvas.style.height = `${size.y}px`;
          }
          L.DomUtil.setPosition(canvas, map.containerPointToLayerPoint([0, 0]));
        }
      }

      // Where the map image currently sits inside the container.
      const origin = map.latLngToContainerPoint(toLatLng(0, 0));
      const scale = (map.latLngToContainerPoint(toLatLng(MAP_SIZE, 0)).x - origin.x) / MAP_SIZE;

      if (moved || layers || (showHeat && heatStale)) {
        heatContext.setTransform(1, 0, 0, 1, 0, 0);
        heatContext.clearRect(0, 0, width, height);
        if (showHeat) {
          if (bitmapOf.crowd !== c || bitmapOf.grid !== c.gridVersion || bitmapOf.threshold !== threshold || layers) {
            const density = smooth(c.grid);
            const data = bitmapPixels.data;
            const light = theme === "light";
            for (const i of SITE_CELLS) {
              const [r, g, b, a] = heatRgba(density[i], threshold, light);
              const at = i * 4;
              data[at] = r;
              data[at + 1] = g;
              data[at + 2] = b;
              data[at + 3] = a;
            }
            rawContext.putImageData(bitmapPixels, 0, 0);
            bitmapContext.clearRect(0, 0, COLS, COLS);
            bitmapContext.filter = "blur(1.1px)";
            bitmapContext.drawImage(raw, 0, 0);
            bitmapContext.filter = "none";
            bitmapOf = { crowd: c, grid: c.gridVersion, threshold };
          }
          heatContext.setTransform(ratio * scale, 0, 0, ratio * scale, ratio * origin.x, ratio * origin.y);
          heatContext.imageSmoothingEnabled = true;
          heatContext.imageSmoothingQuality = "high";
          heatContext.globalAlpha = showPeople ? 0.7 : 1;
          heatContext.drawImage(bitmap, 0, 0, COLS * CELL, COLS * CELL);
          heatContext.globalAlpha = 1;
        }
      }

      if (moved || layers || peopleStale) {
        if (!showPeople) {
          dotContext.clearRect(0, 0, width, height);
        } else {
          if (!dots || dots.width !== width || dots.height !== height) {
            dots = dotContext.createImageData(width, height);
            dotPixels = new Uint32Array(dots.data.buffer);
          }
          dotPixels.fill(0);
          const k = ratio * scale;
          const ox = ratio * origin.x;
          const oy = ratio * origin.y;
          const side = Math.max(1, Math.round(Math.max(1.8, 1.1 / scale) * k));
          const dark = theme === "dark";
          const color = dark ? WHITE : INK;
          const signal = dark ? SIGNAL_DARK : SIGNAL_LIGHT;
          const { x, y, here } = c;
          // Carriers last, so a green point is never hidden under a white one.
          for (let pass = 0; pass < 2; pass++) {
            for (let i = 0; i < x.length; i++) {
              if (!here[i] || (i % 6 === 0) !== (pass === 1)) continue;
              const s = side;
              const left = (x[i] * k + ox - s / 2) | 0;
              const top = (y[i] * k + oy - s / 2) | 0;
              if (left < 0 || top < 0 || left + s > width || top + s > height) continue;
              const fill = pass ? signal : color;
              for (let row = top; row < top + s; row++) {
                const start = row * width + left;
                dotPixels.fill(fill, start, start + s);
              }
            }
          }
          dotContext.putImageData(dots, 0, 0);
        }
      }

      drawn = { crowd: c, version: c.version, grid: c.gridVersion, threshold, heat: showHeat, people: showPeople, theme };
      moved = false;
    };
    frame = requestAnimationFrame(draw);

    return () => {
      cancelAnimationFrame(frame);
      map.off("move zoom viewreset resize", onMove);
      heatCanvas.remove();
      dotCanvas.remove();
    };
  }, [map]);

  return null;
}
