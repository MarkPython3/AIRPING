"use client";

import { useEffect, useRef, useState } from "react";
import { isActive as activeOf, type SosCategory, type SosDashboardSnapshot, type SosIncident } from "@/lib/sos/types";

// Hackathon demo: the phone named admin123 posts every SOS it gets over the Bluetooth mesh to
// this public ntfy topic (same as SosDemo.TOPIC in the app). The dashboard listens to it
// straight from the browser, so it needs no keys and works even without the local SOS server.
const MESH_TOPIC = "airping-hackstage-demo-k7q2";
const MESH_LIFETIME = 60 * 60_000;

type MeshEvent =
  | { kind: "sos"; name: string; category: string; battery: string; fromId: string; at: number }
  | { kind: "stop"; name: string; fromId: string; at: number };

const meshCategory = (label: string): SosCategory =>
  (["MEDICAL", "SECURITY", "OTHER"] as const).find((c) => c === label.toUpperCase()) ?? "UNSPECIFIED";

function meshIncident(event: Extract<MeshEvent, { kind: "sos" }>): SosIncident {
  const battery = Number.parseInt(event.battery, 10);
  return {
    version: 1, id: `mesh-${event.fromId}-${event.at}`, participantId: event.fromId,
    displayName: event.name, category: meshCategory(event.category), createdAt: event.at,
    expiresAt: event.at + MESH_LIFETIME, battery: Number.isFinite(battery) ? battery : undefined,
    receivedAt: Date.now(), acknowledgedAt: null, resolvedAt: null, cancellationRequested: false,
    cancellationRevision: 0, status: "BACKEND_RECEIVED", revision: 0, location: null,
  };
}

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
  const mesh = useRef(new Map<string, SosIncident>());

  useEffect(() => {
    const abort = new AbortController();
    let stream: EventSource | undefined;
    let retry: ReturnType<typeof setTimeout>;
    let probing = false;

    // Two sources: the local SOS server (if it runs) and the mesh alerts from admin123.
    let server: SosIncident[] = [];
    let serverReady = false;
    let meshPrimed = false;
    let meshOpen = false;

    function update({ incidents: list }: SosDashboardSnapshot) {
      server = list;
      serverReady = true;
      publish();
    }

    function publish() {
      const now = Date.now();
      // Open alerts until they expire; stopped or resolved ones stay listed for 10 minutes,
      // so rehearsals from earlier don't clutter the demo.
      const meshList = [...mesh.current.values()].filter((item) =>
        activeOf(item) ? item.expiresAt > now : item.createdAt > now - 10 * 60_000);
      // One entry per person: only their newest alert.
      const newest = new Map<string, SosIncident>();
      for (const item of meshList) {
        const seen = newest.get(item.participantId);
        if (!seen || item.createdAt > seen.createdAt) newest.set(item.participantId, item);
      }
      const list = [...server, ...newest.values()].sort((a, b) =>
        Number(!activeOf(a)) - Number(!activeOf(b)) || b.receivedAt - a.receivedAt);
      setCounts({
        active: list.filter(activeOf).length,
        pending: list.filter((item) => item.status === "BACKEND_RECEIVED").length,
        resolved: list.filter((item) => item.status === "RESOLVED").length,
      });
      const current = new Set(list.map((item) => item.id));
      // Alerts already there when the page opened (server's first answer, mesh history) are not "new".
      const fresh = known.current ? list.filter((item) => !known.current!.has(item.id)) : [];
      known.current = serverReady || meshPrimed ? current : null;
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
          if (!meshOpen) setConnection("offline");
          retry = setTimeout(connect, 2000);
        };
      } catch {
        if (abort.signal.aborted) return;
        if (!meshOpen) setConnection("offline");
        retry = setTimeout(connect, 3000);
      } finally {
        probing = false;
      }
    }

    function receiveMesh(event: MeshEvent) {
      if (event.kind === "sos") {
        const incident = meshIncident(event);
        if (!mesh.current.has(incident.id)) mesh.current.set(incident.id, incident);
      } else if (event.kind === "stop") {
        // A stop ends that person's newest alert sent before it.
        const target = [...mesh.current.values()]
          .filter((item) => item.participantId === event.fromId && item.createdAt <= event.at && activeOf(item))
          .sort((a, b) => b.createdAt - a.createdAt)[0];
        if (!target) return;
        mesh.current.set(target.id, {
          ...target, status: "CANCELLED", cancellationRequested: true, revision: target.revision + 1,
        });
      } else return;
      publish();
      setConnection("live");
    }

    let meshStream: EventSource | undefined;
    function connectMesh() {
      if (abort.signal.aborted) return;
      // since=12h replays recent alerts, so a reload keeps the list.
      meshStream = new EventSource(`https://ntfy.sh/${MESH_TOPIC}/sse?since=12h`);
      meshStream.onopen = () => {
        meshOpen = true;
        setConnection("live");
        setTimeout(() => {
          meshPrimed = true;
          if (!known.current) publish();
        }, 1500);
      };
      meshStream.onmessage = (message) => {
        try {
          const data = JSON.parse(message.data);
          if (data.event === "message") receiveMesh(JSON.parse(data.message));
        } catch {
          // not one of ours
        }
      };
      // EventSource reconnects by itself; only report it when the local server is not live either.
      meshStream.onerror = () => {
        meshOpen = false;
        if (!serverReady) setConnection("offline");
      };
    }

    void connect();
    connectMesh();
    return () => {
      abort.abort();
      stream?.close();
      meshStream?.close();
      clearTimeout(retry);
    };
  }, []);

  useEffect(() => () => { void audio.current?.close(); }, []);


  async function action(incident: SosIncident, action: string) {
    if (incident.id.startsWith("mesh-")) {
      const next: Partial<Record<string, SosIncident["status"]>> = {
        ACKNOWLEDGE: "OPERATOR_ACKNOWLEDGED", IN_PROGRESS: "IN_PROGRESS", RESOLVED: "RESOLVED",
      };
      const status = next[action];
      if (!status) return;
      const now = Date.now();
      const saved: SosIncident = {
        ...incident, status, revision: incident.revision + 1,
        acknowledgedAt: incident.acknowledgedAt ?? (status === "OPERATOR_ACKNOWLEDGED" ? now : null),
        resolvedAt: status === "RESOLVED" ? now : incident.resolvedAt,
      };
      mesh.current.set(saved.id, saved);
      setIncidents((list) => list.map((item) => (item.id === saved.id ? saved : item)));
      return;
    }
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
