// Festival crowd simulation (Beach Please! site map). Every person is simulated.
//
// The behaviour follows a few common patterns of event crowds:
//  • people come and go in small groups that stay together;
//  • arrivals build through the evening and the exit peaks in the early morning;
//  • the stages pull harder as the night goes on (see night.ts), with no artist programme;
//  • between shows they drift to food, bars, toilets and places to rest;
//  • they walk along the walkways and slow down where it is dense;
//  • audiences pack tighter near the stage.
// The numbers themselves are invented.

import { COLS, countSquares } from "./crowd";
import { NIGHT_MINUTES, stageDraw, type StageId } from "./night";
import { NEXT, NODES, nearestNode } from "./paths";
import { CELL } from "./zonesConfig";

export const TOTAL_PEOPLE = 30_000;

const NONE = 255;

interface Place {
  x0: number; y0: number; x1: number; y1: number;
  /** Where the stage is: the audience is densest on that side. */
  front?: [number, number];
  stage?: StageId;
  /** Minutes a group usually stays. */
  stay: [number, number];
}

const PLACES = {
  main: { x0: 170, y0: 560, x1: 510, y1: 955, front: [340, 965], stage: "main", stay: [30, 90] },
  essence: { x0: 540, y0: 830, x1: 800, y1: 1005, front: [665, 1010], stage: "essence", stay: [20, 70] },
  arena: { x0: 870, y0: 275, x1: 1140, y1: 440, front: [1120, 300], stage: "arena", stay: [20, 70] },
  hype: { x0: 830, y0: 880, x1: 1005, y1: 1085, stay: [15, 50] },
  food: { x0: 640, y0: 420, x1: 1035, y1: 600, stay: [15, 35] },
  bar: { x0: 525, y0: 595, x1: 610, y1: 805, stay: [8, 20] },
  activities: { x0: 290, y0: 350, x1: 620, y1: 515, stay: [10, 30] },
  funfair: { x0: 250, y0: 215, x1: 630, y1: 310, stay: [10, 30] },
  smoking: { x0: 135, y0: 350, x1: 270, y1: 465, stay: [5, 14] },
  lawn: { x0: 620, y0: 640, x1: 800, y1: 790, stay: [15, 45] },
  east: { x0: 1055, y0: 600, x1: 1135, y1: 800, stay: [8, 25] },
  wcNorth: { x0: 55, y0: 330, x1: 115, y1: 385, stay: [3, 8] },
  wcWest: { x0: 40, y0: 690, x1: 85, y1: 750, stay: [3, 8] },
  wcEast: { x0: 885, y0: 285, x1: 960, y1: 345, stay: [3, 8] },
  firstAid: { x0: 125, y0: 455, x1: 215, y1: 575, stay: [10, 30] },
  vip: { x0: 40, y0: 605, x1: 158, y1: 850, stay: [30, 120] },
  gate: { x0: 50, y0: 110, x1: 210, y1: 260, stay: [2, 6] },
  southGate: { x0: 1075, y0: 1040, x1: 1190, y1: 1135, stay: [2, 6] },
} satisfies Record<string, Place>;

type PlaceName = keyof typeof PLACES;
const PLACE_NAMES = Object.keys(PLACES) as PlaceName[];
const PLACE: Place[] = PLACE_NAMES.map((n) => PLACES[n]);
const ENTRY = PLACE.map((p) => nearestNode((p.x0 + p.x1) / 2, (p.y0 + p.y1) / 2));
const GATES = [PLACE_NAMES.indexOf("gate"), PLACE_NAMES.indexOf("southGate")];

interface Group {
  members: number[];
  arrive: number;
  leave: number;
  until: number; // minute when they decide again
  gate: number;
  vip: boolean;
  fan: number; // 0–1: how much they care about the shows
  state: 0 | 1 | 2 | 3; // not here yet, inside, leaving, gone
}

