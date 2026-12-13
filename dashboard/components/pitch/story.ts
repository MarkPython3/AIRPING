// The pitch, scene by scene. Visuals and layout are chosen by `id` and `layout`, never by
// position, so scenes can be reordered without the wrong picture landing behind the words.
//
// status: "real"    = built and shown working on two Android phones (chip: "Live demo")
//         "concept" = roadmap, not built (chip: "Concept")
//         null      = framing, no chip
// Every number is checkable in code: 4 hops (MeshCodec.DEFAULT_HOPS), the 2 s hold and the
// four SOS steps (SosProgress.kt). No market statistics are invented.
export type SceneStatus = "real" | "concept" | null;
export type SceneLayout = "hero" | "center" | "left" | "right" | "top" | "final";
export type SceneId = "signal" | "network" | "messages" | "sos" | "organizers" | "help" | "next" | "why" | "connected";

export type Scene = {
  id: SceneId;
  label: string;
  time: string;
  status: SceneStatus;
  layout: SceneLayout;
  eyebrow: string;
  title: string;
  body: string;
  note: string;
};

export const scenes: readonly Scene[] = [
  { id: "signal", label: "The problem", time: "15s", status: null, layout: "hero",
    eyebrow: "Festival connectivity",
    title: "A field full of phones.\nNot one bar.",
    body: "At peak crowd the network chokes. Messages stall, friends vanish, and the one call that matters can’t get out.",
    note: "" },
  { id: "network", label: "The mesh", time: "15s", status: "real", layout: "center",
    eyebrow: "The insight",
    title: "Every phone is a relay.",
    body: "AirPing links nearby phones over Bluetooth and Wi-Fi. A message hops phone to phone, up to four hops, and waits on the device until a path opens.",
    note: "No SIM. No router. No new hardware." },
  { id: "messages", label: "Offline chat", time: "15s", status: "real", layout: "left",
    eyebrow: "Offline chat",
    title: "Sent with\nzero bars.",
    body: "Tap Connect, your friend accepts, and the link is up. Festival HQ joins every phone by itself. Your message crosses the crowd, and a delivery receipt comes back the same way.",
    note: "Screens recreated from the Android app." },
  { id: "sos", label: "SOS", time: "15s", status: "real", layout: "right",
    eyebrow: "SOS",
    title: "Hold two seconds.\nHQ knows.",
    body: "Hold SOS and AirPing sends your name, what’s wrong and your battery level through the mesh to Festival HQ, the organizers’ phone.",
    note: "The sender needs no signal at all." },
  { id: "organizers", label: "Festival HQ", time: "15s", status: "real", layout: "top",
    eyebrow: "Organizer console",
    title: "One phone online.\nThe whole crowd covered.",
    body: "Only Festival HQ needs internet. Each SOS lands on the organizer dashboard in seconds, with a sound, a banner and a pin on the map.",
    note: "" },
  { id: "help", label: "Help on the way", time: "15s", status: "real", layout: "right",
    eyebrow: "The way back",
    title: "Help is coming.\nAnd they know it.",
    body: "Organizers tap Send help. Festival HQ relays it back through the mesh, and the phone moves from Sent to Organizers have it to Help on the way to Resolved.",
    note: "" },
  { id: "next", label: "What’s next", time: "10s", status: "concept", layout: "center",
    eyebrow: "Next on the mesh",
    title: "Then: find your people.",
    body: "Group chats for the whole crew. A compass that points to a friend. Meeting points that steer around the crush.",
    note: "" },
  { id: "why", label: "Why it scales", time: "10s", status: null, layout: "center",
    eyebrow: "Why it scales",
    title: "The bigger the crowd,\nthe better it works.",
    body: "Cell towers buckle under a crowd. A mesh gains paths from it. Nothing to rent or install: it can ship inside the festival app people already download.",
    note: "" },
  { id: "connected", label: "Get AirPing", time: "5s", status: null, layout: "final",
    eyebrow: "",
    title: "No signal.\nStill connected.",
    body: "Install it on two phones, open the dashboard, and run the SOS loop yourself.",
    note: "" },
];

export const sceneIndex = (id: SceneId) => scenes.findIndex((scene) => scene.id === id);

export const STEP = 1.85;
