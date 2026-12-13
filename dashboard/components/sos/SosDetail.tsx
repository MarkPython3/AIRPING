"use client";
// The incident card: the same four steps the phone in the person's hand shows, a running
// timer, the medics' plan, and one primary action at a time (Send help → Mark resolved).

import { X } from "lucide-react";
import { describeEta, NEARBY_METERS, type ResponsePlan } from "@/lib/response";
import {
  categoryLabels, formatElapsed, isActive, progressOf, responseSeconds, type SosIncident,
} from "@/lib/sos/types";
import type { AlertSpot } from "@/lib/useAlertSpots";
import { clockTime, useNow } from "@/lib/useNow";
import ActionButton from "./ActionButton";
import { actionLabels, isMesh, primaryAction, secondaryActions } from "./actions";

interface Props {
  sos: SosIncident;
  enabled: boolean;
  /** This alert's update was sent; waiting for the relay to echo it. */
  waiting?: boolean;
  onAction: (item: SosIncident, action: string) => void;
  onClose: () => void;
  spot?: AlertSpot;
  plan?: ResponsePlan;
}

function Fact({ label, children, wide }: { label: string; children: React.ReactNode; wide?: boolean }) {
  return (
    <div className={`min-w-0 bg-paper px-3 py-2.5 ${wide ? "col-span-2" : ""}`}>
      <dt className="text-[11px] text-mute">{label}</dt>
      <dd className="mt-0.5 break-words text-[14px] leading-snug">{children}</dd>
    </div>
  );
}

/** Elapsed time of an alert: running while it is open, frozen once it closed. */
export function elapsedOf(sos: SosIncident, now: number) {
  const end = sos.resolvedAt ?? sos.stoppedAt ?? (isActive(sos) ? now : sos.createdAt);
  return Math.max(0, Math.floor((end - sos.createdAt) / 1000));
}

