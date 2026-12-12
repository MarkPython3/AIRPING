"use client";
// Runs the crowd. `crowd` is updated every frame (the map draws it directly);
// the panels get a new snapshot every two seconds.
// To use the real BLE mesh gateway, replace this hook with one that returns the same fields.
import { useCallback, useEffect, useRef, useState } from "react";
import { advanceCrowd, createCrowd, refreshGrid, type Crowd } from "./simulation";

export const SPEEDS = [1, 2, 5] as const;
export type SimSpeed = (typeof SPEEDS)[number];

/** Festival seconds that pass in one real second at 1x: real time, so people walk at a real pace. */
const TIME_SCALE = 1;
const GRID_MS = 500;
const PANEL_MS = 2000;
/** At most about 60 steps a second, even on 120 Hz screens. */
const MIN_STEP_MS = 15;

export interface Snapshot {
  squares: Float32Array;
  minute: number;
  onSite: number;
  forecast: number[];
}

export function useFestivalSimulation() {
  const crowd = useRef<Crowd | null>(null);
  const [snapshot, setSnapshot] = useState<Snapshot | null>(null);
  const [running, setRunning] = useState(true);
  const [speed, setSpeed] = useState<SimSpeed>(1);
  const settings = useRef({ running, speed });
  settings.current = { running, speed };

  const publish = useCallback(() => {
    const c = crowd.current;
    if (c) setSnapshot({ squares: c.grid.slice(), minute: c.minute, onSite: c.onSite, forecast: c.forecast });
  }, []);

  useEffect(() => {
    crowd.current = createCrowd();
    publish();
    let frame = 0;
    let last = performance.now();
    let gridAt = last;
    let panelAt = last;
    const tick = (now: number) => {
      frame = requestAnimationFrame(tick);
      if (now - last < MIN_STEP_MS) return;
      const elapsed = Math.min(0.1, (now - last) / 1000);
      last = now;
      const c = crowd.current!;
      if (!settings.current.running) return;
      advanceCrowd(c, elapsed * TIME_SCALE * settings.current.speed);
      if (now - gridAt > GRID_MS) {
        refreshGrid(c);
        gridAt = now;
      }
      if (now - panelAt > PANEL_MS) {
        publish();
        panelAt = now;
      }
    };
    frame = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(frame);
  }, [publish]);

  /** Skips to another time of the night. */
  const jumpTo = useCallback(
    (minute: number) => {
      crowd.current = createCrowd(minute);
      publish();
    },
    [publish],
  );

  return { crowd, snapshot, running, setRunning, speed, setSpeed, jumpTo };
}