export interface Crowd {
  minute: number; // minutes since GATES_OPEN, with fractions
  x: Float32Array;
  y: Float32Array;
  /** 1 while the person is on site. */
  here: Uint8Array;
  targetX: Float32Array;
  targetY: Float32Array;
  node: Uint8Array; // next walkway node, or NONE when heading straight to the target
  goal: Uint8Array; // walkway node nearest the destination
  speed: Float32Array; // personal pace, pixels per festival second
  side: Float32Array; // where on the walkway they like to walk
  groups: Group[];
  onSite: number;
  grid: Float32Array; // people per square, refreshed as the crowd moves
  /** Goes up whenever people move or the grid is recounted, so the map redraws only then. */
  version: number;
  gridVersion: number;
  /** Expected number of people on site every FORECAST_STEP minutes through the night. */
  forecast: number[];
}

export const FORECAST_STEP = 10;
const WARMUP_SECONDS = 240;

const random = (a: number, b: number) => a + Math.random() * (b - a);

function pickWeighted(weights: number[]): number {
  let r = Math.random() * weights.reduce((s, w) => s + w, 0);
  const i = weights.findIndex((w) => (r -= w) < 0);
  return i < 0 ? 0 : i;
}

const inside = (p: Place, x: number, y: number) => x >= p.x0 && x <= p.x1 && y >= p.y0 && y <= p.y1;

/**
 * A spot inside a place. At a stage the audience fans out from the front of the stage
 * and is densest right in front of it, thinning towards the back and the sides.
 */
function spotIn(place: Place): [number, number] {
  if (place.front) {
    const [fx, fy] = place.front;
    const cx = (place.x0 + place.x1) / 2;
    const cy = (place.y0 + place.y1) / 2;
    const facing = Math.atan2(cy - fy, cx - fx);
    const depth = Math.hypot(place.x1 - place.x0, place.y1 - place.y0) * 0.95;
    for (let tries = 0; tries < 12; tries++) {
      const distance = depth * (0.04 + 0.96 * Math.random() ** 1.7);
      const spread = (Math.random() + Math.random() + Math.random() - 1.5) * 1.5; // about ±80°
      const x = fx + Math.cos(facing + spread) * distance;
      const y = fy + Math.sin(facing + spread) * distance;
      if (inside(place, x, y)) return [x, y];
    }
  }
  const soft = () => (Math.random() + Math.random()) / 2;
  const k = Math.random() < 0.5 ? Math.random : soft;
  return [place.x0 + (place.x1 - place.x0) * k(), place.y0 + (place.y1 - place.y0) * k()];
}

/** What a group wants to do next. */
function choose(group: Group, minute: number): number {
  const hour = (16 + minute / 60) % 24;
  const mealtime = hour >= 18 && hour < 22 ? 2 : 1;
  const late = minute > 600 ? 2.2 : 1;
  const weights = PLACE.map((p, i) => {
    if (p.stage) {
      const draw = stageDraw(p.stage, minute);
      if (draw <= 0) return 0.02;
      const scale = p.stage === "main" ? 12 : 5;
      return draw ** 2 * scale * (0.35 + group.fan * 1.3);
    }
    switch (PLACE_NAMES[i]) {
      case "food": return 1.1 * mealtime;
      case "bar": return 0.45;
      case "hype": return 0.7 * (minute > 420 ? 2 : 1);
      case "activities": return 0.55 * (minute < 360 ? 1.6 : 0.6);
      case "funfair": return 0.5 * (minute < 360 ? 1.6 : 0.6);
      case "smoking": return 0.3;
      case "lawn": return 0.35 * late;
      case "east": return 0.15;
      case "wcNorth": case "wcWest": case "wcEast": return 0.09;
      case "firstAid": return 0.012;
      case "vip": return group.vip ? 5 : 0;
      default: return 0; // gates
    }
  });
  return pickWeighted(weights);
}

