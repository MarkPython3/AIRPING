"use client";
// The console's command bar. System health first (is the phones' relay connected, how many
// SOS are open, the real time), then the crowd simulator, grouped and labelled as simulated.
// On a phone the simulator folds into a "⋯" sheet.

import { Bell, BellOff, Moon, MoreHorizontal, Pause, Play, Sun } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { clockTime, useNow } from "@/lib/useNow";
import type { Theme } from "@/lib/useTheme";
import { SPEEDS, type SimSpeed } from "@/lib/useFestivalSimulation";
import SimulatedBadge from "./SimulatedBadge";

interface Props {
  clock: string; // simulated festival time
  onSite: number;
  running: boolean;
  speed: SimSpeed;
  showHeat: boolean;
  showPeople: boolean;
  showMesh: boolean;
  theme: Theme;
  onToggle: () => void;
  onSpeed: (speed: SimSpeed) => void;
  onHeat: () => void;
  onPeople: () => void;
  onMesh: () => void;
  onTheme: () => void;
  relay: "connecting" | "live" | "offline";
  lastEventAt: number | null;
  openCount: number;
  topic: string;
  sound: boolean;
  soundWanted: boolean;
  onSound: () => void;
}

function Segment(props: { on: boolean; onClick: () => void; title: string; children: React.ReactNode }) {
  return (
    <button
      type="button"
      aria-pressed={props.on}
      onClick={props.onClick}
      title={props.title}
      className={`press h-8 min-w-9 rounded-[8px] px-2.5 text-[12px] font-medium ${props.on ? "bg-fill text-ink ring-1 ring-inset ring-line" : "text-mute"}`}
    >
      {props.children}
    </button>
  );
}

export function Glyph({ className = "" }: { className?: string }) {
  return (
    <svg viewBox="28 28 52 52" className={className} aria-hidden>
      <rect x="28" y="28" width="52" height="52" rx="12" className="fill-fill stroke-line" strokeWidth="1" />
      <path
        d="M37,47 C46.4,37.6 61.6,37.6 71,47 M44,55 C49.5,49.5 58.5,49.5 64,55"
        fill="none"
        className="stroke-ink"
        strokeWidth="3.2"
        strokeLinecap="round"
      />
      <circle cx="54" cy="65" r="3.5" className="fill-signal" />
    </svg>
  );
}

const ago = (now: number, at: number | null) => {
  if (!at || !now) return "no events yet";
  const s = Math.max(0, Math.round((now - at) / 1000));
  return s < 60 ? `last event ${s}s ago` : s < 3600 ? `last event ${Math.round(s / 60)} min ago` : `last event ${clockTime(at)}`;
};

function Relay({ relay, lastEventAt, topic, now, compact }: { relay: Props["relay"]; lastEventAt: number | null; topic: string; now: number; compact?: boolean }) {
  const label = relay === "live" ? "Mesh relay live" : relay === "offline" ? "Relay offline" : "Connecting relay";
  return (
    <span
      role="status"
      data-testid="relay"
      data-state={relay}
      title={`Alerts from the phones arrive through Festival HQ, which posts them to the ntfy topic ${topic}. ${ago(now, lastEventAt)}.`}
      className="inline-flex items-center gap-2 whitespace-nowrap text-[13px]"
    >
      <span className={`relay-dot relative h-2 w-2 rounded-full ${relay === "live" ? "bg-signal" : relay === "offline" ? "bg-danger" : "bg-mute"}`} aria-hidden>
        {relay === "live" && <span className="ping-soft absolute inset-0 rounded-full bg-signal" />}
      </span>
      <span className={compact ? "sr-only" : ""}>{label}</span>
    </span>
  );
}

function SoundButton({ sound, soundWanted, onSound }: Pick<Props, "sound" | "soundWanted" | "onSound">) {
  const armed = sound && soundWanted;
  const needsClick = soundWanted && !sound;
  return (
    <button
      type="button"
      onClick={onSound}
      aria-pressed={armed}
      data-testid="sound"
      title={armed ? "Alert sound on. Click to mute." : needsClick ? "Browsers only allow sound after a click. Click anywhere to arm it." : "Alert sound off. Click to turn on."}
      className={`press inline-flex h-8 items-center gap-1.5 whitespace-nowrap rounded-full px-3 text-[12px] font-medium ${
        needsClick ? "sound-nudge bg-fill text-ink ring-1 ring-line" : "text-mute"
      }`}
    >
      {armed ? <Bell className="h-3.5 w-3.5 text-ink" aria-hidden /> : <BellOff className="h-3.5 w-3.5" aria-hidden />}
      <span>{armed ? "Sound on" : needsClick ? "Click to arm sound" : "Sound off"}</span>
    </button>
  );
}

