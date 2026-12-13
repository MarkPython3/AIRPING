# AirPing: the three-minute pitch

One idea, shown live: **a phone with no signal gets an SOS to the organizers, and help comes back.**
Everything on stage is the real app on real phones, plus the hosted site at https://airping1.vercel.app.

## Before you go on (10 minutes)

| Item | State |
|---|---|
| Phone A, **Festival HQ** | AirPing open, profile name exactly `Festival HQ`, mobile data or Wi-Fi **on**. This is the only phone that needs internet. Keep the screen on. |
| Phone B, participant | AirPing open, any name (for example `Mara`). Turn **mobile data and Wi-Fi internet off** (airplane mode, then Bluetooth back on). Keep the screen on. |
| Laptop | https://airping1.vercel.app/dashboard full screen, sound armed (click the header's sound chip once). A second tab on https://airping1.vercel.app (the pitch). |
| Check | Phone B shows Festival HQ under Nearby. Send one chat message B to A and see Delivered. If an old alert is still open, use **Incidents ··· > Reset demo** on the dashboard. |

Keep both phone screens on for the whole demo: the downloadable build relays while AirPing is on screen.

## The script

| Clock | Show | Say |
|---|---|---|
| 0:00 | Pitch tab, opening scene | "Every big festival has the same moment. Tens of thousands of phones in one field, and not one bar. Messages stall, friends vanish, and the one call that matters can't get out." |
| 0:20 | Scroll to **Every phone is a relay** | "AirPing turns the crowd into the network. Phones link to the phones around them over Bluetooth and Wi-Fi, and a message hops phone to phone, up to four hops, until it gets where it's going. No SIM, no router, no new hardware." |
| 0:40 | Hold up phone B: airplane icon visible | "This phone has no internet at all. Watch." |
| 0:45 | Phone B: hold **SOS** for two seconds | "Two seconds. It sends who I am, what's wrong and my battery, phone to phone, to Festival HQ, the organizers' phone." Phone B shows SOS active. |
| 0:55 | Point at phone A, then the laptop | "Festival HQ is the only phone online. It hands the alert to the dashboard." The banner, the sound and the pin appear. "Organizers see it in seconds." |
| 1:10 | Dashboard: press **Send help** | "One tap. That goes back the same way: dashboard, Festival HQ, through the mesh." Phone B moves to **Help on the way**. "And the person knows help is coming. That's the part nobody has today." |
| 1:30 | Dashboard: press **Mark resolved** | Phone B shows **Resolved**. "Closed loop. Sent, organizers have it, help on the way, resolved." |
| 1:45 | Phone B: open a chat, send a message to A | "The same mesh carries ordinary chat. Find your friends with zero bars." Delivered appears. |
| 2:05 | Pitch tab: **The bigger the crowd** | "Cell towers buckle under a crowd. A mesh gets stronger with one: every extra phone is another path. There's nothing to rent or install; it can ship inside the festival app people already download." |
| 2:25 | Pitch tab: **What's next** (marked Concept) | "Next: group chats for your crew, a compass to a friend, meeting points away from the crush. Those are concepts; what you just saw is built." |
| 2:40 | Final scene, QR on screen | "It's live now. Scan the code, install it on two phones, open the dashboard and run the loop yourself. AirPing. No signal. Still connected." |
| 3:00 | Stop | |

Spare seconds go to the live loop, never to slides.

## If the radios misbehave

Do not debug on stage. Say one line and switch:

> "Radios in a room full of laptops can be moody, so here is the same loop in the browser."

1. Open https://airping1.vercel.app/#try (or click **Try SOS** in the header).
2. Hold the SOS button for two seconds. The alert hops to Festival HQ and lands on the mini console.
3. Click **Send help**, then **Mark resolved**. The phone on the left follows each step.

It is a local simulation of the same flow (it says so on the page) and never touches the live demo channel. Then continue from 2:05.

If only the dashboard is slow, keep talking over the phone: phone B still shows each step.

## Jury Q&A

**What data leaves the phone?** The display name, the SOS type (Medical, Security, Other) and the battery level. No location, no contacts, no phone number. Only Festival HQ talks to the internet.

**So how is there a pin on the map?** The pin is a simulated spot so organizers can see the workflow; the dashboard labels it "simulated". The phone sends no position. Locating people is future work and needs consent.

**Is it private?** Each radio link uses Google Nearby Connections, which encrypts the connection. Messages are not end-to-end encrypted in this build, and the demo hand-off from Festival HQ to the dashboard uses a public ntfy topic. That is a hackathon shortcut, not a production design.

**Why ntfy?** It let us connect the organizer phone to a hosted dashboard with no accounts, keys or server to run, so any juror can open the dashboard. A real event would put an authenticated organizer backend in its place; the phone side doesn't change.

**How do phones connect?** Festival HQ connects to every phone nearby by itself, so anyone can reach the organizers without a tap. Two participants connect only when one taps Connect and the other accepts.

**Range and hops?** Each hop is phone-to-phone radio range, typically tens of metres over Bluetooth and Wi-Fi. A message may take up to four hops by default, and an undelivered message waits on the device for up to 15 minutes while a path opens. We have tested this on two Android phones in a room, not across a festival field.

**Battery?** We have not measured battery drain yet. Discovery and connections run while the app is on screen; measuring and tuning that is on the list before any real event.

**Does it scale?** A denser crowd means more paths, which is the point of a mesh. What we have not proven: behaviour with hundreds of phones, airtime limits and flooding control at that size. That is the next test.

**iPhone?** Android today. Nearby Connections is Android-first; an iOS version would need its own transport.

**What is real and what is concept?** Real and shown live: mesh chat with delivery receipts, the two-second SOS, Festival HQ relaying to the dashboard, and Send help / Mark resolved coming back to the phone. Concept, and marked as such on the site: group chats, the friend compass, meeting points. The dashboard's crowd heatmap and the message traffic animated on its map are simulated data; the SOS alerts on it are real.

## Run the site locally

```bash
cd dashboard
npm ci
npm run dev
```

Open http://localhost:3000 (pitch), /dashboard (organizer console), /#try (browser SOS loop).
