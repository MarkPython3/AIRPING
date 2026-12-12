// Date fake pentru demo. Fără bază de date — totul e în memorie.
import type { Person, SosRequest } from "./types";

// Centrul hărții: București
export const CENTER: [number, number] = [44.4268, 26.1025];

// ─────────────────────────────────────────────
// 👤 Persoana 1 (Harta) — generarea și mișcarea oamenilor
// ─────────────────────────────────────────────
const NAMES = [
  "Andrei", "Maria", "Ion", "Elena", "Mihai", "Ioana", "Alex", "Ana",
  "Vlad", "Diana", "Radu", "Irina", "Paul", "Cristina", "Dan", "Raluca",
];

export function generatePeople(count = 50): Person[] {
  return Array.from({ length: count }, (_, i) => ({
    id: `p-${i + 1}`,
    name: `${NAMES[i % NAMES.length]} #${i + 1}`,
    lat: CENTER[0] + (Math.random() - 0.5) * 0.08,
    lng: CENTER[1] + (Math.random() - 0.5) * 0.12,
    status: "ok",
  }));
}

// Mișcă ușor fiecare om (cei cu SOS stau pe loc).
// TODO (Persoana 1): mișcare mai realistă (direcție constantă, pe străzi etc.)
export function movePeople(people: Person[]): Person[] {
  return people.map((p) =>
    p.status === "sos"
      ? p
      : {
          ...p,
          lat: p.lat + (Math.random() - 0.5) * 0.0008,
          lng: p.lng + (Math.random() - 0.5) * 0.0008,
        },
  );
}

// ─────────────────────────────────────────────
// 👤 Persoana 2 (SOS) — generarea SOS-urilor fake
// ─────────────────────────────────────────────
const MESSAGES = [
  "Am nevoie de ajutor!",
  "Sunt rănit",
  "Blocat în clădire",
  "Probleme medicale",
  "Nu găsesc ieșirea",
  "Inundație în zonă",
];

export function randomSos(person: Person): SosRequest {
  return {
    id: `sos-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
    personId: person.id,
    lat: person.lat,
    lng: person.lng,
    message: MESSAGES[Math.floor(Math.random() * MESSAGES.length)],
    status: "active",
    createdAt: Date.now(),
  };
}
