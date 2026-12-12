# AIRPING 🚨

Proiect **Hackstage**: mesagerie offline pentru festivaluri + dashboard pentru organizatori.

| Folder | Ce e |
|---|---|
| `app/` | Aplicația Android AirPing (Kotlin + Jetpack Compose): mesaje offline prin mesh Nearby Connections. |
| `dashboard/` | Dashboard web pentru organizatori: hartă live cu oameni (date simulate) și cereri **SOS**. |

## Dashboard

Fără bază de date: totul e simulat în memorie.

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
| **2 — SOS** 🚨 | listă SOS, detalii, rezolvare, API | `components/sos/*`, `app/api/sos/route.ts`, partea de SOS din `lib/mock.ts` |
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
