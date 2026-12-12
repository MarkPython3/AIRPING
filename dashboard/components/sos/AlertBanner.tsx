"use client";
import { describeEta, type ResponsePlan } from "@/lib/response";
import { categoryLabels, type SosIncident } from "@/lib/sos/types";
import type { AlertSpot } from "@/lib/useAlertSpots";

interface Props {
  incidents: SosIncident[]; // alerts nobody has acknowledged yet
  spots: Record<string, AlertSpot>;
  onShow: (id: string) => void;
  /** Medics' route for an alert, when it can be worked out. */
  planFor: (id: string) => ResponsePlan | undefined;
}

export default function AlertBanner({ incidents, spots, onShow, planFor }: Props) {
  const latest = incidents[0];
  if (!latest) return null;
  const plan = planFor(latest.id);
  return (
    <div role="alert" className="alert-in flex flex-wrap items-center gap-x-4 gap-y-1 bg-danger px-4 py-2 text-white">
      <span className="h-2.5 w-2.5 animate-ping rounded-full bg-white" aria-hidden />
      <span className="text-[15px] font-semibold">SOS · {latest.displayName}</span>
      <span className="text-[15px]">{spots[latest.id]?.label ?? "Locating…"}</span>
      <span className="text-[13px] opacity-80">
        {categoryLabels[latest.category]} · simulated position
        {plan && ` · medics ${describeEta(plan)}`}
        {incidents.length > 1 && ` · ${incidents.length - 1} more`}
      </span>
      <button
        type="button"
        onClick={() => onShow(latest.id)}
        className="press ml-auto h-9 rounded-full bg-white px-4 text-[13px] font-semibold text-danger"
      >
        Show
      </button>
    </div>
  );
}
