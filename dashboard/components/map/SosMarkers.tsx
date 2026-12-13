"use client";
// SOS pins for open alerts, the medics' route to the selected one, and (once help is on the way)
// a simulated medic team walking it. Passed to the map through its `overlay` prop.
import L from "leaflet";
import { useEffect, useMemo, useRef, useState } from "react";
import { Marker, Polyline, Tooltip, useMap } from "react-leaflet";
import type { ResponsePlan } from "@/lib/response";
import { categoryLabels, type SosIncident } from "@/lib/sos/types";
import type { AlertSpot } from "@/lib/useAlertSpots";
import { toLatLng } from "@/lib/zonesConfig";
import { calm, fitSite, SITE_BOUNDS } from "./view";

type Tone = "new" | "help";

// Leaflet swaps the element when the icon object changes, which would restart the radar rings,
// so each look is made once and reused.
const icons = new Map<string, L.DivIcon>();
const GLYPH =
  '<svg viewBox="0 0 24 24" width="12" height="12" aria-hidden="true"><path d="M12 5v9" stroke="#fff" stroke-width="3.4" stroke-linecap="round"/><circle cx="12" cy="19.2" r="2" fill="#fff"/></svg>';
function icon(tone: Tone, selected: boolean) {
  const key = `${tone}-${selected}`;
  let made = icons.get(key);
  if (!made) {
    made = L.divIcon({
      className: `sos-pin sos-${tone}${selected ? " sos-selected" : ""}`,
      html: `${tone === "new" ? "<i></i><i></i><i></i>" : "<em></em>"}<b>${GLYPH}</b>`,
      iconSize: [48, 48],
    });
    icons.set(key, made);
  }
  return made;
}

const medicIcon = L.divIcon({ className: "medic-dot", html: "<span></span>", iconSize: [18, 18] });
const startIcon = L.divIcon({ className: "aid-dot", html: "<span>+</span>", iconSize: [20, 20] });

interface Props {
  incidents: SosIncident[]; // open alerts only
  spots: Record<string, AlertSpot>;
  selectedId: string | null;
  onSelect: (id: string) => void;
  plan?: ResponsePlan; // for the selected alert
  showRequest: number; // goes up each time Show is pressed
}

/** Draws the route on when it appears: the path is normalised to length 1 and its dash slides in.
 *  Runs once per alert (the component is keyed by it), not each time the crowd recounts. */
function DrawnRoute({ positions }: { positions: L.LatLngExpression[] }) {
  const line = useRef<L.Polyline>(null);
  useEffect(() => {
    const path = line.current?.getElement();
    if (!path) return;
    path.setAttribute("pathLength", "1");
    if (!calm()) {
      path.classList.remove("route-draw");
      void (path as SVGElement).getBoundingClientRect(); // restart the animation
      path.classList.add("route-draw");
    }
  }, []);
  return (
    <Polyline
      ref={line}
      positions={positions}
      className="route-line"
      pathOptions={{ weight: 4, lineCap: "round", lineJoin: "round" }}
      interactive={false}
    />
  );
}

/** A simulated medic team walking the route, time-lapsed: it sets off when help was sent and
 *  arrives in a few seconds, then waits at the spot. Driven by Leaflet's transform positioning. */
function Medic({ route, since }: { route: [number, number][]; since: number }) {
  const marker = useRef<L.Marker>(null);
  // Given once: react-leaflet moves the marker whenever this prop changes, and the walk owns it after that.
  const start = useRef(toLatLng(...route[0])).current;
  const lengths = useMemo(() => {
    const out = [0];
    for (let i = 1; i < route.length; i++) {
      out.push(out[i - 1] + Math.hypot(route[i][0] - route[i - 1][0], route[i][1] - route[i - 1][1]));
    }
    return out;
  }, [route]);

  const [arrived, setArrived] = useState(false);
  useEffect(() => {
    // Stop just short of the person, so their pin stays visible.
    const full = lengths[lengths.length - 1] || 1;
    const total = Math.max(0, full - Math.min(full * 0.12, 22));
    const duration = Math.min(16, Math.max(8, total / 60)) * 1000; // time-lapse, not the real ETA
    const ease = (t: number) => 1 - Math.pow(1 - t, 2.2);
    let frame = 0;
    const place = () => {
      const t = calm() ? 1 : Math.min(1, Math.max(0, (Date.now() - since) / duration));
      const at = ease(t) * total;
      let i = 1;
      while (i < lengths.length - 1 && lengths[i] < at) i++;
      const span = lengths[i] - lengths[i - 1] || 1;
      const k = Math.min(1, Math.max(0, (at - lengths[i - 1]) / span));
      const [ax, ay] = route[i - 1];
      const [bx, by] = route[i];
      marker.current?.setLatLng(toLatLng(ax + (bx - ax) * k, ay + (by - ay) * k));
      if (t < 1) frame = requestAnimationFrame(place);
      else setArrived(true);
    };
    frame = requestAnimationFrame(place);
    return () => cancelAnimationFrame(frame);
  }, [route, lengths, since]);

  return (
    <Marker ref={marker} position={start} icon={medicIcon} interactive={false} zIndexOffset={900}>
      {/* Named while walking; once on scene the label steps aside for the person's own. */}
      <Tooltip key={arrived ? "on-scene" : "walking"} direction="bottom" className="map-tip" offset={[0, 8]} permanent={!arrived}>
        {arrived ? "Medic team on scene · simulated" : "Medic team · simulated"}
      </Tooltip>
    </Marker>
  );
}

