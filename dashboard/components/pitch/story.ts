export const scenes = [
  { id: "signal", label: "The problem", time: "20s", eyebrow: "Off-grid communication", title: "Thousands of people.\nZero signal.", body: "The music gets louder. The network goes quiet. And the people you came with disappear into the crowd.", note: "" },
  { id: "network", label: "The network", time: "20s", eyebrow: "The mesh", title: "The crowd becomes the network.", body: "Nearby phones pass the message along. When a link drops, another nearby device can relay it.", note: "Delivery depends on the peers within reach." },
  { id: "messages", label: "Private messages", time: "15s", eyebrow: "Offline messaging", title: "Your messages\nfind a way.", body: "A message hops between nearby phones. When it arrives, a receipt can make the journey back.", note: "Real Android screens with a staged conversation." },
  { id: "groups", label: "Group chats", time: "15s", eyebrow: "Group chat concept", title: "Different stages. Same conversation.", body: "One message reaches the crew wherever their phones can find a path through the crowd.", note: "Group chat is planned." },
  { id: "compass", label: "Find my friend", time: "15s", eyebrow: "Compass concept", title: "Find your people.", body: "A compass could point toward a friend using coordinates shared over the mesh.", note: "Location exchange is a separate prototype. It requires permission and a usable fix." },
  { id: "meeting", label: "Meeting points", time: "15s", eyebrow: "Meeting point concept", title: "Meet smarter.", body: "Start at the midpoint. If it’s crowded, show the group a quieter place to regroup.", note: "Staged example. AIRPING has no meeting point recommendation algorithm yet." },
  { id: "sos", label: "Emergency SOS", time: "15s", eyebrow: "Emergency SOS", title: "When every\nsecond matters.", body: "The encrypted SOS path gives requests priority and can carry an organizer’s acknowledgement back.", note: "The Android screen uses a separate demo flow. SOS shares no location. Delivery is uncertain. Use emergency services when available." },
  { id: "organizers", label: "Organizer dashboard", time: "15s", eyebrow: "", title: "See the crowd. Make the call.", body: "Watch crowd density, check busy zones, and respond to incidents.", note: "" },
  { id: "connected", label: "AIRPING", time: "5s", eyebrow: "", title: "No signal.\nStill connected.", body: "The crowd becomes the network.", note: "" },
] as const;

export const STEP = 1.85;
