"use client";
// 👤 PERSOANA 2 — DETALII SOS SELECTAT
//
// TODO (Persoana 2):
//  - "Trimite echipă" / asignare salvator
//  - istoric / notițe
//  - buton închidere

import type { SosRequest } from "@/lib/types";

interface Props {
  sos: SosRequest | null;
  onResolve: (id: string) => void;
}

export default function SosDetail({ sos, onResolve }: Props) {
  if (!sos) {
    return <div className="p-4 text-sm text-white/40">Selectează un SOS din listă.</div>;
  }
  return (
    <div className="space-y-2 p-4">
      <h3 className="text-lg font-semibold">{sos.message}</h3>
      <p className="text-sm text-white/60">Persoană: {sos.personId}</p>
      <p className="text-sm text-white/60">
        Locație: {sos.lat.toFixed(5)}, {sos.lng.toFixed(5)}
      </p>
      <p className="text-sm text-white/60">
        Primit la: {new Date(sos.createdAt).toLocaleTimeString("ro-RO")}
      </p>
      {sos.status === "active" ? (
        <button
          onClick={() => onResolve(sos.id)}
          className="mt-2 w-full rounded bg-green-600 px-4 py-2 font-medium hover:bg-green-500"
        >
          Marchează rezolvat
        </button>
      ) : (
        <p className="text-sm text-blue-400">✓ Rezolvat</p>
      )}
    </div>
  );
}