function SimSheet(props: Props) {
  const row = "flex items-center justify-between gap-3 border-t border-line py-2.5";
  return (
    <div role="group" aria-label="Crowd simulation">
      <div className="flex items-center justify-between gap-3 pb-2.5">
        <SimulatedBadge />
        <span className="text-[12px] text-mute">
          <span className="font-mono text-[15px] font-semibold tabular-nums text-ink" title="Simulated festival time">{props.clock}</span>
          {" · "}
          <span className="font-mono tabular-nums text-ink">{props.onSite.toLocaleString("en-US")}</span> on site
        </span>
      </div>
      <div className={row}>
        <span className="text-[13px] text-mute">Map layers</span>
        <span className="flex gap-0.5 rounded-[10px] bg-fill p-0.5">
          <Segment on={props.showHeat} onClick={props.onHeat} title="Heatmap (H)">Heatmap</Segment>
          <Segment on={props.showPeople} onClick={props.onPeople} title="People (P)">People</Segment>
      <Segment on={props.showMesh} onClick={props.onMesh} title="Mesh traffic (M)">Mesh</Segment>
          <Segment on={props.showMesh} onClick={props.onMesh} title="Mesh traffic (M)">Mesh</Segment>
        </span>
      </div>
      <div className={row}>
        <span className="text-[13px] text-mute">Simulation</span>
        <span className="flex items-center gap-0.5 rounded-[10px] bg-fill p-0.5">
          <button
            type="button"
            onClick={props.onToggle}
            aria-label={props.running ? "Pause simulation" : "Resume simulation"}
            title={`${props.running ? "Pause" : "Resume"} (Space)`}
            className="press flex h-8 w-9 items-center justify-center rounded-[8px] text-ink"
          >
            {props.running ? <Pause className="h-3.5 w-3.5" aria-hidden /> : <Play className="h-3.5 w-3.5" aria-hidden />}
          </button>
          {SPEEDS.map((s) => (
            <Segment key={s} on={props.speed === s} onClick={() => props.onSpeed(s)} title={`${s}x speed (${s})`}>
              {s}x
            </Segment>
          ))}
        </span>
      </div>
    </div>
  );
}

function SimControls(props: Props) {
  return (
    <div
      role="group"
      aria-label="Crowd simulation"
      className="flex items-center gap-1 rounded-[12px] border border-line p-1 pl-2.5"
    >
      <SimulatedBadge />
      <span className="ml-1.5 font-mono text-[15px] font-semibold tabular-nums" title="Simulated festival time">
        {props.clock}
      </span>
      <span className="mx-1.5 whitespace-nowrap text-[12px] text-mute max-2xl:hidden" title="Simulated people on site">
        <span className="font-mono text-ink tabular-nums">{props.onSite.toLocaleString("en-US")}</span> on site
      </span>
      <span className="mx-0.5 h-5 w-px bg-line" aria-hidden />
      <Segment on={props.showHeat} onClick={props.onHeat} title="Heatmap (H)">Heatmap</Segment>
      <Segment on={props.showPeople} onClick={props.onPeople} title="People (P)">People</Segment>
      <Segment on={props.showMesh} onClick={props.onMesh} title="Mesh traffic (M)">Mesh</Segment>
      <span className="mx-0.5 h-5 w-px bg-line" aria-hidden />
      <button
        type="button"
        onClick={props.onToggle}
        aria-label={props.running ? "Pause simulation" : "Resume simulation"}
        title={`${props.running ? "Pause" : "Resume"} (Space)`}
        className="press flex h-8 w-8 items-center justify-center rounded-[8px] text-ink"
      >
        {props.running ? <Pause className="h-3.5 w-3.5" aria-hidden /> : <Play className="h-3.5 w-3.5" aria-hidden />}
      </button>
      {SPEEDS.map((s) => (
        <Segment key={s} on={props.speed === s} onClick={() => props.onSpeed(s)} title={`${s}x speed (${s})`}>
          {s}x
        </Segment>
      ))}
    </div>
  );
}

