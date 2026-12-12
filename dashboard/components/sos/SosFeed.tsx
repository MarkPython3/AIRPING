"use client";
// 👤 PERSOANA 2 — LISTA DE SOS-URI
//
// TODO (Persoana 2):
//  - filtre: toate / active / rezolvate
//  - sunet + flash când apare un SOS nou
//  - prioritate (culori diferite după tipul mesajului)
//  - "acum 2 min" în loc de oră

import type { SosRequest } from "@/lib/types";

interface Props {
  sosList: SosRequest[];
  selectedId: string | null;
  onSelect: (id: string) => void;
}

export default function SosFeed({ sosList, selectedId, onSelect }: Props) {
  return (
    <div className="flex h-full flex-col">
      <h2 className="border-b border-white/10 px-4 py-3 text-sm font-semibold uppercase tracking-wide text-white/60">
        SOS ({sosList.filter((s) => s.status === "active").length} active)
      </h2>
      <ul className="flex-1 overflow-y-auto">
        {sosList.length === 0 && (
          <li className="px-4 py-6 text-sm text-white/40">Niciun SOS încă…</li>
        )}
        {sosList.map((sos) => (
          <li key={sos.id}>
            <button
              onClick={() => onSelect(sos.id)}
              className={`w-full border-b border-white/5 px-4 py-3 text-left transition hover:bg-white/5 ${
                selectedId === sos.id ? "bg-white/10" : ""
              }`}
            >
              <div className="flex items-center justify-between">
                <span className="font-medium">{sos.message}</span>
                <span
                  className={`rounded px-2 py-0.5 text-xs ${
                    sos.status === "active" ? "bg-red-500/20 text-red-400" : "bg-blue-500/20 text-blue-400"
                  }`}
                >
                  {sos.status === "active" ? "ACTIV" : "REZOLVAT"}
                </span>
              </div>
              <div className="mt-1 text-xs text-white/40">
                {sos.personId} · {new Date(sos.createdAt).toLocaleTimeString("ro-RO")}
              </div>
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}