function sendGroup(crowd: Crowd, group: Group, place: number) {
  const p = PLACE[place];
  group.until = crowd.minute + random(p.stay[0], p.stay[1]);
  const [cx, cy] = spotIn(p);
  for (const i of group.members) {
    const tx = cx + random(-6, 6);
    const ty = cy + random(-6, 6);
    crowd.targetX[i] = tx;
    crowd.targetY[i] = ty;
    crowd.goal[i] = ENTRY[place];
    // Short hops don't need the walkways.
    const dx = tx - crowd.x[i];
    const dy = ty - crowd.y[i];
    crowd.node[i] = dx * dx + dy * dy < 90 * 90 ? NONE : nearestNode(crowd.x[i], crowd.y[i]);
  }
}

function enter(crowd: Crowd, group: Group) {
  group.state = 1;
  const [gx, gy] = NODES[ENTRY[group.gate]];
  for (const i of group.members) {
    crowd.x[i] = gx + random(-14, 14);
    crowd.y[i] = gy + random(-14, 14);
    crowd.here[i] = 1;
    crowd.onSite++;
  }
}

/** Builds the night's crowd as it would be at `minute` (default 22:45). */
export function createCrowd(at = 405): Crowd {
  // Built a few minutes early and then walked forward, so people are already on their way.
  const minute = Math.max(0, at - WARMUP_SECONDS / 60);
  const crowd: Crowd = {
    minute,
    x: new Float32Array(TOTAL_PEOPLE),
    y: new Float32Array(TOTAL_PEOPLE),
    here: new Uint8Array(TOTAL_PEOPLE),
    targetX: new Float32Array(TOTAL_PEOPLE),
    targetY: new Float32Array(TOTAL_PEOPLE),
    node: new Uint8Array(TOTAL_PEOPLE).fill(NONE),
    goal: new Uint8Array(TOTAL_PEOPLE),
    speed: new Float32Array(TOTAL_PEOPLE),
    side: new Float32Array(TOTAL_PEOPLE),
    groups: [],
    onSite: 0,
    grid: new Float32Array(COLS * COLS),
    version: 0,
    gridVersion: 0,
    forecast: [],
  };

  const leaveWindows = [[360, 420], [420, 540], [540, 640], [640, 700], [700, 740], [740, 790], [790, 835]];
  let i = 0;
  while (i < TOTAL_PEOPLE) {
    const size = Math.min(TOTAL_PEOPLE - i, 1 + pickWeighted([8, 30, 28, 20, 9, 5]));
    const members = Array.from({ length: size }, () => i++);
    // Arrival and departure times, in minutes after 16:00.
    const arrive = pickWeighted([10, 14, 16, 20, 18, 14, 6, 2]) * 60 + random(0, 60);
    const window = leaveWindows[pickWeighted([3, 4, 8, 34, 24, 16, 11])];
    const group: Group = {
      members,
      arrive,
      leave: Math.max(arrive + 90, random(window[0], window[1])),
      until: 0,
      gate: GATES[Math.random() < 0.6 ? 0 : 1],
      vip: Math.random() < 0.06,
      fan: Math.random(),
      state: 0,
    };
    for (const m of members) {
      crowd.speed[m] = random(1.6, 3.2); // about 0.7–1.4 m/s on this map
      crowd.side[m] = random(-9, 9);
    }
    crowd.groups.push(group);

    if (minute >= group.leave) group.state = 3;
    else if (minute >= group.arrive) {
      enter(crowd, group);
      // Already inside: place them where they would be, part-way through their stay.
      sendGroup(crowd, group, choose(group, minute));
      group.until = minute + Math.max(2, (group.until - minute) * Math.random());
      for (const m of members) {
        crowd.x[m] = crowd.targetX[m];
        crowd.y[m] = crowd.targetY[m];
        crowd.node[m] = NONE;
      }
    }
  }
  // Expected attendance: each group counts from its arrival until it leaves.
  const steps = NIGHT_MINUTES / FORECAST_STEP + 1;
  const change = new Float64Array(steps + 1);
  for (const g of crowd.groups) {
    change[Math.min(steps, Math.ceil(g.arrive / FORECAST_STEP))] += g.members.length;
    change[Math.min(steps, Math.ceil(g.leave / FORECAST_STEP))] -= g.members.length;
  }
  crowd.forecast = [];
  for (let k = 0, total = 0; k < steps; k++) crowd.forecast.push((total += change[k]));
  refreshGrid(crowd);
  for (let s = 0; s < (at - minute) * 60; s += 5) advanceCrowd(crowd, 5);
  crowd.minute = at;
  refreshGrid(crowd);
  return crowd;
}