export default function Header(props: Props) {
  const now = useNow();
  const [sheet, setSheet] = useState(false);
  const sheetRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!sheet) return;
    const away = (event: PointerEvent) => {
      if (!sheetRef.current?.contains(event.target as Node)) setSheet(false);
    };
    const esc = (event: KeyboardEvent) => event.key === "Escape" && setSheet(false);
    window.addEventListener("pointerdown", away);
    window.addEventListener("keydown", esc);
    return () => {
      window.removeEventListener("pointerdown", away);
      window.removeEventListener("keydown", esc);
    };
  }, [sheet]);

  const themeButton = (
    <button
      type="button"
      onClick={props.onTheme}
      aria-label={props.theme === "dark" ? "Switch to light mode" : "Switch to dark mode"}
      title="Light or dark (T)"
      className="press flex h-9 w-9 items-center justify-center rounded-full text-mute"
    >
      {props.theme === "dark" ? <Sun className="h-4 w-4" aria-hidden /> : <Moon className="h-4 w-4" aria-hidden />}
    </button>
  );

  return (
    <header className="relative z-[1100] flex h-14 shrink-0 items-center gap-3 border-b border-line px-4 lg:gap-5">
      <div className="flex min-w-0 items-center gap-2.5">
        <Glyph className="h-7 w-7 shrink-0" />
        <div className="min-w-0 leading-tight">
          <h1 className="truncate text-[15px] font-semibold tracking-tight">Festival HQ</h1>
          <p className="truncate text-[11px] text-mute">
            AirPing console<span className="max-sm:hidden"> · Beach, Please! Costinești</span>
          </p>
        </div>
      </div>

      {/* System health */}
      <div className="flex items-center gap-4 lg:ml-2 lg:border-l lg:border-line lg:pl-5">
        <span className="max-lg:hidden">
          <Relay relay={props.relay} lastEventAt={props.lastEventAt} topic={props.topic} now={now} />
        </span>
        <span
          className="inline-flex items-baseline gap-1.5 whitespace-nowrap text-[13px] text-mute max-lg:hidden"
          data-testid="open-count"
        >
          Open SOS
          <span className={`font-mono text-[15px] font-semibold tabular-nums ${props.openCount ? "text-danger" : "text-ink"}`}>
            {props.openCount}
          </span>
        </span>
        <span className="max-lg:hidden">
          <SoundButton sound={props.sound} soundWanted={props.soundWanted} onSound={props.onSound} />
        </span>
      </div>

      <div className="ml-auto flex items-center gap-3">
        <span className="hidden min-[1360px]:contents">
          <SimControls {...props} />
        </span>
        <span className="lg:hidden">
          <Relay relay={props.relay} lastEventAt={props.lastEventAt} topic={props.topic} now={now} compact />
        </span>
        <span className="font-mono text-[15px] font-medium tabular-nums lg:text-[17px]" title="Local time" data-testid="clock">
          {now ? clockTime(now) : "--:--:--"}
        </span>
        <span className="max-lg:hidden">{themeButton}</span>
        <div ref={sheetRef} className="relative min-[1360px]:hidden">
          <button
            type="button"
            onClick={() => setSheet((v) => !v)}
            aria-label="Simulation and display options"
            aria-expanded={sheet}
            className="press -mr-2 flex h-11 w-11 items-center justify-center rounded-full text-ink"
          >
            <MoreHorizontal className="h-5 w-5" aria-hidden />
          </button>
          {sheet && (
            <div className="sheet menu-in absolute right-0 top-12 z-[1200] w-[min(22rem,calc(100vw-2rem))] rounded-[16px] border border-line p-4 shadow-2xl">
              <SimSheet {...props} />
              <div className="flex items-center justify-between gap-2 border-t border-line pt-2.5 lg:hidden">
                <SoundButton sound={props.sound} soundWanted={props.soundWanted} onSound={props.onSound} />
                {themeButton}
              </div>
              <p className="mt-2.5 text-[11px] leading-snug text-mute">
                Crowd, heatmap and festival time are simulated. SOS alerts are real, from the phones.
              </p>
            </div>
          )}
        </div>
      </div>
    </header>
  );
}
