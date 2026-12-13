# AirPing

**Live: https://airping1.vercel.app** · [Dashboard](https://airping1.vercel.app/dashboard) · [Download the Android app (APK)](https://airping1.vercel.app/airping.apk)

No signal at a festival? Phones pass messages to each other over Bluetooth and Wi-Fi. An SOS hops phone to phone until it reaches the organizers, and shows up on their dashboard.

![The organizer dashboard: messages hop phone to phone across the crowd (green) and an SOS hops to Festival HQ (red). Crowd and chat traffic are simulated; SOS alerts are real.](docs/media/dashboard-mesh.gif)

No phones at hand? [Try the SOS loop in the browser](https://airping1.vercel.app/#try) (a local simulation, nothing is sent).

## Try it

1. Install the APK on two or more Android phones.
2. Name one phone **Festival HQ** and keep its internet on. It's the organizers' phone.
3. Open AirPing on all of them and keep it on screen. Festival HQ connects to each phone by itself within a few seconds; two participants connect only when one taps Connect and the other accepts. The other phones need no internet.
4. On another phone, hold **SOS** for 2 seconds.
5. The alert appears on the [dashboard](https://airping1.vercel.app/dashboard). Press **Send help**, then **Mark resolved**: the phone shows each step (Sent, Organizers have it, Help on the way, Resolved).

Normal chat works the same way, phone to phone, without internet.

## Repo

- `app/`: Android app (Kotlin, Jetpack Compose, Nearby Connections)
- `dashboard/`: website, pitch and organizer dashboard (Next.js), deployed on Vercel

Run the website locally: `cd dashboard && npm install && npm run dev`, then open http://localhost:3000.

Presenting? The three-minute stage script, fallback and jury Q&A are in [docs/PITCH.md](docs/PITCH.md).
