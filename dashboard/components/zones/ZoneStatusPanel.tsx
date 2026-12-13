"use client";
// Zones, most crowded first, each with a small capacity bar and a tick at the "crowded" line.
// Exceptions get a pill; everything else stays quiet. On a phone only the top five show.
import { useState } from "react";
import type { ZoneReading } from "@/lib/crowd";
import type { ZoneId } from "@/lib/zonesConfig";

interface Props {
  readings: ZoneReading[]; // already ordered, most crowded first
  threshold: number;
  onThreshold: (value: number) => void;
  selectedId: ZoneId | null;
  onSelect: (id: ZoneId) => void;
}

const PHONE_ROWS = 5;

export default function ZoneStatusPanel({ readings, threshold, onThreshold, selectedId, onSelect }: Props) {
  const [all, setAll] = useState(false);
  const crowded = readings.filter((r) => r.crowded).length;
  return (
    <section className="flex h-full min-h-0 flex-col" aria-labelledby="zones-title">
      <div className="flex h-12 shrink-0 items-center justify-between gap-2 px-5">
        <h2 id="zones-title" className="text-[15px] font-semibold tracking-tight">
          Zones <span className="ml-1 font-mono text-mute">{readings.length}</span>
        </h2>
        <span className={`text-[12px] ${crowded ? "font-semibold text-ink" : "text-mute"}`}>
          {crowded ? `${crowded} crowded` : "none crowded"}
        </span>
      </div>

      <ol className="min-h-0 flex-1 overflow-y-auto px-2 pb-6 [mask-image:linear-gradient(to_bottom,black_calc(100%-32px),transparent)]">
        {readings.map((r, index) => {
          const selected = selectedId === r.zone.id;
          return (
            <li key={r.zone.id} className={index >= PHONE_ROWS && !all ? "max-lg:hidden" : ""}>
              <button
                type="button"
                aria-pressed={selected}
                onClick={() => onSelect(r.zone.id)}
                className={`press flex min-h-11 w-full items-center gap-2.5 rounded-[12px] px-3 py-1.5 text-left ${
                  selected ? "bg-fill ring-1 ring-line" : "hover:bg-fill/60"
                }`}
              >
                <span className="min-w-0 flex-1">
                  <span className={`flex items-center gap-2 text-[14px] leading-snug ${selected ? "font-semibold" : ""}`}>
                    {/* Long names ("Main Entrance / Exit") wrap to a second line instead of losing their end. */}
                    <span className="min-w-0 text-pretty break-words">{r.zone.name}</span>
                    {r.crowded && (
                      <span className="shrink-0 rounded-full bg-ink px-1.5 py-px text-[10px] font-bold uppercase tracking-[0.04em] text-paper">
                        Crowded
                      </span>
                    )}
                  </span>
                  <span className="block text-[11px] tabular-nums text-mute">
                    {Math.round(r.count).toLocaleString("en-US")} people
                  </span>
                </span>
                <span className="relative h-1 w-11 shrink-0 rounded-full bg-line" aria-hidden>
                  <span
                    className={`capacity absolute inset-y-0 left-0 w-full origin-left rounded-full ${r.crowded ? "bg-ink" : "bg-mute"}`}
                    style={{ transform: `scaleX(${Math.min(100, r.percent) / 100})` }}
                  />
                  {/* the crowded line */}
                  <span className="absolute -top-[3px] h-2.5 w-px bg-ink/70" style={{ left: `${threshold}%` }} />
                </span>
                <span
                  className={`w-9 shrink-0 text-right font-mono text-[13px] tabular-nums ${r.crowded ? "font-semibold" : "text-mute"}`}
                >
                  {r.percent}%
                </span>
              </button>
            </li>
          );
        })}
        {readings.length > PHONE_ROWS && (
          <li className="lg:hidden">
            <button
              type="button"
              onClick={() => setAll((v) => !v)}
              className="press h-11 w-full rounded-[12px] px-3 text-left text-[13px] font-medium text-mute"
            >
              {all ? "Show fewer" : `Show all ${readings.length}`}
            </button>
          </li>
        )}
      </ol>

      <label className="block shrink-0 border-t border-line px-5 py-3 text-[12px] text-mute">
        <span className="flex justify-between">
          <span>Crowded from</span>
          <span className="font-mono font-semibold text-ink">{threshold}%</span>
        </span>
        <input
          type="range"
          min={40}
          max={100}
          step={5}
          value={threshold}
          onChange={(e) => onThreshold(Number(e.target.value))}
          className="threshold mt-2 w-full"
          style={{ "--fill": `${((threshold - 40) / 60) * 100}%` } as React.CSSProperties}
        />
      </label>
    </section>
  );
}
