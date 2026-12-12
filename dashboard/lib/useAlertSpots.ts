"use client";
// The phone sends no location. For the demo, each new SOS alert gets a random point
// in the simulated crowd. It is saved in the browser so it stays put after a reload.
import { useEffect, useState, type RefObject } from "react";
import { randomPersonPosition, type Crowd } from "./simulation";
import { ZONES } from "./zonesConfig";

export interface AlertSpot {
  x: number; // map pixels
  y: number;
  label: string; // e.g. "Main Stage · grid G15"
}

const STORAGE_KEY = "airping-alert-spots";
const REFERENCE = 50; // side of one reference square used in the spoken location

function describe(x: number, y: number): AlertSpot {
  const zone = ZONES.find((z) => x >= z.x0 && x < z.x1 && y >= z.y0 && y < z.y1);
  const grid = String.fromCharCode(65 + Math.floor(x / REFERENCE)) + (Math.floor(y / REFERENCE) + 1);
  return { x, y, label: `${zone?.name ?? "Walkway"} · grid ${grid}` };
}

export function useAlertSpots(
  ids: string[],
  crowd: RefObject<Crowd | null>,
  ready: unknown,
): Record<string, AlertSpot> {
  const [spots, setSpots] = useState<Record<string, AlertSpot>>({});

  useEffect(() => {
    try {
      setSpots(JSON.parse(localStorage.getItem(STORAGE_KEY) ?? "{}"));
    } catch {
      // a damaged entry only means new spots are chosen
    }
  }, []);

  useEffect(() => {
    if (!crowd.current) return;
    setSpots((current) => {
      const missing = ids.filter((id) => !current[id]);
      if (!missing.length) return current;
      const next = { ...current };
      for (const id of missing) {
        const position = randomPersonPosition(crowd.current!);
        if (position) next[id] = describe(...position);
      }
      localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
      return next;
    });
  }, [ids, crowd, ready]);

  return spots;
}
