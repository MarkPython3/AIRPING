"use client";
// The SOS takeover strip under the header. A new alert is loud (red, radar, the action right
// here); once help is on the way it calms down to a thin strip until it is resolved.
import { MapPin } from "lucide-react";
import { describeEta, type ResponsePlan } from "@/lib/response";
import { categoryLabels, formatElapsed, stageOf, type SosIncident } from "@/lib/sos/types";
import type { AlertSpot } from "@/lib/useAlertSpots";
import { useNow } from "@/lib/useNow";
import ActionButton from "./ActionButton";

interface Props {
  incidents: SosIncident[]; // open alerts, newest first
  spots: Record<string, AlertSpot>;
  onShow: (id: string) => void;
  /** Medics' route for an alert, when it can be worked out. */
  planFor: (id: string) => ResponsePlan | undefined;
  onAction: (item: SosIncident, action: string) => void;
  /** The alert whose incident card is open: its action lives there, so the banner skips it. */
  cardOpenId?: string | null;
  enabled: boolean;
  /** Id of the alert whose update is waiting for the relay's echo. */
  waitingId: string | null;
}

export default function AlertBanner({ incidents, spots, onShow, planFor, onAction, enabled, waitingId, cardOpenId }: Props) {
  const now = useNow();
  // The loud state wins: an alert nobody has acted on comes before one already being handled.
  const fresh = incidents.filter((item) => item.status === "BACKEND_RECEIVED");
  const latest = fresh[0] ?? incidents[0];
  if (!latest) return null;
  const others = incidents.length - 1;
  const plan = planFor(latest.id);
  const where = spots[latest.id]?.label ?? "Locating…";
  const elapsed = now ? formatElapsed((now - latest.createdAt) / 1000) : "0:00";

  // Both states are live regions, so the ticking timers are aria-hidden (not re-announced every second).
  if (latest.status !== "BACKEND_RECEIVED") {
    const stage = stageOf(latest);
    return (
      <div
        role="status"
        data-testid="alert-banner"
        data-tone="calm"
        className="banner-calm flex h-11 items-center gap-3 border-b border-line bg-paper pl-4 pr-2 text-[13px]"
      >
        <span className="h-5 w-[3px] shrink-0 rounded-full bg-danger" aria-hidden />
        <button type="button" onClick={() => onShow(latest.id)} className="press min-w-0 truncate text-left">
          <span className="font-semibold">{latest.displayName}</span>
          <span className="text-mute"> · </span>
          <span className={stage.tone === "signal" ? "text-signal" : "text-danger"}>{stage.label}</span>
          <span className="max-sm:hidden text-mute"> · {where}{spots[latest.id] ? " (simulated)" : ""}</span>
          {others > 0 && <span className="text-mute"> · {others} more open</span>}
        </button>
        <span className="ml-auto shrink-0 font-mono tabular-nums text-mute" aria-hidden>{elapsed}</span>
        {cardOpenId !== latest.id && (
          <ActionButton
            sos={latest}
            enabled={enabled}
            waiting={waitingId === latest.id}
            onAction={onAction}
            className="max-lg:hidden h-8 rounded-full px-3.5 text-[13px]"
          />
        )}
      </div>
    );
  }

  return (
    <div
      role="alert"
      data-testid="alert-banner"
      data-tone="loud"
      className="alert-in relative flex items-center gap-x-3 overflow-hidden bg-danger px-4 py-3 text-white sm:gap-x-4 lg:h-16 lg:py-0"
    >
      <span className="banner-radar relative flex h-9 w-9 shrink-0 items-center justify-center" aria-hidden>
        <span />
        <span />
        <b className="relative flex h-9 w-9 items-center justify-center rounded-full bg-white text-[10px] font-extrabold tracking-[0.06em] text-[#b3261e]">
          SOS
        </b>
      </span>
      <div className="min-w-0 flex-1">
        <p className="flex items-baseline gap-3">
          <span className="truncate text-[20px] font-semibold leading-tight tracking-tight">{latest.displayName}</span>
          <span className="font-mono text-[15px] tabular-nums opacity-90" aria-hidden>{elapsed}</span>
        </p>
        <p className="truncate text-[13px] opacity-90">
          {categoryLabels[latest.category]} · {where}
          {spots[latest.id] && <span className="opacity-75"> (simulated)</span>}
          {plan && <span className="max-sm:hidden"> · medics {describeEta(plan)}</span>}
          {others > 0 && ` · ${others} more open`}
        </p>
      </div>
      <div className="flex shrink-0 items-center gap-2">
        <button
          type="button"
          onClick={() => onShow(latest.id)}
          aria-label="Show on map"
          className="press inline-flex h-10 items-center gap-1.5 rounded-full px-2.5 text-[14px] font-medium text-white ring-1 ring-white/50 ring-inset sm:px-3.5"
        >
          <MapPin className="h-4 w-4" aria-hidden />
          <span className="max-sm:hidden">Show on map</span>
        </button>
        {/* One primary button on screen: with this alert's card open, the card holds it. */}
        {cardOpenId !== latest.id && (
          <ActionButton
            sos={latest}
            enabled={enabled}
            waiting={waitingId === latest.id}
            onAction={onAction}
            tone="white"
            className="max-lg:hidden h-10 rounded-full px-5 text-[15px]"
          />
        )}
      </div>
    </div>
  );
}
