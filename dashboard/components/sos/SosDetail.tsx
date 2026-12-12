"use client";

import { useEffect, useState } from "react";
import { categoryLabels, statusLabels, type SosIncident } from "@/lib/sos/types";

const controls = {
  ACKNOWLEDGE: "Confirmă primirea",
  IN_PROGRESS: "Marchează intervenția în curs",
  RESOLVED: "Marchează rezolvată",
  CANCELLED: "Acceptă anularea",
  DECLINE_CANCEL: "Respinge anularea",
} as const;

interface Props {
  sos: SosIncident;
  enabled: boolean;
  onAction: (item: SosIncident, action: string) => void;
  onClose: () => void;
}

export default function SosDetail({ sos, enabled, onAction, onClose }: Props) {
  const [time, setTime] = useState(() => Date.now());
  useEffect(() => {
    const tick = setInterval(() => setTime(Date.now()), 1000);
    return () => clearInterval(tick);
  }, []);
  const elapsed = Math.max(0, Math.floor((time - sos.createdAt) / 1000));
  const actions: (keyof typeof controls)[] = [];
  if (sos.status === "BACKEND_RECEIVED") actions.push("ACKNOWLEDGE");
  if (sos.status === "OPERATOR_ACKNOWLEDGED") actions.push("IN_PROGRESS", "RESOLVED");
  if (sos.status === "IN_PROGRESS") actions.push("RESOLVED");
  if (sos.cancellationRequested) actions.push("CANCELLED", "DECLINE_CANCEL");

  return (
    <section aria-label="Detaliile cererii SOS" className="max-h-[45vh] space-y-3 overflow-y-auto p-4">
      <div className="flex items-start justify-between gap-2">
        <h3 className="min-w-0 break-words text-lg font-semibold">{sos.displayName}</h3>
        <button type="button" onClick={onClose} className="rounded border border-white/25 px-2 py-1 text-sm">Închide</button>
      </div>
      <dl className="grid gap-1 text-sm text-white/80">
        <div><dt className="inline font-medium">Identificator participant </dt><dd className="break-all">{sos.participantId}</dd></div>
        <div><dt className="inline font-medium">Categorie </dt><dd className="inline">{categoryLabels[sos.category]}</dd></div>
        <div><dt className="inline font-medium">Stare </dt><dd className="inline">{statusLabels[sos.status]}</dd></div>
        <div><dt className="inline font-medium">Creată </dt><dd className="inline">{new Date(sos.createdAt).toLocaleString("ro-RO")}</dd></div>
        <div><dt className="inline font-medium">Primită de server </dt><dd className="inline">{new Date(sos.receivedAt).toLocaleString("ro-RO")}</dd></div>
        <div><dt className="inline font-medium">Timp scurs </dt><dd className="inline">{Math.floor(elapsed / 60)} min {elapsed % 60} s</dd></div>
        {sos.battery !== undefined && (
          <div><dt className="inline font-medium">Baterie raportată </dt><dd className="inline">{sos.battery}%</dd></div>
        )}
        <div><dt className="inline font-medium">Locație </dt><dd className="inline">{sos.location?.festivalZone ?? "Indisponibilă"}</dd></div>
      </dl>
      {actions.map((action) => (
        <button type="button" key={action} disabled={!enabled} onClick={() => onAction(sos, action)}
          className="w-full rounded border border-red-400/40 bg-red-950 px-3 py-2 text-sm hover:bg-red-900 disabled:opacity-50">
          {controls[action]}
        </button>
      ))}
    </section>
  );
}
