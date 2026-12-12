// Pure crowd logic: positions → grid squares → zone ranking.
// It works the same with simulated or real (BLE mesh) positions.
import { CELL, MAP_SIZE, MAX_PER_SQUARE, SITE_OUTLINE, ZONES, type Zone } from "./zonesConfig";

export const COLS = Math.ceil(MAP_SIZE / CELL);

function inSite(x: number, y: number): boolean {
  let inside = false;
  for (let i = 0, j = SITE_OUTLINE.length - 1; i < SITE_OUTLINE.length; j = i++) {
    const [ax, ay] = SITE_OUTLINE[i];
    const [bx, by] = SITE_OUTLINE[j];
    if (ay > y !== by > y && x < ((bx - ax) * (y - ay)) / (by - ay) + ax) inside = !inside;
  }
  return inside;
}

/** Indexes (row * COLS + column) of the squares that are on the festival site. */
export const SITE_CELLS: number[] = [];
const MASK = new Uint8Array(COLS * COLS);
for (let i = 0; i < COLS * COLS; i++) {
  if (inSite(((i % COLS) + 0.5) * CELL, (Math.floor(i / COLS) + 0.5) * CELL)) {
    MASK[i] = 1;
    SITE_CELLS.push(i);
  }
}

const ZONE_CELLS: number[][] = ZONES.map((z) =>
  SITE_CELLS.filter((i) => {
    const x = ((i % COLS) + 0.5) * CELL;
    const y = (Math.floor(i / COLS) + 0.5) * CELL;
    return x >= z.x0 && x < z.x1 && y >= z.y0 && y < z.y1;
  }),
);

/** People per grid square. `present[i]` is 1 for people on site (all of them when omitted). */
export function countSquares(
  x: Float32Array,
  y: Float32Array,
  present?: Uint8Array,
  grid: Float32Array = new Float32Array(COLS * COLS),
): Float32Array {
  grid.fill(0);
  for (let i = 0; i < x.length; i++) {
    if (present && !present[i]) continue;
    const col = (x[i] / CELL) | 0;
    const row = (y[i] / CELL) | 0;
    if (col >= 0 && col < COLS && row >= 0 && row < COLS) grid[row * COLS + col]++;
  }
  return grid;
}

const RADIUS = 2;

/**
 * Averages each square with the RADIUS squares on either side along one direction
 * (step 1 = across, step COLS = down), ignoring off-site squares. A running sum keeps it
 * to a couple of operations per square.
 */
function blurPass(from: Float32Array, step: number): Float32Array {
  const to = new Float32Array(from.length);
  for (let line = 0; line < COLS; line++) {
    const start = step === 1 ? line * COLS : line;
    let sum = 0;
    let count = 0;
    for (let k = 0; k < RADIUS && k < COLS; k++) {
      const cell = start + k * step;
      if (MASK[cell]) {
        sum += from[cell];
        count++;
      }
    }
    for (let i = 0; i < COLS; i++) {
      const enter = i + RADIUS;
      if (enter < COLS) {
        const cell = start + enter * step;
        if (MASK[cell]) {
          sum += from[cell];
          count++;
        }
      }
      const leave = i - RADIUS - 1;
      if (leave >= 0) {
        const cell = start + leave * step;
        if (MASK[cell]) {
          sum -= from[cell];
          count--;
        }
      }
      to[start + i * step] = count ? sum / count : 0;
    }
  }
  return to;
}

/** Two blur rounds so the heatmap flows instead of looking blocky. */
export const smooth = (grid: Float32Array) =>
  blurPass(blurPass(blurPass(blurPass(grid, 1), COLS), 1), COLS);

export interface ZoneReading {
  zone: Zone;
  count: number;
  perSquare: number;
  percent: number; // average square fill, % of MAX_PER_SQUARE
  crowded: boolean;
}

/** Zones ordered from most to least crowded. */
export function rankZones(grid: Float32Array, threshold: number): ZoneReading[] {
  return ZONES.map((zone, z) => {
    const count = ZONE_CELLS[z].reduce((sum, i) => sum + grid[i], 0);
    const perSquare = count / ZONE_CELLS[z].length;
    // Rounded down, so the shown % never reaches the threshold before the badge does.
    const percent = Math.floor((perSquare * 100) / MAX_PER_SQUARE);
    return { zone, count, perSquare, percent, crowded: percent >= threshold };
  }).sort((a, b) => b.perSquare - a.perSquare);
}

const STOPS = [
  [37, 99, 235], // blue
  [6, 182, 212], // cyan
  [34, 197, 94], // green
  [250, 204, 21], // yellow
  [249, 115, 22], // orange
  [220, 38, 38], // red
];

/** Blue (empty) → red (at or above the crowded threshold). */
export function heatRgb(perSquare: number, threshold: number): [number, number, number] {
  const fill = perSquare / ((MAX_PER_SQUARE * threshold) / 100);
  const t = Math.min(1, Number.isFinite(fill) ? Math.max(0, fill) : 0) * (STOPS.length - 1);
  const i = Math.min(STOPS.length - 2, Math.floor(t));
  const k = t - i;
  const mix = (c: number) => Math.round(STOPS[i][c] + (STOPS[i + 1][c] - STOPS[i][c]) * k);
  return [mix(0), mix(1), mix(2)];
}

export const heatColor = (perSquare: number, threshold: number) =>
  `rgb(${heatRgb(perSquare, threshold).join(",")})`;
