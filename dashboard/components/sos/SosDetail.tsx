"use client";

import { X } from "lucide-react";
import { useEffect, useState } from "react";
import { describeEta, NEARBY_METERS, type ResponsePlan } from "@/lib/response";
import { categoryLabels, statusLabels, type SosIncident } from "@/lib/sos/types";
import type { AlertSpot } from "@/lib/useAlertSpots";

const controls = {
  ACKNOWLEDGE: "Acknowledge",
  IN_PROGRESS: "Send help",
  RESOLVED: "Mark resolved",
  CANCELLED: "Accept cancellation",
  DECLINE_CANCEL: "Decline cancellation",
} as const;

interface Props {
  sos: SosIncident;
  enabled: boolean;
  onAction: (item: SosIncident, action: string) => void;
  onClose: () => void;
  spot?: AlertSpot;
  plan?: ResponsePlan;
}

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="flex justify-between gap-3 border-t border-line py-1.5">
      <dt className="text-mute">{label}</dt>
      <dd className="min-w-0 break-words text-right">{children}</dd>
    </div>
  );
}

export default function SosDetail({ sos, enabled, onAction, onClose, spot, plan }: Props) {
  const [time, setTime] = useState(() => Date.now());
  useEffect(() => {
    const tick = setInterval(() => setTime(Date.now()), 1000);
    return () => clearInterval(tick);
  }, []);
  const elapsed = Math.max(0, Math.floor((time - sos.createdAt) / 1000));
  const actions: (keyof typeof controls)[] = [];
  const mesh = sos.id.startsWith("mesh-");
  // Mesh alerts (from the phones): two steps, and the phone is told about each one.
  if (mesh && sos.status === "BACKEND_RECEIVED") actions.push("IN_PROGRESS");
  if (mesh && sos.status === "IN_PROGRESS") actions.push("RESOLVED");
  if (!mesh && sos.status === "BACKEND_RECEIVED") actions.push("ACKNOWLEDGE");
  if (!mesh && sos.status === "OPERATOR_ACKNOWLEDGED") actions.push("IN_PROGRESS", "RESOLVED");
  if (!mesh && sos.status === "IN_PROGRESS") actions.push("RESOLVED");
  if (!mesh && sos.cancellationRequested) actions.push("CANCELLED", "DECLINE_CANCEL");

  return (
    <section aria-label="SOS alert details" className="max-h-[50vh] overflow-y-auto px-4 pb-4">
      <div className="flex items-center justify-between gap-2">
        <h3 className="min-w-0 break-words text-[17px] font-semibold tracking-tight">{sos.displayName}</h3>
        <button
          type="button"
          onClick={onClose}
          aria-label="Close details"
          className="press flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-mute"
        >
          <X className="h-5 w-5" aria-hidden />
        </button>
      </div>
      <p className="text-[15px] font-semibold">{spot?.label ?? "Locating…"}</p>
      <p className="mb-2 text-[11px] text-mute">Simulated position: the phone sends no location</p>
      <dl className="text-[13px]">
        {plan && (
          <>
            <Row label="Medics from First Aid">
              <span className="font-mono tabular-nums">{describeEta(plan)}</span>
            </Row>
            <Row label={`People within ${NEARBY_METERS} m`}>
              <span className="font-mono tabular-nums">{Math.round(plan.nearby)}</span>
            </Row>
          </>
        )}
        <Row label="Status">
          {mesh && sos.status === "CANCELLED" ? "Stopped by the person" : statusLabels[sos.status]}
        </Row>
        <Row label="Category">{categoryLabels[sos.category]}</Row>
        <Row label="Elapsed">
          <span className="font-mono tabular-nums">
            {Math.floor(elapsed / 60)}:{String(elapsed % 60).padStart(2, "0")}
          </span>
        </Row>
        <Row label="Received">
          <span className="font-mono tabular-nums">{new Date(sos.receivedAt).toLocaleTimeString("en-GB")}</span>
        </Row>
        {sos.battery !== undefined && <Row label="Phone battery">{sos.battery}%</Row>}
        <Row label="Participant">
          <span className="font-mono text-[11px]">{sos.participantId.slice(0, 8)}</span>
        </Row>
      </dl>
      {mesh && sos.status !== "CANCELLED" && sos.status !== "RESOLVED" && (
        <p className="mt-3 text-[12px] text-mute">
          {sos.status === "IN_PROGRESS"
            ? "The phone was told help is on the way."
            : "Sending help tells the phone, through Festival HQ and the Bluetooth mesh."}
        </p>
      )}
      <div className="mt-3 grid gap-2">
        {actions.map((action, i) => (
          <button
            type="button"
            key={action}
            disabled={!enabled}
            onClick={() => onAction(sos, action)}
            className={`press h-11 rounded-xl text-[15px] font-semibold disabled:opacity-40 ${
              i === 0 ? "bg-danger text-white" : "bg-fill"
            }`}
          >
            {controls[action]}
          </button>
        ))}
      </div>
    </section>
  );
}
