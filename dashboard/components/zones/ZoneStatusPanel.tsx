import SimulatedBadge from "@/components/layout/SimulatedBadge";
import { heatColor, type ZoneReading } from "@/lib/crowd";
import type { ZoneId } from "@/lib/zonesConfig";

interface Props {
  readings: ZoneReading[]; // already ordered, most crowded first
  threshold: number;
  onThreshold: (value: number) => void;
  selectedId: ZoneId | null;
  onSelect: (id: ZoneId) => void;
}

export default function ZoneStatusPanel({ readings, threshold, onThreshold, selectedId, onSelect }: Props) {
  return (
    <section className="flex h-full min-h-0 flex-col">
      <div className="flex items-center justify-between gap-2 px-4 pb-2 pt-3">
        <h2 className="text-[17px] font-semibold tracking-tight">Zones</h2>
        <SimulatedBadge />
      </div>

      <ol className="min-h-0 flex-1 overflow-y-auto px-4">
        {readings.map((r) => (
          <li key={r.zone.id} className="border-t border-line">
            <button
              type="button"
              aria-pressed={selectedId === r.zone.id}
              onClick={() => onSelect(r.zone.id)}
              className={`press flex min-h-11 w-full items-center gap-3 py-1.5 text-left ${
                selectedId === r.zone.id ? "font-semibold" : ""
              }`}
            >
              <span
                className="h-2.5 w-2.5 shrink-0 rounded-full"
                style={{ background: heatColor(r.perSquare, threshold) }}
                aria-hidden
              />
              <span className="min-w-0 flex-1">
                <span className="block truncate text-[14px]">{r.zone.name}</span>
                <span className="block text-[11px] tabular-nums text-mute">
                  {Math.round(r.count).toLocaleString("en-US")} people
                </span>
              </span>
              <span className="text-right">
                <span className="block font-mono text-[14px] tabular-nums">{r.percent}%</span>
                <span className={`block text-[11px] font-semibold ${r.crowded ? "text-danger" : "text-mute"}`}>
                  {r.crowded ? "CROWDED" : "OK"}
                </span>
              </span>
            </button>
          </li>
        ))}
      </ol>

      <label className="block border-t border-line px-4 py-2 text-[12px] text-mute">
        <span className="flex justify-between">
          <span>Crowded from</span>
          <span className="font-semibold text-ink">{threshold}% full</span>
        </span>
        <input
          type="range"
          min={40}
          max={100}
          step={5}
          value={threshold}
          onChange={(e) => onThreshold(Number(e.target.value))}
          className="h-7 w-full accent-ink"
        />
      </label>
    </section>
  );
}
