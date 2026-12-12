"use client";

import { useEffect, useRef, useState } from "react";
import type { SosDashboardSnapshot, SosIncident } from "@/lib/sos/types";

export function useSos() {
  const [incidents, setIncidents] = useState<SosIncident[]>([]);
  const [counts, setCounts] = useState({ active: 0, pending: 0, resolved: 0 });
  const [connection, setConnection] = useState<"connecting" | "live" | "offline">("connecting");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const [sound, setSound] = useState(false);
  /** The newest alert that arrived while the dashboard was open (not those already there on load). */
  const [arrival, setArrival] = useState<{ id: string; count: number } | null>(null);
  const audio = useRef<AudioContext | null>(null);
  const known = useRef<Set<string> | null>(null);

  useEffect(() => {
    const abort = new AbortController();
    let stream: EventSource | undefined;
    let retry: ReturnType<typeof setTimeout>;
    let probing = false;

    function update({ incidents: list, counts }: SosDashboardSnapshot) {
      setCounts(counts);
      const current = new Set(list.map((item) => item.id));
      const fresh = known.current ? list.filter((item) => !known.current!.has(item.id)) : [];
      known.current = current;
      if (fresh.length) {
        setNotice(fresh.length === 1 ? "New SOS alert" : `${fresh.length} new SOS alerts`);
        const newest = fresh.reduce((a, b) => (b.createdAt > a.createdAt ? b : a));
        setArrival((prior) => ({ id: newest.id, count: (prior?.count ?? 0) + 1 }));
        const ctx = audio.current;
        if (ctx?.state === "running") {
          const tone = ctx.createOscillator();
          const volume = ctx.createGain();
          tone.frequency.value = 660;
          volume.gain.setValueAtTime(0.13, ctx.currentTime);
          volume.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.45);
          tone.connect(volume).connect(ctx.destination);
          tone.start();
          tone.stop(ctx.currentTime + 0.45);
          tone.onended = () => { tone.disconnect(); volume.disconnect(); };
        }
      }
      setIncidents((prior) => {
        const previous = new Map(prior.map((incident) => [incident.id, incident]));
        return list.map((incident) => {
          const saved = previous.get(incident.id);
          return saved && saved.revision > incident.revision ? saved : incident;
        });
      });
    }

    async function connect() {
      if (probing || abort.signal.aborted) return;
      probing = true;
      try {
        const response = await fetch("/api/sos", { cache: "no-store", signal: abort.signal });
        if (abort.signal.aborted) return;
        if (!response.ok) throw new Error();
        const list: SosDashboardSnapshot = await response.json();
        if (abort.signal.aborted) return;
        update(list);
        stream = new EventSource("/api/sos/stream");
        stream.onmessage = (event) => {
          if (abort.signal.aborted) return;
          update(JSON.parse(event.data));
          setConnection("live");
        };
        stream.onerror = () => {
          stream?.close();
          if (abort.signal.aborted) return;
          setConnection("offline");
          retry = setTimeout(connect, 2000);
        };
      } catch {
        if (abort.signal.aborted) return;
        setConnection("offline");
        retry = setTimeout(connect, 3000);
      } finally {
        probing = false;
      }
    }

    void connect();
    return () => {
      abort.abort();
      stream?.close();
      clearTimeout(retry);
    };
  }, []);

  useEffect(() => () => { void audio.current?.close(); }, []);


  async function action(incident: SosIncident, action: string) {
    setBusy(true);
    setError("");
    const acknowledge = action === "ACKNOWLEDGE";
    try {
      const response = await fetch(`/api/sos/${incident.id}/${acknowledge ? "acknowledge" : "status"}`, {
        method: acknowledge ? "POST" : "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action, revision: incident.revision }),
      });
      if (response.status === 403) setError("The dashboard only accepts requests from this computer.");
      if (response.status === 409) {
        setError("The alert changed. Check its new state and try again.");
        return;
      }
      if (!response.ok) throw new Error();
      const saved: SosIncident = await response.json();
      setIncidents((list) => list.map((item) => item.id === saved.id && item.revision < saved.revision ? saved : item));
    } catch {
      setError("SOS update failed. Check the connection to the server.");
    } finally {
      setBusy(false);
    }
  }

  async function toggleSound() {
    try {
      const ctx = audio.current ?? new AudioContext();
      audio.current = ctx;
      if (sound) await ctx.suspend();
      else await ctx.resume();
      setSound(ctx.state === "running");
    } catch {
      setError("The browser could not start the sound.");
    }
  }

  return { incidents, counts, connection, error, notice, busy, sound, arrival, action, toggleSound };
}
