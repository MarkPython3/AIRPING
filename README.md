# AIRPING 🚨

Dashboard pentru **Hackstage**: hartă live cu oameni (date fake) și cereri **SOS**.
Fără bază de date: totul e simulat în memorie.

## Rulare locală (demo cu SOS)

```bash
cd dashboard
npm install
node scripts/provision-sos.mjs GATEWAY_DEVICE_UUID .airping/rehearsal   # o singură dată
npm run demo        # versiunea optimizată, pentru prezentare (o construiește singur dacă e nevoie)
```
Deschide https://localhost:3443/dashboard. Nu există autentificare: dashboard-ul răspunde doar pe acest calculator.
Pentru dezvoltare (se reîncarcă la fiecare modificare): `node scripts/run-sos-dev.mjs .airping/rehearsal`.

Repetiție fără telefon: `node scripts/fake-sos.mjs .airping/rehearsal`.

## Ce arată dashboard-ul
- **Mod întunecat** implicit; butonul soare/lună din antet (sau tasta T) trece pe modul luminos și ține minte alegerea.
- **Harta Beach Please! 2026** (`public/beachplease-2026.png`) cu un **heatmap** fin (pătrate de 7 px) de la albastru (gol) la roșu (aglomerat) și un strat **People** cu câte un punct pentru fiecare dintre cei 30.000 de oameni simulați. Ambele straturi se pornesc și se opresc din antet.
- **Simularea mulțimii** (`lib/simulation.ts`) nu mai depinde de artiști: fiecare scenă atrage mai mulți sau mai puțini oameni în funcție de ora din noapte (`lib/night.ts`). Grupuri mici vin seara și pleacă spre dimineață, merg pe alei (`lib/paths.ts`), încetinesc în aglomerație și se strâng în fața scenei. Cifrele sunt inventate.
- **Bara nopții** sub hartă: câți oameni sunt așteptați de la 16:00 la 06:00, vârful, ora curentă; trage de ea ca să sari la altă oră.
- **Zone** ordonate de la cea mai aglomerată la cea mai puțin aglomerată, cu prag reglabil. Click pe o zonă o mărește pe hartă; încă un click revine la toată harta.
- **SOS**: o alertă de pe telefon aprinde un punct ales la întâmplare în mulțime (poziție simulată, telefonul nu trimite locația). Alerta nouă se deschide singură, harta zboară la ea și desenează **traseul medicilor** de la Prim Ajutor, cu distanța, timpul estimat prin mulțime și câți oameni sunt pe o rază de 15 m (`lib/response.ts`; scara hărții e estimată).
- **Scurtături**: Space pauză · H heatmap · P oameni · F toată harta · 1/2/5 viteză (1x = timp real, oamenii merg cu ~0,7–1,4 m/s) · T temă · Esc închide.

## Stack
- **Next.js + TypeScript + Tailwind**: pagini și API în același proiect
- **Leaflet / react-leaflet** + canvas pentru heatmap și puncte

## Cine ce face 👥

| Persoană | Zonă | Fișiere |
|---|---|---|
| **1 — Harta** 🗺️ | heatmap, puncte, mișcarea mulțimii | `components/map/*`, `lib/simulation.ts`, `lib/night.ts`, `lib/paths.ts` |
| **2 — SOS** 🚨 | listă SOS, detalii, rezolvare, API | `components/sos/*`, `app/api/sos/route.ts`, partea de SOS din `lib/mock.ts` |
| **3 — UI & Deploy** 📊 | statistici, header, layout, hero page, Vercel | `components/layout/*`, `app/layout.tsx`, `app/page.tsx` |

Fiecare fișier are un bloc `TODO (Persoana X)` cu idei de îmbunătățire.

**Fișiere comune** (se modifică doar după ce vorbiți toți): `lib/types.ts`, `lib/useDashboardData.ts`, `app/dashboard/page.tsx`.

### Flux Git
```bash
git checkout -b harta      # sau: sos / ui
# ... lucrezi ...
git add . && git commit -m "ce ai făcut"
git push -u origin harta
# apoi deschizi Pull Request în main pe GitHub
```

## API pentru telefon

```bash
curl -X POST https://<link-vercel>/api/sos \
  -H 'content-type: application/json' \
  -d '{"personId":"p-1","lat":44.43,"lng":26.1,"message":"Ajutor!"}'
```

## Deploy pe Vercel (gratis)
1. vercel.com → **Add New → Project** → importă repo-ul `AIRPING`
2. **Root Directory**: `dashboard`
3. **Deploy**. Fiecare push pe `main` face deploy automat.



/////////////////////////////////////////////////////////////

Act as a senior frontend engineer and UI/UX designer. Build a complete, interactive web dashboard for festival organizers as part of **AirPing**—an off-grid festival communication and crowd-monitoring system where attendees' phones form a Bluetooth Low Energy (BLE) mesh network, hopping messages and telemetry from phone to phone without Wi-Fi or cellular service until the data reaches the organizers' central command dashboard.

