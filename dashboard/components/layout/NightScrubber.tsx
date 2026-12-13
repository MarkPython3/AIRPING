"use client";
// The night from 16:00 to 06:00: expected attendance, where we are now, and a slider
// to jump to any time.
import { useMemo, useState } from "react";
import { formatTime, NIGHT_MINUTES } from "@/lib/night";
import { FORECAST_STEP } from "@/lib/simulation";

const HOURS = [0, 2, 4, 6, 8, 10, 12, 14]; // 16:00, 18:00 … 06:00

interface Props {
  minute: number;
  forecast: number[];
  onJump: (minute: number) => void;
}

export default function NightScrubber({ minute, forecast, onJump }: Props) {
  const [dragging, setDragging] = useState<number | null>(null);
  const shown = dragging ?? minute;

  const { area, peak, peakAt } = useMemo(() => {
    const max = Math.max(1, ...forecast);
    const step = 1000 / Math.max(1, forecast.length - 1);
    const points = forecast.map((v, i) => `${(i * step).toFixed(1)},${(40 - (v / max) * 36).toFixed(1)}`);
    const top = forecast.indexOf(max);
    return {
      area: forecast.length ? `M0,40 L${points.join(" L")} L1000,40 Z` : "",
      peak: max,
      peakAt: top * FORECAST_STEP,
    };
  }, [forecast]);

  const commit = () => {
    if (dragging !== null) onJump(dragging);
    setDragging(null);
  };

  return (
    <div className="border-t border-line px-4 pb-2 pt-1.5">
      <div className="flex justify-between text-[11px] text-mute">
        <span>Expected on site</span>
        <span>
          Peak <span className="font-mono text-ink">{Math.round(peak / 100) / 10}k</span> at{" "}
          <span className="font-mono text-ink">{formatTime(peakAt)}</span>
        </span>
      </div>
      <div className="relative mt-1 h-10">
        <svg viewBox="0 0 1000 40" preserveAspectRatio="none" className="absolute inset-0 h-full w-full" aria-hidden>
          <path d={area} className="fill-ink/10 stroke-ink/30" strokeWidth={1} vectorEffect="non-scaling-stroke" />
        </svg>
        <div
          className="pointer-events-none absolute inset-y-0 w-0.5 rounded-full bg-ink"
          style={{ left: `${(Math.min(shown, NIGHT_MINUTES) / NIGHT_MINUTES) * 100}%` }}
        >
          {dragging !== null && (
            <span className="material absolute -top-1 left-1.5 rounded-md px-1.5 font-mono text-[11px]">
              {formatTime(dragging)}
            </span>
          )}
        </div>
        <input
          type="range"
          min={0}
          max={NIGHT_MINUTES}
          step={5}
          value={Math.round(shown)}
          aria-label="Time of night"
          aria-valuetext={formatTime(shown)}
          onChange={(e) => setDragging(Number(e.target.value))}
          onPointerUp={commit}
          onKeyUp={commit}
          onBlur={commit}
          className="scrubber absolute inset-0 h-full w-full cursor-pointer"
        />
      </div>
      <div className="relative h-3 font-mono text-[10px] text-mute" aria-hidden>
        {HOURS.map((h) => (
          <span
            key={h}
            className={`absolute -translate-x-1/2 first:translate-x-0 last:-translate-x-full ${h % 6 ? "max-sm:hidden" : ""}`}
            style={{ left: `${((h * 60) / NIGHT_MINUTES) * 100}%` }}
          >
            {formatTime(h * 60)}
          </span>
        ))}
      </div>
    </div>
  );
}
