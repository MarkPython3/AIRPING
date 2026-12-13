"use client";

import { useEffect, useRef, useState } from "react";
import { isActive as activeOf, type SosCategory, type SosDashboardSnapshot, type SosIncident } from "@/lib/sos/types";
import { alertTone, audioContext, chime, soundRunning } from "@/lib/sound";

// Hackathon demo: the phone named Festival HQ posts every SOS it gets over the Bluetooth mesh to
// this public ntfy topic (same as SosDemo.TOPIC in the app). The dashboard listens to it
// straight from the browser, so it needs no keys and works even without the local SOS server.
export const MESH_TOPIC = "airping-hackstage-demo-k7q2";
const SOUND_KEY = "airping-sound";
/** How long the relay stream may be down before the header says so (ntfy reconnects by itself). */
const RELAY_GRACE_MS = 4000;
const MESH_LIFETIME = 60 * 60_000;

type MeshEvent =
  | { kind: "sos"; name: string; category: string; battery: string; fromId: string; at: number }
  | { kind: "stop"; name: string; fromId: string; at: number }
  // Posted by the dashboard: Festival HQ relays it to the phone over the mesh.
  | { kind: "update"; fromId: string; alertAt: number; status: "IN_PROGRESS" | "RESOLVED"; at: number }
  // Posted by the dashboard's Clear button: forget every alert up to `at`.
  | { kind: "clear"; at: number };

const meshId = (fromId: string, at: number) => `mesh-${fromId}-${at}`;

function postMesh(event: MeshEvent) {
  return fetch(`https://ntfy.sh/${MESH_TOPIC}`, { method: "POST", body: JSON.stringify(event) });
}

const meshCategory = (label: string): SosCategory =>
  (["MEDICAL", "SECURITY", "OTHER"] as const).find((c) => c === label.toUpperCase()) ?? "UNSPECIFIED";