### Tech Stack
| Area | Choice | Why |
|---|---|---|
| Framework | **Next.js 15 (App Router) + TypeScript** | Pages and API in the same project, native deployment on Vercel |
| Styling | **Tailwind CSS** + simple components (shadcn/ui optional), **Lucide** icons | Fast, looks good |
| Map | **Leaflet + react-leaflet** with dark CARTO / OpenStreetMap tiles (keep the attribution visible) | Free, no API key |
| Fake data | Local generator (`lib/mock.ts`) with random people around a city (e.g. Bucharest) | No database |

**Internet access:** The dashboard runs online and may load map tiles and other resources from the internet; it does not need to work offline. The off-grid part of AirPing is the attendees' BLE mesh network.

### Execution Plan
1. **Build the Dashboard Foundation:** Architect a clean, modular Next.js 15 (App Router) application in TypeScript (using Tailwind CSS and Lucide icons) with well-structured state management so real Bluetooth mesh gateway data—and a teammate's separately developed SOS module—can be integrated cleanly later.
2. **Implement & Run the Crowd Simulation:** Once the map, zone status panel, and reserved layout structure are built, implement and immediately run a realistic live crowd simulation engine (detailed in Section 4) so the dashboard actively demonstrates shifting crowd heatmaps and threshold alerts out of the box.

---

### Core Dashboard Requirements

#### 1. Interactive Festival Map & Crowd Heatmap Overlay
* Render a detailed, top-down visual map of the festival grounds using **Leaflet + react-leaflet** on dark CARTO / OpenStreetMap tiles, placed at a location in a city (e.g. Bucharest), and divided into distinct, clickable zones drawn as shapes on the map:
  * **Main Stage** (high capacity)
  * **Second Stage / Tent**
  * **North Bar & Food Court**
  * **South Bar**
  * **First Aid Station**
  * **Smoking Area**
  * **Main Entrance / Exit Gate**
  * **Emergency Exit East**
* Overlay a dynamic **heatmap color layer** onto each zone that smoothly transitions based on real-time crowd density (e.g., emerald/green for low, amber/yellow for moderate, crimson/red for high density).
* Display zone labels and live headcount/capacity percentages inside each zone on the map.
* **Map Extensibility:** Structure the map component with clean zone coordinate data (latitude/longitude) and an optional overlay layer prop so map pins can be mounted onto zones during a later merge without refactoring the map rendering logic.

#### 2. Zone Status Overview Panel (Quick-Glance Monitor)
* Provide a dedicated panel listing all festival zones so organizers can assess crowd levels without reading the map.
* Display each zone's name, current crowd count, capacity percentage, and a high-contrast status badge: **`OK`** or **`CROWDED`**.
* Automatically compute the **`CROWDED`** label whenever a zone's simulated crowd number crosses a defined threshold (e.g., 75% of zone capacity). Include a threshold control slider so organizers can adjust crowding sensitivity in real time.

#### 3. Reserved Space for Upcoming SOS Module (Do Not Build)
* **Important Scope Note:** Do **not** implement any SOS functionality: no SOS alerts feed, SOS buttons, SOS simulation logic, SOS API routes, or SOS data types. Only leave an empty space where it can be added later—another developer is building the SOS module separately, and we will merge it into this dashboard later.
* **Reserve the Layout Slot:** Design the dashboard's main grid layout so there is a dedicated, well-proportioned empty panel/column slot (e.g., a clean, subtle placeholder container labeled *"SOS Alerts Module — Reserved for Integration"*) alongside the Zone Status Overview and Festival Map. This ensures the layout will not break or require CSS restructuring when the SOS component is dropped in later.
#### 4. Live Crowd Simulation Engine (`#` Simulation Task)
* Build a simulation engine that runs automatically on load and updates every 2–3 seconds.
* **Local Data Generator:** Put the fake data in `lib/mock.ts`: random people with positions around the festival location. Each zone's headcount is calculated from the people inside it. No database.
* **Realistic Crowd Movement:** Generate time-varying crowd numbers per zone that shift organically (e.g., crowds gradually migrating from the Bars and Smoking Area toward the Main Stage as a headliner set approaches, causing heatmap colors and `OK` / `CROWDED` statuses to update dynamically).
* **Mandatory Transparency Badge:** Display a prominent, clearly visible **`Simulated data`** badge in the top navigation bar and inside every data-driven panel (Map Heatmap and Zone Overview) wherever simulated metrics are shown.
* Include lightweight simulation controls in the header: **Pause / Resume Simulation** and **Simulation Speed (1x / 2x / 5x)**.

---

### Design & Code Quality Guidelines
* Use a dark-mode "Command Center" aesthetic suitable for outdoor festival operations (high contrast, crisp typography, clear color semantics).
* Keep the data layer cleanly separated from the UI components (e.g., a dedicated `useFestivalSimulation` hook, the `lib/mock.ts` generator, and a shared `zonesConfig` file with zone IDs, capacities, and coordinates) so both the real BLE mesh feed and your teammate's SOS module can share the exact same zone definitions when merged.
* The project must be ready to deploy on Vercel.
