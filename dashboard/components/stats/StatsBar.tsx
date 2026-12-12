"use client";
// 👤 PERSOANA 3 — STATISTICI
//
// TODO (Persoana 3):
//  - mini-grafic cu SOS-uri pe minut
//  - animație la schimbarea numerelor
//  - mai multe KPI (zone afectate etc.)

import type { Person } from "@/lib/types";
import { isActive, type SosIncident } from "@/lib/sos/types";

interface Props {
  people: Person[];
  sosList: SosIncident[];
}

export default function StatsBar({ people, sosList }: Props) {
  const active = sosList.filter(isActive).length;
  const resolved = sosList.filter((s) => s.status === "RESOLVED");
  const avgMs =
    resolved.length > 0
      ? resolved.reduce((sum, s) => sum + ((s.resolvedAt ?? s.createdAt) - s.createdAt), 0) /
        resolved.length
      : 0;

  const stats = [
    { label: "Oameni monitorizați", value: people.length, color: "text-green-400" },
    { label: "SOS active", value: active, color: "text-red-400" },
    { label: "Rezolvate", value: resolved.length, color: "text-blue-400" },
    {
      label: "Timp mediu răspuns",
      value: resolved.length ? `${Math.round(avgMs / 1000)}s` : "—",
      color: "text-yellow-400",
    },
  ];

  return (
    <div className="grid grid-cols-2 gap-3 p-3 md:grid-cols-4">
      {stats.map((s) => (
        <div key={s.label} className="rounded-lg border border-white/10 bg-white/5 px-4 py-3">
          <div className="text-xs text-white/50">{s.label}</div>
          <div className={`text-2xl font-bold ${s.color}`}>{s.value}</div>
        </div>
      ))}
    </div>
  );
}