/** `heardAt`: when Festival HQ posted the alert to the relay (ntfy's own timestamp), so a reload keeps the real times. */
function meshIncident(event: Extract<MeshEvent, { kind: "sos" }>, heardAt: number): SosIncident {
  const battery = Number.parseInt(event.battery, 10);
  return {
    version: 1, id: meshId(event.fromId, event.at), participantId: event.fromId,
    displayName: event.name, category: meshCategory(event.category), createdAt: event.at,
    expiresAt: event.at + MESH_LIFETIME, battery: Number.isFinite(battery) ? battery : undefined,
    receivedAt: Math.max(event.at, heardAt), acknowledgedAt: null, resolvedAt: null, cancellationRequested: false,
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
  /** The sound is playing-ready (the browser allowed it). */
  const [sound, setSound] = useState(false);
  /** The organizer wants sound (on unless they turned it off). It starts on the first click anywhere. */
  const [soundWanted, setSoundWanted] = useState(true);
  /** The phones' relay: the ntfy stream that Festival HQ posts to. */
  const [relay, setRelay] = useState<"connecting" | "live" | "offline">("connecting");
  const [lastEventAt, setLastEventAt] = useState<number | null>(null);
  /** An update this dashboard posted and is waiting to see come back from the relay. */
  const [awaiting, setAwaiting] = useState<{ id: string; status: "IN_PROGRESS" | "RESOLVED" } | null>(null);
  /** The newest alert that arrived while the dashboard was open (not those already there on load). */
  const [arrival, setArrival] = useState<{ id: string; count: number } | null>(null);
  const known = useRef<Set<string> | null>(null);
  const mesh = useRef(new Map<string, SosIncident>());

  useEffect(() => {
    const abort = new AbortController();
    let stream: EventSource | undefined;
    let retry: ReturnType<typeof setTimeout>;
    let probing = false;

    // Two sources: the local SOS server (if it runs) and the mesh alerts from Festival HQ.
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
        alertTone();
      }
      setIncidents((prior) => {
        const previous = new Map(prior.map((incident) => [incident.id, incident]));
        return list.map((incident) => {
          const saved = previous.get(incident.id);
          return saved && saved.revision > incident.revision ? saved : incident;
        });
      });
    }

    // The local SOS server exists only when the console runs on the organizer's own machine
    // (localhost or a LAN address). The hosted site never probes it.
    const localHost = /^(localhost|127\.\d+\.\d+\.\d+|\[::1\]|10\.\d+\.\d+\.\d+|192\.168\.\d+\.\d+|172\.(1[6-9]|2\d|3[01])\.\d+\.\d+)$/
      .test(location.hostname);

    async function connect() {
      if (!localHost || probing || abort.signal.aborted) return;
      probing = true;
      try {
        const response = await fetch("/api/sos", { cache: "no-store", signal: abort.signal });
        if (abort.signal.aborted) return;
        // The local SOS server only answers on the organizer's own computer. On the hosted site it
        // says 403/404 for good: stop asking, and let the mesh feed alone decide "live".
        if (response.status === 403 || response.status === 404) return;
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

    function receiveMesh(event: MeshEvent, heardAt: number) {
      if (event.kind === "sos") {
        const incident = meshIncident(event, heardAt);
        if (!mesh.current.has(incident.id)) mesh.current.set(incident.id, incident);
      } else if (event.kind === "stop") {
        // A stop ends that person's newest alert sent before it.
        const target = [...mesh.current.values()]
          .filter((item) => item.participantId === event.fromId && item.createdAt <= event.at && activeOf(item))
          .sort((a, b) => b.createdAt - a.createdAt)[0];
        if (!target) return;
        mesh.current.set(target.id, {
          ...target, status: "CANCELLED", cancellationRequested: true, revision: target.revision + 1, stoppedAt: event.at,
        });
      } else if (event.kind === "update") {
        const target = mesh.current.get(meshId(event.fromId, event.alertAt));
        if (!target || target.status === "CANCELLED" || target.status === "RESOLVED") return;
        mesh.current.set(target.id, {
          ...target, status: event.status, revision: target.revision + 1,
          acknowledgedAt: target.acknowledgedAt ?? event.at,
          resolvedAt: event.status === "RESOLVED" ? event.at : target.resolvedAt,
        });
        setAwaiting((wait) => (wait?.id === target.id && wait.status === event.status ? null : wait));
        // Live progress (not the history replayed on load) gets a soft chime.
        if (meshPrimed && target.status !== event.status) chime();
      } else if (event.kind === "clear") {
        for (const [id, item] of mesh.current) if (item.createdAt <= event.at) mesh.current.delete(id);
      } else return;
      publish();
      setConnection("live");
    }

    let meshStream: EventSource | undefined;
    let relayDown: ReturnType<typeof setTimeout> | undefined;
    function connectMesh() {
      if (abort.signal.aborted) return;
      // since=1h replays recent alerts and the dashboard's own updates, so a reload keeps the state.
      meshStream = new EventSource(`https://ntfy.sh/${MESH_TOPIC}/sse?since=1h`);
      meshStream.onopen = () => {
        meshOpen = true;
        clearTimeout(relayDown);
        relayDown = undefined;
        setRelay("live");
        setConnection("live");
        setTimeout(() => {
          meshPrimed = true;
          if (!known.current) publish();
        }, 1500);
      };
      meshStream.onmessage = (message) => {
        try {
          const data = JSON.parse(message.data);
          if (data.event !== "message") return;
          // ntfy stamps every message (unix seconds) when Festival HQ posts it.
          const heardAt = typeof data.time === "number" ? data.time * 1000 : Date.now();
          const event = JSON.parse(data.message);
          receiveMesh(event, heardAt);
          if (typeof event?.kind === "string") setLastEventAt(heardAt);
        } catch {
          // not one of ours
        }
      };
      // EventSource reconnects by itself; only report it when the local server is not live either.
      meshStream.onerror = () => {
        meshOpen = false;
        // Short drops are normal (ntfy closes idle streams and EventSource reconnects by itself);
        // only a drop that lasts takes the console offline and disables its buttons.
        relayDown ??= setTimeout(() => {
          if (meshOpen) return;
          setRelay("offline");
          if (!serverReady) setConnection("offline");
        }, RELAY_GRACE_MS);
      };
    }

    void connect();
    connectMesh();
    return () => {
      abort.abort();
      stream?.close();
      meshStream?.close();
      clearTimeout(retry);
      clearTimeout(relayDown);
    };
  }, []);

  // Sound is on by default, but browsers only allow it after a user gesture: the first click
  // or key press anywhere arms it (unless the organizer turned it off).
  useEffect(() => {
    let wanted = true;
    try {
      wanted = localStorage.getItem(SOUND_KEY) !== "off";
    } catch {
      // private mode: keep the default
    }
    setSoundWanted(wanted);
    if (!wanted) return;
    const arm = () => {
      try {
        void audioContext().resume().then(() => setSound(soundRunning()));
      } catch {
        // no Web Audio: stay silent
      }
    };
    window.addEventListener("pointerdown", arm, { once: true, capture: true });
    window.addEventListener("keydown", arm, { once: true, capture: true });
    return () => {
      window.removeEventListener("pointerdown", arm, { capture: true });
      window.removeEventListener("keydown", arm, { capture: true });
    };
  }, []);

  // The echo is in: the alert reached the state this dashboard asked for (or closed meanwhile).
  useEffect(() => {
    if (!awaiting) return;
    const target = incidents.find((item) => item.id === awaiting.id);
    if (!target || target.status === awaiting.status || !activeOf(target)) setAwaiting(null);
  }, [awaiting, incidents]);

  // Forget an echo that never came back, so the buttons don't stay locked.
  useEffect(() => {
    if (!awaiting) return;
    const stale = setTimeout(() => {
      setAwaiting(null);
      setError("Sent, but the relay has not echoed it back yet. Check the connection.");
    }, 12_000);
    return () => clearTimeout(stale);
  }, [awaiting]);


  async function action(incident: SosIncident, action: string) {
    if (incident.id.startsWith("mesh-")) {
      if (action !== "IN_PROGRESS" && action !== "RESOLVED") return;
      setBusy(true);
      setError("");
      // Waiting from the click until the relay echoes the update back (cleared by the effect above).
      setAwaiting({ id: incident.id, status: action });
      try {
        // The update comes back through the live feed and is applied there, on every dashboard.
        const response = await postMesh({
          kind: "update", fromId: incident.participantId, alertAt: incident.createdAt, status: action, at: Date.now(),
        });
        if (!response.ok) throw new Error();
      } catch {
        setAwaiting(null);
        setError("Could not send the update. Check the internet connection.");
      } finally {
        setBusy(false);
      }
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

  /** Demo reset: hides every mesh alert so far, on every open dashboard. */
  async function clearMesh() {
    try {
      await postMesh({ kind: "clear", at: Date.now() });
    } catch {
      setError("Could not clear. Check the internet connection.");
    }
  }

  async function toggleSound() {
    const next = !(soundWanted && sound);
    try {
      localStorage.setItem(SOUND_KEY, next ? "on" : "off");
    } catch {
      // not remembered, still works
    }
    setSoundWanted(next);
    try {
      const ctx = audioContext();
      if (next) await ctx.resume();
      else await ctx.suspend();
      setSound(ctx.state === "running");
      if (next) chime(); // so the organizer hears it works
    } catch {
      setError("The browser could not start the sound.");
    }
  }

  return {
    incidents, counts, connection, relay, lastEventAt, error, notice, busy, awaiting,
    sound, soundWanted, arrival, action, toggleSound, clearMesh,
  };
}
