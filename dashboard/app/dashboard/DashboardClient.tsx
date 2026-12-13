"use client";
// ⚠️ FIȘIER COMUN — doar asamblează componentele. Schimbați layout-ul după ce vorbiți.

import dynamic from "next/dynamic";
import { useCallback, useEffect, useMemo, useState } from "react";
import Header from "@/components/layout/Header";
import NightScrubber from "@/components/layout/NightScrubber";
import ActionButton from "@/components/sos/ActionButton";
import { actionLabels, primaryAction, secondaryActions } from "@/components/sos/actions";
import AlertBanner from "@/components/sos/AlertBanner";
import SosDetail, { relayNote } from "@/components/sos/SosDetail";
import SosFeed from "@/components/sos/SosFeed";
import { MESH_TOPIC, useSos } from "@/components/sos/useSos";
import ZoneStatusPanel from "@/components/zones/ZoneStatusPanel";
import { COLS, rankZones } from "@/lib/crowd";
import { formatTime } from "@/lib/night";
import { planResponse, type ResponsePlan } from "@/lib/response";
import { isActive, stageOf } from "@/lib/sos/types";
import { useAlertSpots } from "@/lib/useAlertSpots";
import { SPEEDS, useFestivalSimulation, type SimSpeed } from "@/lib/useFestivalSimulation";
import { useTheme } from "@/lib/useTheme";
import type { ZoneId } from "@/lib/zonesConfig";

// Leaflet nu merge pe server → încărcăm harta doar în browser.
const FestivalMap = dynamic(() => import("@/components/map/Map"), {
  ssr: false,
  loading: () => <div className="flex h-full items-center justify-center text-mute">Loading map…</div>,
});
const SosMarkers = dynamic(() => import("@/components/map/SosMarkers"), { ssr: false });

const EMPTY = new Float32Array(COLS * COLS);
const FIT_EVENT = "airping:fit-map"; // same as components/map/view.ts (kept here so the map loads lazily)

const typing = (target: EventTarget | null) =>
  target instanceof HTMLElement &&
  (target.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(target.tagName));

