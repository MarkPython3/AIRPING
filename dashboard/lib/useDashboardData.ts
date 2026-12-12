"use client";

import { useEffect, useState } from "react";
import type { Person } from "./types";
import { generatePeople, movePeople } from "./mock";

export function useDashboardData() {
  const [people, setPeople] = useState<Person[]>([]);

  useEffect(() => {
    setPeople(generatePeople());
    const timer = setInterval(() => setPeople(movePeople), 2000);
    return () => clearInterval(timer);
  }, []);

  return { people };
}
