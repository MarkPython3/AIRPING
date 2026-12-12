// 👤 PERSOANA 3 — HEADER

import { Moon, Pause, Play, Sun } from "lucide-react";
import type { Theme } from "@/lib/useTheme";
import { SPEEDS, type SimSpeed } from "@/lib/useFestivalSimulation";
import SimulatedBadge from "./SimulatedBadge";

interface Props {
  clock: string;
  onSite: number;
  running: boolean;
  speed: SimSpeed;
  showHeat: boolean;
  showPeople: boolean;
  theme: Theme;
  onToggle: () => void;
  onSpeed: (speed: SimSpeed) => void;
  onHeat: () => void;
  onPeople: () => void;
  onTheme: () => void;
}

function Segment(props: { on: boolean; onClick: () => void; title: string; children: React.ReactNode }) {
  return (
    <button
      type="button"
      aria-pressed={props.on}
      onClick={props.onClick}
      title={props.title}
      className={`press h-10 min-w-11 rounded-[10px] px-3 text-[13px] font-medium ${props.on ? "bg-ink text-paper" : "text-mute"}`}
    >
      {props.children}
    </button>
  );
}

export default function Header(props: Props) {
  return (
    <header className="flex flex-wrap items-center gap-x-4 gap-y-2 border-b border-line px-4 py-2">
      <div className="flex items-baseline gap-3">
        <h1 className="text-[17px] font-semibold tracking-tight">AirPing</h1>
        <span className="text-[13px] text-mute">Beach, Please! · Costinești</span>
      </div>
      <SimulatedBadge />
      <div className="ml-auto flex flex-wrap items-center gap-4">
        <span className="text-[13px] text-mute">
          <span className="font-mono text-[15px] font-semibold tabular-nums text-ink">
            {props.onSite.toLocaleString("en-US")}
          </span>{" "}
          on site
        </span>
        <span className="font-mono text-[22px] font-semibold tabular-nums">{props.clock}</span>
        <div className="flex gap-0.5 rounded-xl bg-fill p-0.5" role="group" aria-label="Map layers">
          <Segment on={props.showHeat} onClick={props.onHeat} title="Heatmap (H)">Heatmap</Segment>
          <Segment on={props.showPeople} onClick={props.onPeople} title="People (P)">People</Segment>
        </div>
        <div className="flex gap-0.5 rounded-xl bg-fill p-0.5" role="group" aria-label="Simulation">
          <button
            type="button"
            onClick={props.onToggle}
            aria-label={props.running ? "Pause simulation" : "Resume simulation"}
            title={`${props.running ? "Pause" : "Resume"} (Space)`}
            className="press flex h-10 w-11 items-center justify-center rounded-[10px]"
          >
            {props.running ? <Pause className="h-4 w-4" aria-hidden /> : <Play className="h-4 w-4" aria-hidden />}
          </button>
          {SPEEDS.map((s) => (
            <Segment key={s} on={props.speed === s} onClick={() => props.onSpeed(s)} title={`${s}x speed (${s})`}>
              {s}x
            </Segment>
          ))}
        </div>
        <button
          type="button"
          onClick={props.onTheme}
          aria-label={props.theme === "dark" ? "Switch to light mode" : "Switch to dark mode"}
          title="Light or dark (T)"
          className="press flex h-11 w-11 items-center justify-center rounded-xl bg-fill"
        >
          {props.theme === "dark" ? <Sun className="h-4 w-4" aria-hidden /> : <Moon className="h-4 w-4" aria-hidden />}
        </button>
      </div>
    </header>
  );
}