export default function DashboardPage() {
  const sim = useFestivalSimulation();
  const sos = useSos();
  const { theme, toggle: toggleTheme } = useTheme();
  const [threshold, setThreshold] = useState(75);
  const [showHeat, setShowHeat] = useState(true);
  const [showPeople, setShowPeople] = useState(true);
  const [showMesh, setShowMesh] = useState(true);
  const [selectedId, setSelectedId] = useState<ZoneId | null>(null);
  const [selectedSosId, setSelectedSosId] = useState<string | null>(null);
  // Counts presses of the banner's Show button, so each press moves the map even if the alert is already open.
  const [showRequest, setShowRequest] = useState(0);
  const snapshot = sim.snapshot;
  const squares = snapshot?.squares ?? EMPTY;
  const readings = useMemo(() => rankZones(squares, threshold), [squares, threshold]);

  const open = useMemo(() => sos.incidents.filter(isActive), [sos.incidents]);
  const openIds = useMemo(() => open.map((item) => item.id), [open]);
  const spots = useAlertSpots(openIds, sim.crowd, snapshot);
  const meshSpots = useMemo(
    () => openIds.map((id) => spots[id]).filter((s): s is NonNullable<typeof s> => !!s),
    [openIds, spots],
  );
  const selectedSos = sos.incidents.find((item) => item.id === selectedSosId) ?? null;
  // Phone order: incidents above the map while any alert is open, and still while the card of one
  // that just closed is on screen, so resolving or a stop doesn't drop the card below the map.
  const [incidentsFirst, setIncidentsFirst] = useState(false);
  useEffect(() => {
    if (open.length) setIncidentsFirst(true);
    else if (!selectedSosId) setIncidentsFirst(false);
  }, [open.length, selectedSosId]);
  const sosFirst = open.length > 0 || incidentsFirst;

  // Medics' route, walking time and people nearby for every open alert, from the latest crowd.
  const plans = useMemo(() => {
    const result: Record<string, ResponsePlan> = {};
    for (const id of openIds) {
      const spot = spots[id];
      if (spot) result[id] = planResponse(spot.x, spot.y, squares);
    }
    return result;
  }, [openIds, spots, squares]);
  const planFor = useCallback((id: string) => plans[id], [plans]);

  const showAlert = useCallback((id: string) => {
    setSelectedSosId(id);
    setShowRequest((n) => n + 1);
    // On a phone the map sits below the incident card: bring it into view.
    if (window.matchMedia("(max-width: 1023px)").matches) {
      const calm = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
      document.getElementById("festival-map")?.scrollIntoView({ behavior: calm ? "auto" : "smooth", block: "center" });
    }
  }, []);

  // A new alert is opened straight away, so the map flies to it.
  useEffect(() => {
    if (sos.arrival) setSelectedSosId(sos.arrival.id);
  }, [sos.arrival]);

  // The browser tab calls for attention while an alert waits for someone to act on it.
  const waitingAlert = open.find((item) => item.status === "BACKEND_RECEIVED");
  const waitingName = waitingAlert?.displayName ?? null;
  useEffect(() => {
    const base = "Festival HQ · AirPing";
    if (!waitingName) {
      document.title = open.length ? `(${open.length}) ${base}` : base;
      return;
    }
    const loud = `● SOS · ${waitingName}`;
    document.title = loud;
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    let on = true;
    const blink = setInterval(() => {
      on = !on;
      document.title = on ? loud : base;
    }, 1000);
    return () => {
      clearInterval(blink);
      document.title = base;
    };
  }, [waitingName, open.length]);

  const selectZone = useCallback((id: ZoneId) => setSelectedId((current) => (current === id ? null : id)), []);

  // Keyboard shortcuts (shown in the buttons' tooltips).
  const { setRunning, setSpeed } = sim;
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.ctrlKey || event.metaKey || event.altKey || typing(event.target)) return;
      const key = event.key.toLowerCase();
      if (key === " ") {
        if (event.target instanceof HTMLButtonElement) return; // Space already presses the button
        event.preventDefault();
        setRunning((r) => !r);
      } else if (key === "h") setShowHeat((v) => !v);
      else if (key === "p") setShowPeople((v) => !v);
      else if (key === "m") setShowMesh((v) => !v);
      else if (key === "t") toggleTheme();
      else if (key === "f") {
        setSelectedId(null);
        window.dispatchEvent(new Event(FIT_EVENT));
      } else if (SPEEDS.includes(Number(key) as SimSpeed)) setSpeed(Number(key) as SimSpeed);
      else if (key === "escape") {
        if (selectedSosId) setSelectedSosId(null);
        else setSelectedId(null);
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [selectedSosId, setRunning, setSpeed, toggleTheme]);

  const live = sos.connection === "live" && !sos.busy;
  const waitingId = sos.awaiting?.id ?? null;
  const incidentMode = !!selectedSos && isActive(selectedSos);
  const phoneBar = selectedSos && primaryAction(selectedSos) ? selectedSos : null;

  return (
    <div className="flex min-h-screen flex-col lg:h-screen">
      {sos.arrival && <div key={sos.arrival.count} className="sos-flash" aria-hidden />}
      <Header
        clock={snapshot ? formatTime(snapshot.minute) : "--:--"}
        onSite={snapshot?.onSite ?? 0}
        running={sim.running}
        speed={sim.speed}
        showHeat={showHeat}
        showPeople={showPeople}
        showMesh={showMesh}
        theme={theme}
        onToggle={() => setRunning((r) => !r)}
        onSpeed={setSpeed}
        onHeat={() => setShowHeat((v) => !v)}
        onPeople={() => setShowPeople((v) => !v)}
        onMesh={() => setShowMesh((v) => !v)}
        onTheme={toggleTheme}
        relay={sos.relay}
        lastEventAt={sos.lastEventAt}
        openCount={open.length}
        topic={MESH_TOPIC}
        sound={sos.sound}
        soundWanted={sos.soundWanted}
        onSound={sos.toggleSound}
      />
      <AlertBanner
        incidents={open}
        spots={spots}
        onShow={showAlert}
        planFor={planFor}
        onAction={sos.action}
        enabled={live}
        waitingId={waitingId}
        cardOpenId={selectedSosId}
      />
      <main
        className={`grid min-h-0 flex-1 lg:grid-cols-[18rem_minmax(0,1fr)_22rem] lg:grid-rows-[minmax(0,1fr)] ${
          phoneBar ? "max-lg:pb-40" : ""
        }`}
      >
        <div className="order-3 border-t border-line lg:order-1 lg:min-h-0 lg:border-r lg:border-t-0">
          <ZoneStatusPanel
            readings={readings}
            threshold={threshold}
            onThreshold={setThreshold}
            selectedId={selectedId}
            onSelect={selectZone}
          />
        </div>
        <div
          id="festival-map"
          className={`flex min-h-0 scroll-mt-16 flex-col bg-fill lg:order-2 lg:h-auto ${
            sosFirst ? "order-2 h-[56vh]" : "order-1 h-[62vh]"
          }`}
        >
          <div className="min-h-0 flex-1">
            <FestivalMap
              crowd={sim.crowd}
              readings={readings}
              threshold={threshold}
              showHeat={showHeat}
              showPeople={showPeople}
              showMesh={showMesh}
              sosSpots={meshSpots}
              theme={theme}
              selectedId={selectedId}
              onSelect={selectZone}
              dim={incidentMode}
              overlay={
                <SosMarkers
                  incidents={open}
                  spots={spots}
                  selectedId={selectedSosId}
                  onSelect={setSelectedSosId}
                  plan={selectedSosId ? plans[selectedSosId] : undefined}
                  showRequest={showRequest}
                />
              }
            />
          </div>
          <NightScrubber minute={snapshot?.minute ?? 0} forecast={snapshot?.forecast ?? []} onJump={sim.jumpTo} />
        </div>
        <aside
          className={`flex flex-col border-line lg:order-3 lg:min-h-0 lg:border-l ${
            sosFirst ? "order-1" : "order-2 border-t lg:border-t-0"
          }`}
        >
          {selectedSos ? (
            <div className="flex min-h-0 shrink flex-col border-b border-line">
              <SosDetail
                key={selectedSos.id}
                sos={selectedSos}
                spot={spots[selectedSos.id]}
                plan={plans[selectedSos.id]}
                enabled={live}
                waiting={waitingId === selectedSos.id}
                onAction={sos.action}
                onClose={() => setSelectedSosId(null)}
              />
            </div>
          ) : null}
          <div className={`min-h-0 flex-1 ${selectedSos ? "lg:min-h-[11rem]" : ""}`}>
            <SosFeed sos={sos} selectedId={selectedSos?.id ?? null} onSelect={setSelectedSosId} />
          </div>
        </aside>
      </main>

      {/* Phone: the next action stays under the thumb wherever the page is scrolled. */}
      {phoneBar && (
        <div
          className="material phone-bar fixed inset-x-0 bottom-0 z-[1150] border-t border-line px-4 pt-3 lg:hidden"
          style={{ paddingBottom: "max(14px, env(safe-area-inset-bottom))" }}
          data-testid="phone-bar"
        >
          <div className="mb-2.5 flex items-baseline justify-between gap-3 text-[13px]">
            <span className="min-w-0 truncate">
              <span className="font-semibold">{phoneBar.displayName}</span>
              <span className="text-mute"> · </span>
              <span className={stageOf(phoneBar).tone === "danger" ? "text-danger" : "text-signal"}>{stageOf(phoneBar).label}</span>
            </span>
            <span className="shrink-0 text-[11px] text-mute">{spots[phoneBar.id]?.label.split(" · ")[0] ?? ""}</span>
          </div>
          <ActionButton
            sos={phoneBar}
            enabled={live}
            waiting={waitingId === phoneBar.id}
            onAction={sos.action}
            className="h-[52px] w-full rounded-[14px] text-[16px]"
          />
          {/* Local server path only (cancellation requests): the card's secondary row, here on a phone. */}
          {secondaryActions(phoneBar).length > 0 && (
            <div className="mt-2 flex gap-2">
              {secondaryActions(phoneBar).map((item) => (
                <button
                  type="button"
                  key={item}
                  disabled={!live}
                  onClick={() => sos.action(phoneBar, item)}
                  className="press h-10 flex-1 rounded-xl bg-fill text-[13px] font-medium disabled:opacity-40"
                >
                  {actionLabels[item]}
                </button>
              ))}
            </div>
          )}
          <p className="mt-2 text-center text-[11px] leading-snug text-mute">
            {relayNote(phoneBar, phoneBar.displayName.split(/\s+/)[0] || "the person")}
          </p>
        </div>
      )}
    </div>
  );
}
