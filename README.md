# AIRPING 🚨

Proiect **Hackstage**: mesagerie offline pentru festivaluri + dashboard pentru organizatori.

| Folder | Ce e |
|---|---|
| `app/` | Aplicația Android AirPing (Kotlin + Jetpack Compose): mesaje offline prin mesh Nearby Connections. |
| `dashboard/` | Dashboard web pentru organizatori: hartă live cu oameni (date simulate) și cereri SOS primite de la gateway. |

## Dashboard

Pozițiile pentru demonstrație sunt simulate. Incidentele SOS sunt stocate în SQLite. [Configurarea SOS și testarea pe telefoane](app/docs/SOS.md).

## Rulare locală

```bash
cd dashboard
npm install
npm run dev
```
Deschide http://localhost:3000/dashboard

## Stack
- **Next.js + TypeScript + Tailwind**: pagini și API în același proiect
- **Leaflet / react-leaflet** + tile-uri CARTO (gratis, fără API key)
- **Vercel** pentru hosting gratuit

## Cine ce face 👥

| Persoană | Zonă | Fișiere |
|---|---|---|
| **1 — Harta** 🗺️ | markere, mișcare oameni, zoom, legendă | `components/map/*`, partea de oameni din `lib/mock.ts` |
| **2 — SOS** 🚨 | listă SOS, detalii, rezolvare, API | `components/sos/*`, `app/api/sos/*`, `lib/sos/*` |
| **3 — UI & Deploy** 📊 | statistici, header, layout, hero page, Vercel | `components/stats/*`, `components/layout/*`, `app/layout.tsx`, `app/page.tsx` |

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

## API SOS

Documentația [fluxului SOS](app/docs/SOS.md) descrie autentificarea, gateway-ul și API-ul. Participanții trimit alertele prin Nearby. Gateway-ul comunică cu serverul prin HTTPS.

## Găzduire

Funcționalitatea SOS necesită o instanță Next.js cu stocare SQLite persistentă. Instrucțiunile de dezvoltare sunt în [ghidul SOS](app/docs/SOS.md).
