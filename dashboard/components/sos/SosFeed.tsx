"use client";
// The incident queue: open alerts as tiles (newest needing help first), closed ones folded
// away, and a calm "All clear" that explains where alerts come from when there are none.

import { ChevronRight, MoreHorizontal, RotateCcw } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import {
  categoryLabels, formatElapsed, isActive, progressOf, responseSeconds, stageOf, type SosIncident,
} from "@/lib/sos/types";
import { useNow } from "@/lib/useNow";
import { elapsedOf } from "./SosDetail";
import type { useSos } from "./useSos";

interface Props {
  sos: ReturnType<typeof useSos>;
  selectedId: string | null;
  onSelect: (id: string) => void;
}

const toneText = { danger: "text-danger", signal: "text-signal", mute: "text-mute" } as const;

function Tile({ item, selected, now, onSelect }: { item: SosIncident; selected: boolean; now: number; onSelect: () => void }) {
  const stage = stageOf(item);
  const { step } = progressOf(item);
  const active = isActive(item);
  const responded = responseSeconds(item);
  return (
    <li>
      <button
        type="button"
        aria-pressed={selected}
        onClick={onSelect}
        data-testid="incident-tile"
        className={`press tile relative flex w-full items-center gap-3 overflow-hidden rounded-[14px] py-2.5 pl-4 pr-3 text-left ${
          selected ? "bg-fill ring-1 ring-line" : "hover:bg-fill/60"
        }`}
      >
        <span
          className={`absolute inset-y-2 left-0 w-[3px] rounded-r-full ${
            item.status === "BACKEND_RECEIVED" ? "bg-danger" : item.status === "IN_PROGRESS" ? "bg-signal" : "bg-transparent"
          }`}
          aria-hidden
        />
        <span className="min-w-0 flex-1">
          <span className="flex items-center gap-2">
            <span className={`truncate text-[15px] ${active ? "font-semibold" : "text-mute"}`}>{item.displayName}</span>
            <span className="shrink-0 rounded-full border border-line px-1.5 py-px text-[10px] font-medium text-mute">
              {categoryLabels[item.category]}
            </span>
          </span>
          <span className="mt-1 flex items-center gap-2 text-[12px]">
            <span className="flex gap-[3px]" aria-hidden>
              {[0, 1, 2, 3].map((i) => (
                <span
                  key={i}
                  className={`h-1 w-2.5 rounded-full ${i <= step && item.status !== "CANCELLED" ? "bg-signal" : i <= step ? "bg-mute" : "bg-line"}`}
                />
              ))}
            </span>
            <span className={toneText[stage.tone]}>{stage.label}</span>
            {responded !== null && active && <span className="text-mute">· in {formatElapsed(responded)}</span>}
          </span>
        </span>
        <span className={`shrink-0 font-mono text-[13px] tabular-nums ${active ? "" : "text-mute"}`}>
          {now ? formatElapsed(elapsedOf(item, now)) : ""}
        </span>
      </button>
    </li>
  );
}

function AllClear({ connection, compact }: { connection: "connecting" | "live" | "offline"; compact: boolean }) {
  const live = connection === "live";
  const title = live ? "All clear" : connection === "offline" ? "Relay offline" : "Connecting…";
  const dot = live ? "bg-signal" : connection === "offline" ? "bg-danger" : "bg-mute";
  // With closed alerts below (or a card open above), a one-line state keeps the history in view.
  if (compact) {
    return (
      <div className="flex items-center gap-3 px-3 pb-2 pt-1" data-testid="all-clear">
        <span className={`relative h-2 w-2 shrink-0 rounded-full ${dot}`} aria-hidden>
          {live && <span className="ping-soft absolute inset-0 rounded-full bg-signal" />}
        </span>
        <p className="min-w-0 text-[13px] leading-snug">
          <span className="font-semibold">{title}</span>
          <span className="text-mute">
            {live ? " · listening for SOS" : connection === "offline" ? " · reconnecting by itself" : ""}
          </span>
        </p>
      </div>
    );
  }
  return (
    <div className="console-idle flex flex-col items-center px-6 pb-6 pt-8 text-center" data-testid="all-clear">
      <span className={`idle-radar relative flex h-24 w-24 items-center justify-center ${live ? "" : "is-off"}`} aria-hidden>
        <span />
        <span />
        <i className={`h-2.5 w-2.5 rounded-full ${dot}`} />
      </span>
      <h3 className="mt-3 text-[22px] font-semibold tracking-tight">
        {title}
      </h3>
      <p className="mt-1 max-w-[17rem] text-[13px] leading-snug text-mute">
        {live
          ? "Listening for SOS from the phones. An alert shows up here the moment Festival HQ relays it."
          : connection === "offline"
            ? "Reconnecting by itself. Alerts sent meanwhile are replayed when it is back."
            : "Opening the relay from Festival HQ."}
      </p>
      {/* How an alert gets here */}
      <ol className="relay-path mt-5 grid w-full max-w-[17rem] grid-cols-4 text-[10px] leading-tight text-mute" aria-label="How an SOS reaches this console">
        {["Phone", "Phones nearby", "Festival HQ", "This console"].map((label, i) => (
          <li key={label} className="relative flex flex-col items-center gap-1.5">
            <span className={`relative z-10 h-2 w-2 rounded-full ${i === 3 ? "bg-signal" : "border border-mute bg-paper"}`} />
            {label}
          </li>
        ))}
      </ol>
      <p className="mt-2 text-[10px] text-mute">Bluetooth mesh, then the internet from Festival HQ</p>
    </div>
  );
}