export function refreshGrid(crowd: Crowd) {
  countSquares(crowd.x, crowd.y, crowd.here, crowd.grid);
  crowd.gridVersion++;
}

/** Moves everyone forward by `seconds` of festival time. */
export function advanceCrowd(crowd: Crowd, seconds: number) {
  crowd.minute += seconds / 60;
  crowd.version++;
  const { minute, x, y, here, node, goal, targetX, targetY, side, speed, grid } = crowd;
  const n = NODES.length;

  for (const group of crowd.groups) {
    if (group.state === 0 && minute >= group.arrive) {
      enter(crowd, group);
      sendGroup(crowd, group, choose(group, minute));
    } else if (group.state === 1 && minute >= group.leave) {
      group.state = 2;
      sendGroup(crowd, group, group.gate);
    } else if (group.state === 1 && minute >= group.until) {
      sendGroup(crowd, group, choose(group, minute));
    } else if (group.state === 2 && minute >= group.until) {
      // They disappear only once they have reached the gate.
      if (group.members.some((i) => node[i] !== NONE)) continue;
      group.state = 3;
      for (const i of group.members) {
        here[i] = 0;
        crowd.onSite--;
      }
    }
  }

  // Now and then someone standing takes a small step (about once every 45 seconds).
  const fidget = seconds / 45;
  for (let i = 0; i < TOTAL_PEOPLE; i++) {
    if (!here[i]) continue;
    let tx = targetX[i];
    let ty = targetY[i];
    const next = node[i];
    if (next !== NONE) {
      tx = NODES[next][0] + side[i];
      ty = NODES[next][1] + side[(i + 7) % TOTAL_PEOPLE];
    }
    const dx = tx - x[i];
    const dy = ty - y[i];
    const squared = dx * dx + dy * dy;
    if (next === NONE && squared < 0.04) {
      // Standing still; the small step is then walked at their normal pace.
      if (Math.random() < fidget) {
        targetX[i] += (Math.random() - 0.5) * 3;
        targetY[i] += (Math.random() - 0.5) * 3;
      }
      continue;
    }
    const distance = Math.sqrt(squared);
    // Walking is slower where it is crowded.
    const around = grid[((y[i] / CELL) | 0) * COLS + ((x[i] / CELL) | 0)] || 0;
    const step = (speed[i] * seconds) / (1 + around / 5);
    if (step >= distance) {
      x[i] = tx;
      y[i] = ty;
      if (next !== NONE) node[i] = next === goal[i] ? NONE : NEXT[next * n + goal[i]];
    } else {
      x[i] += (dx / distance) * step;
      y[i] += (dy / distance) * step;
    }
  }

  if (minute >= NIGHT_MINUTES) Object.assign(crowd, createCrowd(0));
}

/** The position of a random person on site, so busy places are likelier. */
export function randomPersonPosition(crowd: Crowd): [number, number] | null {
  for (let tries = 0; tries < 500 && crowd.onSite; tries++) {
    const i = Math.floor(Math.random() * TOTAL_PEOPLE);
    if (crowd.here[i]) return [crowd.x[i], crowd.y[i]];
  }
  return null;
}
