// ⚠️ FIȘIER COMUN — se modifică doar după ce vorbiți toți 3.
// Toate componentele folosesc aceste tipuri.

export type PersonStatus = "ok" | "sos" | "rescued";

export interface Person {
  id: string; // ex. "p-12"
  name: string;
  lat: number;
  lng: number;
  status: PersonStatus;
}

export type SosStatus = "active" | "resolved";

export interface SosRequest {
  id: string; // ex. "sos-1734000000000"
  personId: string;
  lat: number;
  lng: number;
  message: string;
  status: SosStatus;
  createdAt: number; // timestamp ms
  resolvedAt?: number;
}
