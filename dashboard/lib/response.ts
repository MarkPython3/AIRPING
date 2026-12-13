// Helps organizers act on an SOS: the walking route for medics from the First Aid station,
// how long it takes through the current crowd, and how many people are around the spot.
// Distances use the estimated map scale in zonesConfig.ts.
import { COLS } from "./crowd";
import { NEXT, NODES, nearestNode } from "./paths";
import { CELL, FIRST_AID, METERS_PER_PIXEL } from "./zonesConfig";

export interface ResponsePlan {
  route: [number, number][]; // map pixels, from First Aid to the alert
  meters: number;
  seconds: number;
  nearby: number; // people within NEARBY_METERS
}

export const NEARBY_METERS = 15;
const PACE = 1.4 / METERS_PER_PIXEL; // a brisk walk, in map pixels per second

const densityAt = (grid: Float32Array, x: number, y: number) =>
  grid[((y / CELL) | 0) * COLS + ((x / CELL) | 0)] || 0;

export function planResponse(x: number, y: number, grid: Float32Array): ResponsePlan {
  const [sx, sy] = FIRST_AID;
  const start = nearestNode(sx, sy);
  const n = NODES.length;
  // Leave the walkways where the whole trip is cheapest, not at the corner nearest the alert,
  // which can mean walking past it and doubling back. Open ground counts three times a
  // walkway metre (buildings, fences, people), so the route still keeps to the paths.
  const along = (to: number) => {
    let length = 0;
    for (let at = start, guard = 0; at !== to && guard <= n; guard++) {
      const step = NEXT[at * n + to];
      length += Math.hypot(NODES[step][0] - NODES[at][0], NODES[step][1] - NODES[at][1]);
      at = step;
    }
    return length;
  };
  let goal = nearestNode(x, y);
  const OPEN_GROUND = 3;
  let best = along(goal) + OPEN_GROUND * Math.hypot(NODES[goal][0] - x, NODES[goal][1] - y);
  for (let i = 0; i < n; i++) {
    const total = along(i) + OPEN_GROUND * Math.hypot(NODES[i][0] - x, NODES[i][1] - y);
    if (total < best - 1) { best = total; goal = i; }
  }
  const nodes: [number, number][] = [];
  let node = start;
  for (let guard = 0; guard <= NODES.length; guard++) {
    nodes.push(NODES[node]);
    if (node === goal) break;
    node = NEXT[node * NODES.length + goal];
  }
  // Don't walk past the alert to the walkway corner beyond it and back (or the same at the start).
  const gap = (a: [number, number], b: [number, number]) => Math.hypot(a[0] - b[0], a[1] - b[1]);
  if (nodes.length > 1 && gap(nodes[nodes.length - 2], [x, y]) <= gap(nodes[nodes.length - 2], nodes[nodes.length - 1])) nodes.pop();
  if (nodes.length > 1 && gap(FIRST_AID, nodes[1]) <= gap(nodes[0], nodes[1])) nodes.shift();
  const route: [number, number][] = [[sx, sy], ...nodes, [x, y]];

  // Walk the route in short steps; a step through a crowded square takes longer. Medics
  // are escorted through the crowd, so they slow down less than attendees and at most
  // to a third of their pace.
  let pixels = 0;
  let seconds = 0;
  for (let i = 1; i < route.length; i++) {
    const [ax, ay] = route[i - 1];
    const [bx, by] = route[i];
    const length = Math.hypot(bx - ax, by - ay);
    const steps = Math.max(1, Math.ceil(length / (CELL / 2)));
    for (let s = 0; s < steps; s++) {
      const t = (s + 0.5) / steps;
      const around = densityAt(grid, ax + (bx - ax) * t, ay + (by - ay) * t);
      seconds += (length / steps / PACE) * Math.min(3, 1 + around / 12);
    }
    pixels += length;
  }

  const radius = NEARBY_METERS / METERS_PER_PIXEL;
  let nearby = 0;
  const reach = Math.ceil(radius / CELL);
  const col = (x / CELL) | 0;
  const row = (y / CELL) | 0;
  for (let r = row - reach; r <= row + reach; r++) {
    for (let c = col - reach; c <= col + reach; c++) {
      if (r < 0 || c < 0 || r >= COLS || c >= COLS) continue;
      if (Math.hypot((c + 0.5) * CELL - x, (r + 0.5) * CELL - y) <= radius) nearby += grid[r * COLS + c];
    }
  }

  return { route, meters: pixels * METERS_PER_PIXEL, seconds, nearby };
}

export function describeEta(plan: ResponsePlan): string {
  const minutes = Math.max(1, Math.round(plan.seconds / 60));
  return `~${minutes} min · ${Math.round(plan.meters / 10) * 10} m`;
}
