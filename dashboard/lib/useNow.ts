"use client";
import { useEffect, useState } from "react";

/** The current time, updated every `ms` (timers and clocks). 0 until the page is running in the
 *  browser, so the server render and the first client render agree. */
export function useNow(ms = 1000) {
  const [now, setNow] = useState(0);
  useEffect(() => {
    setNow(Date.now());
    const tick = setInterval(() => setNow(Date.now()), ms);
    return () => clearInterval(tick);
  }, [ms]);
  return now;
}

/** "00:53:59", in the organizer's local time. */
export const clockTime = (at: number) => new Date(at).toLocaleTimeString("en-GB", { hour12: false });
