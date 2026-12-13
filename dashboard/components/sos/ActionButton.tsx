"use client";
// The single next action for an alert (Send help → Mark resolved). Used by the incident card,
// the SOS banner and the phone's bottom bar, so all three stay in step.
import { Check, HeartPulse } from "lucide-react";
import type { SosIncident } from "@/lib/sos/types";
import { actionLabels, primaryAction } from "./actions";

interface Props {
  sos: SosIncident;
  /** Live and not already sending. */
  enabled: boolean;
  /** This alert's update was sent and the relay has not echoed it yet. */
  waiting: boolean;
  onAction: (item: SosIncident, action: string) => void;
  /** ink: the card and phone bar. white: on the red banner. */
  tone?: "ink" | "white";
  className?: string;
}

export function Spinner() {
  return <span className="spinner h-4 w-4 shrink-0 rounded-full border-2 border-current border-r-transparent" aria-hidden />;
}

export default function ActionButton({ sos, enabled, waiting, onAction, tone = "ink", className = "" }: Props) {
  const action = primaryAction(sos);
  if (!action) return null;
  const Icon = action === "RESOLVED" ? Check : HeartPulse;
  return (
    <button
      type="button"
      data-action={action}
      disabled={!enabled || waiting}
      onClick={() => onAction(sos, action)}
      className={`press inline-flex items-center justify-center gap-2 font-semibold tracking-tight disabled:cursor-default ${
        tone === "white" ? "bg-white text-[#b3261e]" : "bg-ink text-paper"
      } ${waiting ? "" : "disabled:opacity-40"} ${className}`}
    >
      {waiting ? (
        <>
          <Spinner />
          <span>Sending to Festival HQ…</span>
        </>
      ) : (
        <>
          <Icon className="h-[18px] w-[18px]" strokeWidth={2.4} aria-hidden />
          <span>{actionLabels[action]}</span>
        </>
      )}
    </button>
  );
}
