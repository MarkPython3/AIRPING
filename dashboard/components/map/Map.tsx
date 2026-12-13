"use client";
// 👤 PERSOANA 1 — HARTA (Beach Please! site map + crowd)
// Leaflet merge doar în browser, de aceea componenta e încărcată cu dynamic(..., { ssr: false }).

import "leaflet/dist/leaflet.css";
import L from "leaflet";
import { Maximize2 } from "lucide-react";
import { useEffect, useRef, useState, type ReactNode, type RefObject } from "react";
import { ImageOverlay, MapContainer, Pane, Rectangle, Tooltip, useMap } from "react-leaflet";
import SimulatedBadge from "@/components/layout/SimulatedBadge";
import type { ZoneReading } from "@/lib/crowd";
import type { Crowd } from "@/lib/simulation";
import type { Theme } from "@/lib/useTheme";
import { FIRST_AID, MAP_IMAGE, MAP_IMAGE_DARK, toLatLng, ZONES, type Zone, type ZoneId } from "@/lib/zonesConfig";
import CrowdLayer from "./CrowdLayer";
import MeshLayer from "./MeshLayer";
import { calm, FIT_EVENT, fitSite, SITE_BOUNDS } from "./view";

interface Props {
  crowd: RefObject<Crowd | null>;
  readings: ZoneReading[];
  threshold: number;
  showHeat: boolean;
  showPeople: boolean;
  /** Animated phone-to-phone message traffic. */
  showMesh: boolean;
  /** Open alerts in map pixels: each sends its SOS chain toward Festival HQ. */
  sosSpots?: { x: number; y: number }[];
  theme: Theme;
  selectedId: ZoneId | null;
  onSelect: (id: ZoneId) => void;
  /** Extra Leaflet layers (SOS lights). Use toLatLng(x, y) for positions. */
  overlay?: ReactNode;
  /** Incident mode: fade the crowd so the SOS and the medics' route stand out. */
  dim?: boolean;
}

// Keeps the whole site in view when the map changes size (the SOS banner appearing, the
// window resizing), but only while it shows the whole site and nothing else is moving it,
// so it never interrupts a flight to an alert or a zone.
function FitOnResize() {
  const map = useMap();
  useEffect(() => {
    let fitted = true;
    let ours = false;
    const isFit = () =>
      Math.abs(map.getZoom() - map.getBoundsZoom(SITE_BOUNDS)) < 0.05 &&
      map.latLngToContainerPoint(SITE_BOUNDS.getCenter()).distanceTo(map.getSize().divideBy(2)) < 4;
    const onStart = () => {
      if (!ours) fitted = false;
    };
    const onEnd = () => {
      if (!ours) fitted = isFit();
    };
    map.on("movestart", onStart);
    map.on("moveend", onEnd);
    const observer = new ResizeObserver(() => {
      const wasFitted = fitted;
      ours = true;
      map.invalidateSize();
      if (wasFitted) map.fitBounds(SITE_BOUNDS);
      ours = false;
    });
    observer.observe(map.getContainer());
    return () => {
      observer.disconnect();
      map.off("movestart", onStart);
      map.off("moveend", onEnd);
    };
  }, [map]);
  return null;
}

// Flies to the selected zone, and back to the whole site when it is deselected.
function FocusZone({ zone }: { zone: Zone | undefined }) {
  const map = useMap();
  const focused = useRef(false);
  useEffect(() => {
    if (zone) {
      focused.current = true;
      map.flyToBounds([toLatLng(zone.x0, zone.y1), toLatLng(zone.x1, zone.y0)], {
        padding: [48, 48],
        maxZoom: map.getBoundsZoom(SITE_BOUNDS) + 1.5,
        animate: !calm(),
        duration: 0.6,
      });
    } else if (focused.current) {
      focused.current = false;
      fitSite(map);
    }
  }, [map, zone]);
  return null;
}