export default function SosFeed({ sos, selectedId, onSelect }: Props) {
  const now = useNow();
  const [menu, setMenu] = useState(false);
  const menuRef = useRef<HTMLDivElement>(null);
  const open = sos.incidents.filter(isActive);
  const closed = sos.incidents.filter((item) => !isActive(item));
  const times = sos.incidents.map(responseSeconds).filter((s): s is number => s !== null).sort((a, b) => a - b);
  const median = times.length ? times[Math.floor((times.length - 1) / 2)] : null;

  useEffect(() => {
    if (!menu) return;
    const away = (event: PointerEvent) => {
      if (!menuRef.current?.contains(event.target as Node)) setMenu(false);
    };
    const esc = (event: KeyboardEvent) => event.key === "Escape" && setMenu(false);
    window.addEventListener("pointerdown", away);
    window.addEventListener("keydown", esc);
    return () => {
      window.removeEventListener("pointerdown", away);
      window.removeEventListener("keydown", esc);
    };
  }, [menu]);

  return (
    <section aria-labelledby="sos-title" className="flex h-full min-h-0 flex-col">
      <div className="flex h-12 shrink-0 items-center gap-2 px-5">
        <h2 id="sos-title" className="text-[15px] font-semibold tracking-tight">
          Incidents{" "}
          <span className={`ml-1 font-mono ${open.length ? "text-danger" : "text-mute"}`}>{open.length}</span>
        </h2>
        {median !== null && (
          <span className="text-[12px] text-mute" title="Median time from the alert reaching the console to help being sent">
            · median response <span className="font-mono text-ink">{formatElapsed(median)}</span>
          </span>
        )}
        <div ref={menuRef} className="relative ml-auto">
          <button
            type="button"
            onClick={() => setMenu((v) => !v)}
            aria-label="Incident options"
            aria-expanded={menu}
            className="press -mr-2 flex h-11 w-11 items-center justify-center rounded-full text-mute"
          >
            <MoreHorizontal className="h-5 w-5" aria-hidden />
          </button>
          {menu && (
            <div className="sheet menu-in absolute right-0 top-11 z-[1200] w-60 rounded-[14px] border border-line p-1.5 shadow-2xl">
              <button
                type="button"
                onClick={() => {
                  setMenu(false);
                  if (confirm("Reset the demo? This hides every phone SOS so far, on every open dashboard.")) void sos.clearMesh();
                }}
                className="press flex w-full items-center gap-2.5 rounded-[10px] px-3 py-2.5 text-left text-[14px] hover:bg-fill"
              >
                <RotateCcw className="h-4 w-4 text-mute" aria-hidden />
                <span>
                  Reset demo
                  <span className="block text-[11px] text-mute">Hide all phone alerts so far</span>
                </span>
              </button>
            </div>
          )}
        </div>
      </div>
      {sos.error && <p role="alert" className="px-5 pb-2 text-[12px] text-danger">{sos.error}</p>}
      <div className="min-h-0 flex-1 overflow-y-auto px-2 pb-3">
        {open.length === 0 && <AllClear
            connection={sos.relay === "live" || sos.connection === "live" ? "live" : sos.relay}
            compact={closed.length > 0 || selectedId !== null}
          />}
        <ul className="grid gap-1">
          {open.map((item) => (
            <Tile key={item.id} item={item} now={now} selected={selectedId === item.id} onSelect={() => onSelect(item.id)} />
          ))}
        </ul>
        {closed.length > 0 && (
          <details className="closed-group mt-2" open={open.length === 0 && closed.length <= 3}>
            <summary className="press flex h-10 cursor-pointer list-none items-center gap-1.5 px-3 text-[12px] font-medium text-mute">
              <ChevronRight className="chev h-3.5 w-3.5" aria-hidden />
              Closed <span className="font-mono">{closed.length}</span>
            </summary>
            <ul className="grid gap-1">
              {closed.map((item) => (
                <Tile key={item.id} item={item} now={now} selected={selectedId === item.id} onSelect={() => onSelect(item.id)} />
              ))}
            </ul>
          </details>
        )}
      </div>
    </section>
  );
}
