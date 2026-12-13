"use client";
// Two canvases over the site map: the heatmap, and one dot per person on top.
// They redraw only when something changed (people moved, the grid was recounted, the map
// moved, or a layer was switched), so a paused dashboard costs almost nothing.
// The dots are written straight into a pixel buffer, which is many times faster than
// drawing 30,000 rectangles one by one.
import L from "leaflet";
import { useEffect, useRef, type RefObject } from "react";
import { useMap } from "react-leaflet";
import { COLS, heatRgb, SITE_CELLS, smooth } from "@/lib/crowd";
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

const WHITE = 0xffffffff; // pixel colours are stored as ABGR
const INK = 0xff0c0b0b; // #0b0b0c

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

    // One pixel per heatmap square, scaled up when drawn.
    const bitmap = document.createElement("canvas");
    bitmap.width = bitmap.height = COLS;
    const bitmapContext = bitmap.getContext("2d")!;
    const bitmapPixels = bitmapContext.createImageData(COLS, COLS);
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
          if (bitmapOf.crowd !== c || bitmapOf.grid !== c.gridVersion || bitmapOf.threshold !== threshold) {
            const density = smooth(c.grid);
            const data = bitmapPixels.data;
            for (const i of SITE_CELLS) {
              const [r, g, b] = heatRgb(density[i], threshold);
              const at = i * 4;
              data[at] = r;
              data[at + 1] = g;
              data[at + 2] = b;
              data[at + 3] = 255;
            }
            bitmapContext.putImageData(bitmapPixels, 0, 0);
            bitmapOf = { crowd: c, grid: c.gridVersion, threshold };
          }
          heatContext.setTransform(ratio * scale, 0, 0, ratio * scale, ratio * origin.x, ratio * origin.y);
          heatContext.imageSmoothingEnabled = false; // keep the small squares crisp
          heatContext.globalAlpha = showPeople ? 0.55 : 0.65;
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
          const half = side / 2;
          const color = showHeat || theme === "dark" ? WHITE : INK;
          const { x, y, here } = c;
          for (let i = 0; i < x.length; i++) {
            if (!here[i]) continue;
            const left = (x[i] * k + ox - half) | 0;
            const top = (y[i] * k + oy - half) | 0;
            if (left < 0 || top < 0 || left + side > width || top + side > height) continue;
            for (let row = top; row < top + side; row++) {
              const start = row * width + left;
              dotPixels.fill(color, start, start + side);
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