export default function SosDetail({ sos, enabled, waiting = false, onAction, onClose, spot, plan }: Props) {
  const now = useNow();
  const active = isActive(sos);
  const { step, stopped, steps } = progressOf(sos);
  const elapsed = now ? elapsedOf(sos, now) : 0;
  const mesh = isMesh(sos);
  const action = primaryAction(sos);
  const more = secondaryActions(sos);
  const firstName = sos.displayName.split(/\s+/)[0] || "the person";
  const responded = responseSeconds(sos);
  // Shown rows: every step, or up to where the person stopped it.
  const shown = stopped ? steps.slice(0, step + 1) : steps;
  const rows = shown.length + (stopped ? 1 : 0);

  return (
    <section
      aria-label={`SOS from ${sos.displayName}`}
      data-testid="incident-card"
      data-status={sos.status}
      className="incident-in flex min-h-0 flex-col"
    >
      <div className="min-h-0 flex-1 overflow-y-auto px-5 pb-4 pt-3">
        <div className="flex items-center justify-between">
          <span
            className={`inline-flex h-6 items-center gap-1.5 rounded-full px-2.5 text-[11px] font-bold tracking-[0.08em] ${
              active ? "bg-danger text-white" : "bg-fill text-mute"
            }`}
          >
            <span className={`relative h-1.5 w-1.5 rounded-full ${active ? "bg-white" : "bg-mute"}`} aria-hidden>
              {sos.status === "BACKEND_RECEIVED" && <span className="ping-dot absolute inset-0 rounded-full bg-white" />}
            </span>
            {active ? "SOS" : sos.status === "RESOLVED" ? "RESOLVED" : "STOPPED"}
          </span>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close incident"
            title="Close (Esc)"
            className="press -mr-2.5 flex h-11 w-11 items-center justify-center rounded-full text-mute"
          >
            <X className="h-5 w-5" aria-hidden />
          </button>
        </div>

        <div className="mt-1 flex items-baseline justify-between gap-3">
          <h2 className="min-w-0 break-words text-[28px] font-semibold leading-[1.1] tracking-[-0.02em]">
            {sos.displayName}
          </h2>
          <span
            className={`shrink-0 font-mono text-[28px] font-medium leading-none tabular-nums tracking-tight ${
              active ? "text-ink" : "text-mute"
            }`}
            aria-label={`${active ? "Open for" : "Took"} ${formatElapsed(elapsed)}`}
            data-testid="elapsed"
          >
            {formatElapsed(elapsed)}
          </span>
        </div>
        <p className="mt-1.5 text-[13px] text-mute">
          {categoryLabels[sos.category]}
          {sos.battery !== undefined && <> · battery {sos.battery}%</>}
          {" · "}
          <span className="font-mono text-[12px]">{sos.participantId.slice(0, 8)}</span>
        </p>

        {/* The phone's four steps */}
        <ol className="stepper relative mt-5" aria-label="Progress, as on the phone" style={{ "--rows": rows } as React.CSSProperties}>
          <span className="stepper-track" aria-hidden />
          <span
            className="stepper-fill"
            aria-hidden
            style={{ transform: `scaleY(${rows > 1 ? Math.min(step, rows - 1) / (rows - 1) : 0})` }}
          />
          {shown.map((item, index) => {
            const previous = index > 0 ? shown[index - 1].at : null;
            const delta = item.at !== null && previous !== null ? Math.max(0, Math.round((item.at - previous) / 1000)) : null;
            return (
              <li
                key={item.label}
                data-done={item.done || undefined}
                className="relative flex h-10 items-center gap-3.5"
              >
                <span
                  className={`step-dot relative z-10 h-2.5 w-2.5 shrink-0 rounded-full ${
                    item.done ? "bg-signal" : "border border-mute/50 bg-paper"
                  }`}
                  aria-hidden
                >
                  {item.next && active && <span className="step-ring absolute -inset-[5px] rounded-full border border-signal/60" />}
                </span>
                <span className={`min-w-0 flex-1 text-[15px] ${item.done ? "text-ink" : "text-mute/70"}`}>
                  {item.label}
                  {item.next && active && sos.status === "BACKEND_RECEIVED" && (
                    <span className="ml-2 text-[12px] text-mute">waiting for you</span>
                  )}
                </span>
                {item.at !== null && (
                  <span className="shrink-0 text-right font-mono text-[12px] tabular-nums text-mute">
                    {delta !== null && delta > 0 && <span className="mr-2 opacity-60">+{formatElapsed(delta)}</span>}
                    {clockTime(item.at)}
                  </span>
                )}
              </li>
            );
          })}
          {stopped && (
            <li className="relative flex h-10 items-center gap-3.5">
              <span className="relative z-10 flex h-2.5 w-2.5 shrink-0 items-center justify-center rounded-full bg-mute" aria-hidden />
              <span className="min-w-0 flex-1 text-[15px] text-mute">
                {mesh ? `Stopped by ${firstName}` : "Cancelled"}
              </span>
              {sos.stoppedAt && (
                <span className="shrink-0 font-mono text-[12px] tabular-nums text-mute">{clockTime(sos.stoppedAt)}</span>
              )}
            </li>
          )}
        </ol>

        <dl className="mt-5 grid grid-cols-2 gap-px overflow-hidden rounded-[14px] border border-line bg-line">
          <Fact label="Location · simulated" wide>
            {spot?.label ?? "Locating…"}
          </Fact>
          {plan && active ? (
            <>
              <Fact label="Medics from First Aid">
                <span className="font-mono text-[13px] tabular-nums">{describeEta(plan)}</span>
              </Fact>
              <Fact label={`People within ${NEARBY_METERS} m`}>
                <span className="font-mono text-[13px] tabular-nums">{Math.round(plan.nearby)}</span>
              </Fact>
            </>
          ) : (
            <>
              <Fact label="Help sent after">
                <span className="font-mono text-[13px] tabular-nums">{responded !== null ? formatElapsed(responded) : "—"}</span>
              </Fact>
              <Fact label="Open for">
                <span className="font-mono text-[13px] tabular-nums">{formatElapsed(elapsed)}</span>
              </Fact>
            </>
          )}
        </dl>
        <p className="mt-2 text-[11px] leading-snug text-mute">
          Phones send no location. The spot and crowd numbers come from the simulation.
        </p>
      </div>

      {/* One action at a time. Below lg the same button lives in a bar fixed to the bottom of the screen. */}
      <div className="hidden border-t border-line px-5 pb-4 pt-3 lg:block">
        {action ? (
          <ActionButton
            sos={sos}
            enabled={enabled}
            waiting={waiting}
            onAction={onAction}
            className="h-[52px] w-full rounded-[14px] text-[16px]"
          />
        ) : (
          <button
            type="button"
            onClick={onClose}
            className="press h-[52px] w-full rounded-[14px] bg-fill text-[16px] font-semibold"
          >
            Done
          </button>
        )}
        {more.length > 0 && (
          <div className="mt-2 flex gap-2">
            {more.map((item) => (
              <button
                type="button"
                key={item}
                disabled={!enabled}
                onClick={() => onAction(sos, item)}
                className="press h-10 flex-1 rounded-xl bg-fill text-[13px] font-medium disabled:opacity-40"
              >
                {actionLabels[item]}
              </button>
            ))}
          </div>
        )}
        <p className="mt-2.5 text-[12px] leading-snug text-mute">
          {relayNote(sos, firstName)}
        </p>
      </div>
    </section>
  );
}

/** Honest microcopy under the action: what pressing it does, or what happened. */
export function relayNote(sos: SosIncident, firstName: string) {
  if (!isMesh(sos)) return "Updates the local SOS server.";
  if (sos.status === "BACKEND_RECEIVED") return `Festival HQ relays it to ${firstName}'s phone over the mesh, within seconds.`;
  if (sos.status === "IN_PROGRESS") return `Festival HQ relays “Help on the way” to ${firstName}'s phone. Resolve once they are safe.`;
  if (sos.status === "RESOLVED") return `Closed. Festival HQ relays “Resolved” to ${firstName}'s phone.`;
  return `${firstName} stopped the SOS from their phone.`;
}
