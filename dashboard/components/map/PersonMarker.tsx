"use client";
// 👤 PERSOANA 1 — MARKER PENTRU UN OM
//
// TODO (Persoana 1):
//  - SOS să pulseze (L.divIcon cu animație CSS în loc de CircleMarker)
//  - iconițe diferite (om, ambulanță etc.)
//  - popup mai bogat (vârstă, baterie telefon, ultima actualizare)

import { CircleMarker, Popup } from "react-leaflet";
import type { Person, PersonStatus } from "@/lib/types";

const COLORS: Record<PersonStatus, string> = {
  ok: "#22c55e", // verde
  sos: "#ef4444", // roșu
  rescued: "#3b82f6", // albastru
};

interface Props {
  person: Person;
  highlighted?: boolean;
}

export default function PersonMarker({ person, highlighted }: Props) {
  const color = COLORS[person.status];
  return (
    <CircleMarker
      center={[person.lat, person.lng]}
      radius={highlighted ? 12 : person.status === "sos" ? 8 : 5}
      pathOptions={{ color, fillColor: color, fillOpacity: 0.8, weight: highlighted ? 3 : 1 }}
    >
      <Popup>
        <strong>{person.name}</strong>
        <br />
        Status: {person.status}
      </Popup>
    </CircleMarker>
  );
}
