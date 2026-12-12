"use client";
// ⚠️ FIȘIER COMUN — starea dashboard-ului (oameni + SOS + selecție).
// Rulează simularea: la fiecare TICK_MS oamenii se mișcă și uneori apare un SOS nou.

import { useCallback, useEffect, useRef, useState } from "react";
import type { Person, SosRequest } from "./types";
import { generatePeople, movePeople, randomSos } from "./mock";

const TICK_MS = 2000;
const SOS_CHANCE = 0.25; // șansa de SOS nou la fiecare tick

export function useDashboardData() {
  const [people, setPeople] = useState<Person[]>([]);
  const [sosList, setSosList] = useState<SosRequest[]>([]);
  const [selectedSosId, setSelectedSosId] = useState<string | null>(null);

  // Ref-uri cu valorile curente, ca să le citim din interval fără să-l recreăm.
  const peopleRef = useRef(people);
  peopleRef.current = people;
  const sosRef = useRef(sosList);
  sosRef.current = sosList;

  // Generăm oamenii doar în browser (Math.random diferă între server și client).
  useEffect(() => {
    setPeople(generatePeople());
  }, []);

  // Simularea
  useEffect(() => {
    const timer = setInterval(() => {
      let next = movePeople(peopleRef.current);

      if (Math.random() < SOS_CHANCE) {
        const candidates = next.filter((p) => p.status === "ok");
        if (candidates.length > 0) {
          const person = candidates[Math.floor(Math.random() * candidates.length)];
          next = next.map((p) => (p.id === person.id ? { ...p, status: "sos" } : p));
          setSosList((list) => [randomSos(person), ...list]);
        }
      }
      setPeople(next);
    }, TICK_MS);
    return () => clearInterval(timer);
  }, []);

  // SOS-uri venite prin POST /api/sos (de la telefon) — polling simplu.
  useEffect(() => {
    const timer = setInterval(async () => {
      try {
        const res = await fetch("/api/sos");
        const remote: SosRequest[] = await res.json();
        setSosList((list) => {
          const known = new Set(list.map((s) => s.id));
          const fresh = remote.filter((s) => !known.has(s.id));
          return fresh.length ? [...fresh, ...list] : list;
        });
      } catch {
        // ignorăm erorile de rețea
      }
    }, 3000);
    return () => clearInterval(timer);
  }, []);

  const resolveSos = useCallback((sosId: string) => {
    const sos = sosRef.current.find((s) => s.id === sosId);
    if (!sos) return;
    setSosList((list) =>
      list.map((s) => (s.id === sosId ? { ...s, status: "resolved", resolvedAt: Date.now() } : s)),
    );
    setPeople((prev) =>
      prev.map((p) => (p.id === sos.personId ? { ...p, status: "rescued" } : p)),
    );
  }, []);

  const selectedSos = sosList.find((s) => s.id === selectedSosId) ?? null;

  return { people, sosList, selectedSos, setSelectedSosId, resolveSos };
}
