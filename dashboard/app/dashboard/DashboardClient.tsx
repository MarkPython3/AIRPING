"use client";
// ⚠️ FIȘIER COMUN — doar asamblează componentele. Schimbați layout-ul după ce vorbiți.

import dynamic from "next/dynamic";
import { useCallback, useEffect, useMemo, useState } from "react";
import Header from "@/components/layout/Header";
import NightScrubber from "@/components/layout/NightScrubber";
import AlertBanner from "@/components/sos/AlertBanner";
import SosDetail from "@/components/sos/SosDetail";
import SosFeed from "@/components/sos/SosFeed";
import { useSos } from "@/components/sos/useSos";
import ZoneStatusPanel from "@/components/zones/ZoneStatusPanel";
import { COLS, rankZones } from "@/lib/crowd";
import { formatTime } from "@/lib/night";
import { planResponse, type ResponsePlan } from "@/lib/response";
import { isActive } from "@/lib/sos/types";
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
  const selectedSos = sos.incidents.find((item) => item.id === selectedSosId) ?? null;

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
  }, []);

  // A new alert is opened straight away, so the map flies to it.
  useEffect(() => {
    if (sos.arrival) setSelectedSosId(sos.arrival.id);
  }, [sos.arrival]);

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

  return (
    <div className="flex min-h-screen flex-col lg:h-screen">
      <Header
        clock={snapshot ? formatTime(snapshot.minute) : "--:--"}
        onSite={snapshot?.onSite ?? 0}
        running={sim.running}
        speed={sim.speed}
        showHeat={showHeat}
        showPeople={showPeople}
        theme={theme}
        onToggle={() => setRunning((r) => !r)}
        onSpeed={setSpeed}
        onHeat={() => setShowHeat((v) => !v)}
        onPeople={() => setShowPeople((v) => !v)}
        onTheme={toggleTheme}
      />
      <AlertBanner
        incidents={open.filter((item) => item.status === "BACKEND_RECEIVED")}
        spots={spots}
        onShow={showAlert}
        planFor={planFor}
      />
      <main className="grid min-h-0 flex-1 lg:grid-cols-[18rem_minmax(0,1fr)_19rem] lg:grid-rows-[minmax(0,1fr)]">
        <div className="order-2 min-h-[24rem] border-line lg:order-1 lg:min-h-0 lg:border-r">
          <ZoneStatusPanel
            readings={readings}
            threshold={threshold}
            onThreshold={setThreshold}
            selectedId={selectedId}
            onSelect={selectZone}
          />
        </div>
        <div className="order-1 flex h-[70vh] min-h-0 flex-col bg-fill lg:order-2 lg:h-auto">
          <div className="min-h-0 flex-1">
            <FestivalMap
              crowd={sim.crowd}
              readings={readings}
              threshold={threshold}
              showHeat={showHeat}
              showPeople={showPeople}
              theme={theme}
              selectedId={selectedId}
              onSelect={selectZone}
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
        <aside className="order-3 flex min-h-[22rem] flex-col border-line pt-2 lg:min-h-0 lg:border-l">
          {selectedSos ? (
            <SosDetail
              sos={selectedSos}
              spot={spots[selectedSos.id]}
              plan={plans[selectedSos.id]}
              enabled={sos.connection === "live" && !sos.busy}
              onAction={sos.action}
              onClose={() => setSelectedSosId(null)}
            />
          ) : null}
          <div className="min-h-0 flex-1">
            <SosFeed sos={sos} selectedId={selectedSos?.id ?? null} onSelect={setSelectedSosId} />
          </div>
        </aside>
      </main>
    </div>
  );
}
