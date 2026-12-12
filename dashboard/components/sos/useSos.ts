"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import type { SosDashboardSnapshot, SosIncident } from "@/lib/sos/types";

export function useSos() {
  const [incidents, setIncidents] = useState<SosIncident[]>([]);
  const [counts, setCounts] = useState({ active: 0, pending: 0, resolved: 0 });
  const [connection, setConnection] = useState<"connecting" | "live" | "offline" | "locked">("connecting");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [busy, setBusy] = useState(false);
  const [sound, setSound] = useState(false);
  const [generation, setGeneration] = useState(0);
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
        setNotice(fresh.length === 1 ? "A sosit o cerere SOS nouă" : `Au sosit ${fresh.length} cereri SOS noi`);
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
        if (response.status === 401) {
          known.current = null;
          setIncidents([]);
          setCounts({ active: 0, pending: 0, resolved: 0 });
          setNotice("");
          setConnection("locked");
          return;
        }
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
  }, [generation]);

  useEffect(() => () => { void audio.current?.close(); }, []);

  const reconnect = useCallback(() => {
    setConnection("connecting");
    setGeneration((value) => value + 1);
  }, []);

  async function session(password?: string) {
    setBusy(true);
    setError("");
    try {
      const response = await fetch("/api/sos/session", password === undefined ? { method: "DELETE" } : {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ password }),
      });
      if (!response.ok) throw new Error();
      if (password === undefined) {
        setIncidents([]);
        setCounts({ active: 0, pending: 0, resolved: 0 });
        setNotice("");
      }
      reconnect();
    } catch {
      setError(password === undefined ? "Deconectarea a eșuat." : "Autentificarea a eșuat.");
    } finally {
      setBusy(false);
    }
  }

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
      if (response.status === 401) reconnect();
      if (response.status === 409) {
        setError("Cererea s-a schimbat. Verifică noua stare și încearcă din nou.");
        return;
      }
      if (!response.ok) throw new Error();
      const saved: SosIncident = await response.json();
      setIncidents((list) => list.map((item) => item.id === saved.id && item.revision < saved.revision ? saved : item));
    } catch {
      setError("Actualizarea SOS a eșuat. Verifică legătura cu serverul.");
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
      setError("Browserul nu a putut porni sunetul.");
    }
  }

  return { incidents, counts, connection, error, notice, busy, sound, session, action, toggleSound };
}
