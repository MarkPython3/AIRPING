# AirPing

**Live: https://airping1.vercel.app** · [Dashboard](https://airping1.vercel.app/dashboard) · [Download the Android app (APK)](https://airping1.vercel.app/airping.apk)

No signal at a festival? Phones pass messages to each other over Bluetooth. An SOS hops phone to phone until it reaches the organizers, and shows up on their dashboard.

## Try it

1. Install the APK on two or more Android phones.
2. Name one phone **Festival HQ** and keep its internet on. It's the organizers' phone.
3. Open AirPing on all of them. They connect by themselves within a few seconds.
4. On another phone, hold **SOS** for 2 seconds.
5. The alert appears on the [dashboard](https://airping1.vercel.app/dashboard). Press **Send help**, then **Mark resolved**: the phone sees each step.

Normal chat works the same way, phone to phone, without internet.

## Repo

- `app/`: Android app (Kotlin, Jetpack Compose, Nearby Connections)
- `dashboard/`: website, pitch and organizer dashboard (Next.js), deployed on Vercel

Run the website locally: `cd dashboard && npm install && npm run dev`, then open http://localhost:3000.
