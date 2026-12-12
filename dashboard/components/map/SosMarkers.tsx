"use client";
// Pulsing lights for open SOS alerts, and the medics' route to the selected one.
// Passed to the map through its `overlay` prop.
import L from "leaflet";
import { useEffect, useRef } from "react";
import { CircleMarker, Marker, Polyline, Tooltip, useMap } from "react-leaflet";
import type { ResponsePlan } from "@/lib/response";
import type { SosIncident } from "@/lib/sos/types";
import type { AlertSpot } from "@/lib/useAlertSpots";
import { toLatLng } from "@/lib/zonesConfig";
import { calm, fitSite, SITE_BOUNDS } from "./view";

const icon = (tone: "new" | "seen", selected: boolean) =>
  L.divIcon({
    className: `sos-pin sos-${tone}${selected ? " sos-selected" : ""}`,
    html: "<span></span><b>SOS</b>",
    iconSize: [34, 34],
  });

interface Props {
  incidents: SosIncident[]; // open alerts only
  spots: Record<string, AlertSpot>;
  selectedId: string | null;
  onSelect: (id: string) => void;
  plan?: ResponsePlan; // for the selected alert
  showRequest: number; // goes up each time Show is pressed
}

export default function SosMarkers({ incidents, spots, selectedId, onSelect, plan, showRequest }: Props) {
  const map = useMap();
  const spot = selectedId ? spots[selectedId] : undefined;
  const focused = useRef<string | null>(null);
  const shown = useRef(showRequest);

  // Show: close up on the person who sent the alert.
  useEffect(() => {
    if (shown.current === showRequest || !selectedId || !spot) return;
    shown.current = showRequest;
    focused.current = selectedId;
    map.flyTo(toLatLng(spot.x, spot.y), map.getBoundsZoom(SITE_BOUNDS) + 1.85, { animate: !calm(), duration: 0.8 });
  }, [map, selectedId, spot, showRequest]);

  // Fly to an alert when it is selected (new alerts are selected automatically), framing the
  // alert and the medics' way from First Aid; back to the whole site when it is closed.
  useEffect(() => {
    if (selectedId && spot && focused.current !== selectedId) {
      focused.current = selectedId;
      const maxZoom = map.getBoundsZoom(SITE_BOUNDS) + 1.5;
      if (plan) {
        const area = L.latLngBounds(plan.route.map(([x, y]) => toLatLng(x, y)));
        map.flyToBounds(area, { padding: [56, 56], maxZoom, animate: !calm(), duration: 0.8 });
      } else {
        map.flyTo(toLatLng(spot.x, spot.y), maxZoom - 0.5, { animate: !calm(), duration: 0.8 });
      }
    } else if (!selectedId && focused.current) {
      focused.current = null;
      fitSite(map);
    }
  }, [map, selectedId, spot, plan]);

  return (
    <>
      {plan && selectedId && (
        <>
          {/* Leaflet reads className only when the shape is created, so it is a prop, not a path option.
              A dark band under a green line keeps the route readable over the heatmap and the dots. */}
          <Polyline
            positions={plan.route.map(([x, y]) => toLatLng(x, y))}
            className="route-casing"
            pathOptions={{ weight: 8, lineCap: "round", lineJoin: "round" }}
            interactive={false}
          />
          <Polyline
            positions={plan.route.map(([x, y]) => toLatLng(x, y))}
            className="route-line"
            pathOptions={{ weight: 3.5, lineCap: "round", lineJoin: "round" }}
            interactive={false}
          />
          <CircleMarker
            center={toLatLng(...plan.route[0])}
            radius={5}
            className="route-start"
            pathOptions={{ weight: 2, fillOpacity: 1 }}
            interactive={false}
          />
        </>
      )}
      {incidents.map((item) => {
        const at = spots[item.id];
        if (!at) return null;
        return (
          <Marker
            key={item.id}
            position={toLatLng(at.x, at.y)}
            icon={icon(item.status === "BACKEND_RECEIVED" ? "new" : "seen", item.id === selectedId)}
            zIndexOffset={1000}
            eventHandlers={{ click: () => onSelect(item.id) }}
          >
            <Tooltip direction="top" className="map-tip" offset={[0, -14]}>
              <strong>{item.displayName}</strong> {at.label}
            </Tooltip>
          </Marker>
        );
      })}
    </>
  );
}
