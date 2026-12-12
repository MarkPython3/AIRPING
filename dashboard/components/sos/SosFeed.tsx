"use client";

import { Volume2, VolumeX } from "lucide-react";
import { categoryLabels, isActive, statusLabels } from "@/lib/sos/types";
import type { useSos } from "./useSos";

interface Props {
  sos: ReturnType<typeof useSos>;
  selectedId: string | null;
  onSelect: (id: string) => void;
}

export default function SosFeed({ sos, selectedId, onSelect }: Props) {
  return (
    <section aria-labelledby="sos-title" className="flex h-full min-h-0 flex-col">
      <div className="flex items-center justify-between gap-2 px-4 pt-1">
        <h2 id="sos-title" className="text-[17px] font-semibold tracking-tight">
          SOS <span className="font-mono text-mute">{sos.counts.active}</span>
        </h2>
        <button
          type="button"
          onClick={() => { if (confirm("Clear all phone SOS alerts from the dashboard?")) void sos.clearMesh(); }}
          className="press ml-auto h-9 rounded-full px-3 text-[12px] text-mute"
          title="Demo reset: hide every SOS alert from the phones so far"
        >
          Clear
        </button>
        <button
          type="button"
          onClick={sos.toggleSound}
          aria-pressed={sos.sound}
          aria-label="Alert sound"
          className="press flex h-11 w-11 items-center justify-center rounded-lg text-mute"
        >
          {sos.sound ? <Volume2 className="h-5 w-5" aria-hidden /> : <VolumeX className="h-5 w-5" aria-hidden />}
        </button>
      </div>
      <p role="status" className="flex items-center gap-1.5 px-4 pb-2 text-[11px] text-mute">
        <span className={`h-1.5 w-1.5 rounded-full ${sos.connection === "live" ? "bg-signal" : "bg-danger"}`} aria-hidden />
        {sos.connection === "live" ? "Listening for alerts" :
          sos.connection === "offline" ? "Server connection lost. Reconnecting…" : "Connecting…"}
      </p>
      {sos.error && <p role="alert" className="px-4 pb-2 text-[12px] text-danger">{sos.error}</p>}
      <ul className="min-h-0 flex-1 overflow-y-auto px-4">
        {sos.incidents.length === 0 && sos.connection === "live" && (
          <li className="border-t border-line py-4 text-[13px] text-mute">No alerts.</li>
        )}
        {sos.incidents.map((item) => (
          <li key={item.id} className="border-t border-line">
            <button
              type="button"
              aria-pressed={selectedId === item.id}
              onClick={() => onSelect(item.id)}
              className={`press min-h-11 w-full py-2 text-left ${isActive(item) ? "" : "opacity-50"}`}
            >
              <span className={`block break-words text-[14px] ${selectedId === item.id ? "font-semibold" : ""}`}>
                {item.displayName}
              </span>
              <span className={`block text-[11px] ${isActive(item) ? "text-danger" : "text-mute"}`}>
                {categoryLabels[item.category]} · {statusLabels[item.status]}
                {item.cancellationRequested && " · cancellation requested"}
              </span>
            </button>
          </li>
        ))}
      </ul>
    </section>
  );
}
