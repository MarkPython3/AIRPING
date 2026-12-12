// Shared map view helpers (client only: imported by the map components).
import L from "leaflet";
import { MAP_SIZE } from "@/lib/zonesConfig";

export const SITE_BOUNDS = L.latLngBounds([0, 0], [MAP_SIZE, MAP_SIZE]);

/** Dispatched on window to fit the whole site in view (button and the F key). */
export const FIT_EVENT = "airping:fit-map";

export const calm = () => window.matchMedia("(prefers-reduced-motion: reduce)").matches;

export function fitSite(map: L.Map) {
  map.flyToBounds(SITE_BOUNDS, { animate: !calm(), duration: 0.6 });
}
