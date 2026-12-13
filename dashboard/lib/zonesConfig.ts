// Shared zone definitions. Coordinates are pixels on public/beachplease-2026.png
// (x to the right, y down). The zones are invisible on the map.
// The names are our reading of the site map, which has no legend: edit them freely.

export const MAP_IMAGE = "/beachplease-2026.png";
/** The same plan restyled as a night map (scripts/night-map.py): same pixels, same coordinates. */
export const MAP_IMAGE_DARK = "/map-dark.webp";
export const MAP_SIZE = 1254; // the image is square
export const CELL = 7; // side of one heatmap square, in map pixels
export const PEOPLE_PER_PIXEL = 0.15; // people per map pixel² when an area is 100% full
export const MAX_PER_SQUARE = PEOPLE_PER_PIXEL * CELL * CELL;
/** Estimated scale of the site map: the grounds are roughly 560 m across. */
export const METERS_PER_PIXEL = 0.45;
/** Door of the First Aid station (the red cross on the map), where medics set off from. */
export const FIRST_AID: [number, number] = [112, 505];

export type ZoneId =
  | "main-stage"
  | "second-stage"
  | "hype"
  | "stage-b"
  | "north-bar"
  | "south-bar"
  | "activities"
  | "funfair"
  | "smoking-area"
  | "first-aid"
  | "main-gate"
  | "exit-east"
  | "vip"
  | "southeast-gate";

export interface Zone {
  id: ZoneId;
  name: string;
  x0: number;
  y0: number;
  x1: number;
  y1: number;
}

const zone = (id: ZoneId, name: string, x0: number, y0: number, x1: number, y1: number): Zone => ({
  id, name, x0, y0, x1, y1,
});

export const ZONES: Zone[] = [
  zone("main-stage", "Main Stage", 170, 560, 510, 960),
  zone("second-stage", "Second Stage", 540, 830, 800, 1010),
  zone("hype", "Hype Tent", 825, 830, 1010, 1090),
  zone("stage-b", "Stage B", 860, 265, 1185, 405),
  zone("north-bar", "North Bar & Food Court", 630, 415, 1040, 600),
  zone("south-bar", "South Bar", 525, 590, 610, 810),
  zone("activities", "Activities Area", 290, 345, 620, 520),
  zone("funfair", "Zone F", 240, 160, 640, 310),
  zone("smoking-area", "Smoking Area", 130, 345, 275, 470),
  zone("first-aid", "First Aid Station", 32, 450, 215, 580),
  zone("main-gate", "Main Entrance / Exit Gate", 40, 95, 220, 320),
  zone("exit-east", "Emergency Exit East", 1085, 540, 1190, 690),
  zone("vip", "VIP", 35, 600, 160, 855),
  zone("southeast-gate", "South-East Gate", 1070, 1040, 1195, 1140),
];

/** Outline of the festival site; only squares inside it are coloured. */
export const SITE_OUTLINE: [number, number][] = [
  [30, 90], [250, 100], [450, 140], [650, 238], [900, 250], [1190, 250], [1200, 330], [1195, 600],
  [1150, 700], [1140, 1030], [1195, 1060], [1195, 1140], [1080, 1135], [850, 1125], [600, 1130],
  [450, 1145], [200, 1125], [60, 1095], [35, 950], [30, 300],
];

/** Map pixel → Leaflet coordinate (CRS.Simple has y pointing up). */
export const toLatLng = (x: number, y: number): [number, number] => [MAP_SIZE - y, x];
