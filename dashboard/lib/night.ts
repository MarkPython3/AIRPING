// The rhythm of a festival night, without any artist programme: each stage simply draws
// more or fewer people as the night goes on. The curves are invented.

export type StageId = "main" | "essence" | "arena";

export const GATES_OPEN = 16 * 60; // 16:00
export const NIGHT_MINUTES = 14 * 60; // until 06:00

/** How strongly each stage pulls people (0–1), one value per hour from 16:00 to 06:00. */
const DRAW: Record<StageId, number[]> = {
  //       16   17   18   19   20   21   22   23   00   01   02   03   04   05   06
  main:    [0, 0.05, 0.2, 0.3, 0.45, 0.6, 0.75, 0.85, 0.95, 1, 0.8, 0.5, 0.3, 0.15, 0],
  essence: [0, 0.25, 0.3, 0.35, 0.4, 0.45, 0.5, 0.5, 0.55, 0.6, 0.65, 0.6, 0.45, 0.25, 0],
  arena:   [0, 0, 0, 0, 0.3, 0.4, 0.5, 0.55, 0.6, 0.65, 0.6, 0.5, 0.4, 0.25, 0],
};

export function stageDraw(stage: StageId, minute: number): number {
  const hours = DRAW[stage];
  const h = Math.min(hours.length - 1, Math.max(0, minute / 60));
  const i = Math.min(hours.length - 2, Math.floor(h));
  return hours[i] + (hours[i + 1] - hours[i]) * (h - i);
}

export function formatTime(minute: number): string {
  const t = (GATES_OPEN + Math.floor(minute)) % (24 * 60);
  return `${String(Math.floor(t / 60)).padStart(2, "0")}:${String(t % 60).padStart(2, "0")}`;
}
