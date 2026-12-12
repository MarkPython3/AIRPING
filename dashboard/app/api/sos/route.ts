// 👤 PERSOANA 2 — API pentru SOS-uri (aici trimite telefonul).
// Stocare în memorie: fără bază de date. Pe Vercel datele se pot pierde la restart — OK pentru demo.
//
//   POST /api/sos  { "personId": "p-1", "lat": 44.43, "lng": 26.1, "message": "Ajutor" }
//   GET  /api/sos  → lista SOS-urilor primite
//
// TODO (Persoana 2): validare mai bună, DELETE / PATCH pentru rezolvare

import { NextResponse } from "next/server";
import type { SosRequest } from "@/lib/types";

const sosStore: SosRequest[] = [];

export async function GET() {
  return NextResponse.json(sosStore);
}

export async function POST(req: Request) {
  const body = await req.json().catch(() => null);
  if (!body || typeof body.lat !== "number" || typeof body.lng !== "number") {
    return NextResponse.json({ error: "lat și lng (numere) sunt obligatorii" }, { status: 400 });
  }

  const sos: SosRequest = {
    id: `sos-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
    personId: String(body.personId ?? "telefon"),
    lat: body.lat,
    lng: body.lng,
    message: String(body.message ?? "SOS"),
    status: "active",
    createdAt: Date.now(),
  };
  sosStore.unshift(sos);
  return NextResponse.json(sos, { status: 201 });
}