export default function SosMarkers({ incidents, spots, selectedId, onSelect, plan, showRequest }: Props) {
  const map = useMap();
  const spot = selectedId ? spots[selectedId] : undefined;
  const selected = incidents.find((item) => item.id === selectedId);
  const focused = useRef<string | null>(null);
  const shown = useRef(showRequest);
  const positions = useMemo(() => plan?.route.map(([x, y]) => toLatLng(x, y)) ?? [], [plan]);

  // Show: close up on the person who sent the alert.
  useEffect(() => {
    if (shown.current === showRequest || !selectedId || !spot) return;
    shown.current = showRequest;
    focused.current = selectedId;
    map.flyTo(toLatLng(spot.x, spot.y), map.getBoundsZoom(SITE_BOUNDS) + 1.85, { animate: !calm(), duration: 0.8 });
  }, [map, selectedId, spot, showRequest]);

  // Fly to an alert when it is selected (new alerts are selected automatically), framing the
  // alert and the medics' way from First Aid; back to the whole site when it is closed.
  const framed = selected ? selectedId : null;
  useEffect(() => {
    if (framed && spot && focused.current !== framed) {
      focused.current = framed;
      const maxZoom = map.getBoundsZoom(SITE_BOUNDS) + 1.5;
      if (plan) {
        const area = L.latLngBounds(plan.route.map(([x, y]) => toLatLng(x, y)));
        // Extra room at the sides and top for the name tag and the "First Aid" label.
        map.flyToBounds(area, { paddingTopLeft: [110, 90], paddingBottomRight: [130, 70], maxZoom, animate: !calm(), duration: 0.8 });
      } else {
        map.flyTo(toLatLng(spot.x, spot.y), maxZoom - 0.5, { animate: !calm(), duration: 0.8 });
      }
    } else if (!framed && focused.current) {
      focused.current = null;
      fitSite(map);
    }
  }, [map, framed, spot, plan]);

  return (
    <>
      {plan && selected && (
        <>
          {/* Leaflet reads className only when the shape is created, so it is a prop, not a path option.
              A dark band under a green line keeps the route readable over the heatmap and the dots. */}
          <Polyline
            key={`casing-${selected.id}`}
            positions={positions}
            className="route-casing"
            pathOptions={{ weight: 10, lineCap: "round", lineJoin: "round" }}
            interactive={false}
          />
          <DrawnRoute key={`route-${selected.id}`} positions={positions} />
          <Marker position={toLatLng(...plan.route[0])} icon={startIcon} interactive={false} zIndexOffset={800}>
            <Tooltip direction="left" className="map-tip" offset={[-10, 0]} permanent>
              First Aid
            </Tooltip>
          </Marker>
          {selected.status === "IN_PROGRESS" && (
            <Medic key={`medic-${selected.id}`} route={plan.route} since={selected.acknowledgedAt ?? Date.now()} />
          )}
        </>
      )}
      {incidents.map((item) => {
        const at = spots[item.id];
        if (!at) return null;
        const isSelected = item.id === selectedId;
        return (
          <Marker
            key={item.id}
            position={toLatLng(at.x, at.y)}
            icon={icon(item.status === "BACKEND_RECEIVED" ? "new" : "help", isSelected)}
            zIndexOffset={1000}
            eventHandlers={{ click: () => onSelect(item.id) }}
            title={`SOS from ${item.displayName}`}
          >
            {/* Re-mounted when the selection changes: the selected pin keeps its name on show. */}
            <Tooltip
              key={isSelected ? "pinned" : "hover"}
              direction="top"
              className={`map-tip ${isSelected ? "sos-tip" : ""}`}
              offset={[0, -20]}
              permanent={isSelected}
            >
              <strong>{item.displayName}</strong> · {categoryLabels[item.category]}
            </Tooltip>
          </Marker>
        );
      })}
    </>
  );
}