function FitButton() {
  const map = useMap();
  const button = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    if (button.current) {
      L.DomEvent.disableClickPropagation(button.current);
      L.DomEvent.disableScrollPropagation(button.current);
    }
    const fit = () => fitSite(map);
    window.addEventListener(FIT_EVENT, fit);
    return () => window.removeEventListener(FIT_EVENT, fit);
  }, [map]);
  return (
    <button
      ref={button}
      type="button"
      onClick={() => fitSite(map)}
      aria-label="Show the whole site"
      title="Show the whole site (F)"
      className="material press absolute bottom-4 right-4 z-[1000] flex h-11 w-11 items-center justify-center rounded-full text-ink"
    >
      <Maximize2 className="h-4 w-4" aria-hidden />
    </button>
  );
}

export default function FestivalMap(props: Props) {
  const { readings, selectedId, onSelect, overlay } = props;
  const selectedZone = ZONES.find((z) => z.id === selectedId);
  const [rate, setRate] = useState(0);
  const dark = props.theme === "dark";
  return (
    <section className={`relative isolate h-full overflow-hidden ${props.dim ? "incident-mode" : ""}`}>
      <MapContainer
        crs={L.CRS.Simple}
        bounds={SITE_BOUNDS}
        minZoom={-2}
        maxZoom={2}
        zoomSnap={0.05}
        zoomAnimation={false}
        className="h-full w-full"
        zoomControl={false}
        attributionControl={false}
      >
        <Pane name="site" style={{ zIndex: 200 }}>
          {/* Dark: the plan redrawn as a night map (walkways lit, buildings graphite). Light: the original, greyed. */}
          <ImageOverlay key={props.theme} url={dark ? MAP_IMAGE_DARK : MAP_IMAGE} bounds={SITE_BOUNDS}
            className={dark ? "site-map site-map-night" : "site-map"} />
        </Pane>
        <CrowdLayer
          crowd={props.crowd}
          threshold={props.threshold}
          showHeat={props.showHeat}
          showPeople={props.showPeople}
          theme={props.theme}
          dim={!!props.dim}
        />
        <MeshLayer
          crowd={props.crowd}
          show={props.showMesh}
          theme={props.theme}
          dim={!!props.dim}
          sos={props.sosSpots ?? []}
          hq={FIRST_AID}
          onRate={setRate}
        />
        {/* Invisible zones: hover for the name, click to select. */}
        {readings.map(({ zone, percent }) => (
          <Rectangle
            key={zone.id}
            bounds={[toLatLng(zone.x0, zone.y1), toLatLng(zone.x1, zone.y0)]}
            className="zone-outline"
            pathOptions={{
              weight: 1.5,
              opacity: zone.id === selectedId ? 1 : 0,
              fillOpacity: 0,
            }}
            eventHandlers={{ click: () => onSelect(zone.id) }}
          >
            <Tooltip direction="top" className="map-tip" sticky>
              <strong>{zone.name}</strong> {percent}%
            </Tooltip>
          </Rectangle>
        ))}
        {overlay}
        <FitOnResize />
        <FocusZone zone={selectedZone} />
        <FitButton />
      </MapContainer>

      {/* On wide screens the header carries this label, next to the simulator. */}
      <div className="material pointer-events-none absolute left-3 top-3 z-[1000] rounded-full min-[1360px]:hidden">
        <SimulatedBadge />
      </div>
      {(props.showHeat || props.showMesh) && (
        <div className="map-legend material pointer-events-none absolute bottom-4 left-4 z-[1000] rounded-xl px-3 py-2.5 text-[11px] max-sm:bottom-3 max-sm:left-3 max-sm:px-2.5 max-sm:py-2">
          {props.showHeat && (
            <div className="w-40 max-sm:w-28">
              <div className="heat-scale h-1.5 rounded-full" />
              <div className="mt-1 flex justify-between text-mute">
                <span>Quiet</span>
                <span>Crowded</span>
              </div>
            </div>
          )}
          {props.showMesh && (
            <div className={`flex items-center gap-2 ${props.showHeat ? "mt-2 border-t border-line pt-2 max-sm:mt-1.5 max-sm:pt-1.5" : ""}`}>
              <span className="mesh-swatch" aria-hidden><i /><i /><i /></span>
              <span className="text-mute">
                <span className="font-mono tabular-nums text-ink">{rate.toLocaleString("en-US")}</span> hops/min · simulated
              </span>
            </div>
          )}
        </div>
      )}
    </section>
  );
}
