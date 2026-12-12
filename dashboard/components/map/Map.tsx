"use client";
// 👤 PERSOANA 1 — HARTA
// Leaflet merge doar în browser, de aceea componenta e încărcată cu dynamic(..., { ssr: false }).
//
// TODO (Persoana 1):
//  - legendă (ok / SOS / salvat)
//  - clustering când sunt mulți oameni (react-leaflet-cluster)
//  - buton "centrează harta"
//  - alt stil de hartă / satelit

import "leaflet/dist/leaflet.css";
import { useEffect } from "react";
import { MapContainer, TileLayer, useMap } from "react-leaflet";
import type { Person } from "@/lib/types";
import type { SosIncident } from "@/lib/sos/types";
import { CENTER } from "@/lib/mock";
import PersonMarker from "./PersonMarker";

interface Props {
  people: Person[];
  selectedSos: SosIncident | null;
}

// Când se selectează un SOS, harta zboară la el.
function FlyToSelected({ sos }: { sos: SosIncident | null }) {
  const map = useMap();
  const location = sos?.location;
  useEffect(() => {
    if (location) map.flyTo([location.latitude, location.longitude], 16, { duration: 1 });
  }, [location, map]);
  return null;
}

export default function Map({ people, selectedSos }: Props) {
  return (
    <MapContainer center={CENTER} zoom={13} className="h-full w-full" zoomControl={false}>
      {/* Tile-uri dark gratuite de la CARTO (bazate pe OpenStreetMap), fără API key */}
      <TileLayer
        attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> &copy; <a href="https://carto.com/">CARTO</a>'
        url="https://{s}.basemaps.cartocdn.com/dark_all/{z}/{x}/{y}{r}.png"
      />
      {people.map((p) => (
        <PersonMarker key={p.id} person={p} highlighted={selectedSos?.participantId === p.id} />
      ))}
      <FlyToSelected sos={selectedSos} />
    </MapContainer>
  );
}
