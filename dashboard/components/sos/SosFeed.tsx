"use client";

import { useState } from "react";
import { categoryLabels, isActive, statusLabels, type SosIncident } from "@/lib/sos/types";
import { useSos } from "./useSos";

interface Props {
  sos: ReturnType<typeof useSos>;
  selectedId: string | null;
  onSelect: (id: string) => void;
}

export default function SosFeed({ sos, selectedId, onSelect }: Props) {
  const [password, setPassword] = useState("");
  const { active, pending, resolved } = sos.counts;

  return (
    <section aria-labelledby="sos-title" className="flex h-full flex-col">
      <div className="border-b border-white/10 bg-red-950/25 p-4">
        <h2 id="sos-title" className="text-lg font-semibold text-red-300">Alerte de urgență</h2>
        <p role="status" className="mt-1 text-sm text-red-200">
          {sos.connection === "live" ? sos.notice || "Actualizări în timp real" :
            sos.connection === "offline" ? "Legătura cu serverul s-a întrerupt. Se reconectează…" :
            sos.connection === "locked" ? "Acces pentru organizatori" : "Se conectează…"}
        </p>
        {sos.connection !== "locked" && (
          <>
            <p className="mt-2 text-sm text-white/80">
              {active} active · {pending} în așteptare · {resolved} rezolvate
            </p>
            <div className="mt-2 flex gap-3 text-sm">
              <button type="button" className="rounded px-2 py-2 underline" aria-pressed={sos.sound}
                onClick={sos.toggleSound}>Sunet {sos.sound ? "activat" : "oprit"}</button>
              {sos.connection === "live" && (
                <button type="button" className="rounded px-2 py-2 underline" disabled={sos.busy}
                  onClick={() => sos.session()}>Deconectare</button>
              )}
            </div>
          </>
        )}
        {sos.error && <p role="alert" className="mt-2 text-sm text-red-200">{sos.error}</p>}
      </div>
      {sos.connection === "locked" ? (
        <form className="space-y-3 p-4" onSubmit={(event) => {
          event.preventDefault();
          void sos.session(password);
          setPassword("");
        }}>
          <label className="block text-sm" htmlFor="sos-password">Cheia organizatorului</label>
          <input id="sos-password" className="w-full rounded border border-white/30 bg-black px-3 py-2"
            value={password} onChange={(event) => setPassword(event.target.value)} type="password"
            autoComplete="current-password" required />
          <button className="rounded bg-red-800 px-4 py-2 disabled:opacity-50" disabled={sos.busy}>Autentificare</button>
        </form>
      ) : (
        <ul className="min-h-24 flex-1 overflow-y-auto">
          {sos.incidents.length === 0 && sos.connection === "live" && (
            <li className="px-4 py-6 text-sm text-white/65">Nicio cerere SOS.</li>
          )}
          {sos.incidents.map((item) => (
            <li key={item.id}>
              <button type="button" aria-pressed={selectedId === item.id} onClick={() => onSelect(item.id)}
                className={`w-full border-b border-white/10 px-4 py-3 text-left hover:bg-white/10 ${selectedId === item.id ? "bg-white/10" : ""}`}>
                <span className="block break-words font-semibold">{item.displayName}</span>
                <span className={`block text-sm ${isActive(item) ? "text-red-300" : "text-white/70"}`}>
                  {categoryLabels[item.category]} · {statusLabels[item.status]}
                </span>
                {item.cancellationRequested && <span className="text-sm text-yellow-200">Anulare solicitată</span>}
              </button>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
