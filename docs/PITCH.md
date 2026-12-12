# AIRPING: three-minute presentation

## Run the website

Requires Node.js 24 or newer. From the repository root:

```bash
cd dashboard
npm ci
npm run build
npm run start -- --hostname 127.0.0.1 --port 3000
```

Open http://127.0.0.1:3000. Use fullscreen at 1920×1080 or 1280×720. The landing serves its artwork and scroll-scrubbed opening locally. The organizer console retains its existing public demo feed.

To switch versions, stop the server at the terminal, then from the repository root run `git switch backup/landing-v1` for V1 or `git switch feat/cinematic-landing-v2` for V2. Repeat the launch commands above. To compare both at once, use two checkouts:

```bash
git fetch origin
git worktree add --detach ../AIRPING-v1 origin/backup/landing-v1
(cd ../AIRPING-v1/dashboard && npm ci && npm run dev -- --hostname 127.0.0.1 --port 3001)
# In another terminal, with the original checkout on feat/cinematic-landing-v2:
cd dashboard
npm run dev -- --hostname 127.0.0.1 --port 3000
```

Open V1 on port 3001 and V2 on port 3000.

For development: `npm run dev -- --hostname 127.0.0.1`. Existing HTTPS gateway rehearsal: `npm run demo` (requires the existing local provisioning described in `handoffs/sos.md`). Do not change or publish provisioning to present the landing page.

## Presenter controls

- Scroll at your own pace. V2 uses 1.85 viewport heights between chapter centers, about 65% more travel than V1. Each feature has the same travel and a readable hold around its anchor. Small gestures ease the visual playhead, and the chapter keys jump directly.
- Right arrow / Page Down: next chapter. Left arrow / Page Up: previous. Home: opening. End: final reveal. These keys leave focused links and controls alone.
- The right-hand chapter rail jumps directly to a feature. The top “Get connected” link skips to the two final actions. Tab first reaches a skip link.
- The page preserves anchor links and browser history. Reloading a chapter link returns to that chapter.
- Reduced-motion preference replaces the pinned experience with nine readable stacked sections and a static network. No required animation.
- Set browser zoom before rehearsal. Keep the pointer away from the chapter rail during delivery. Practice scrolling through each 15-second feature so packets traverse the full route; keyboard jumps are a reliable fallback.

## Timed speaking script

The scroll portion is **135 seconds**. All six features receive **15 seconds each**. Leave **45 seconds** for the real console. Timings are a rehearsal guide, never a timer enforced by the website. Speak naturally and leave small pauses for the visuals.

| Clock | Chapter | Speaking script / cue |
|---|---|---|
| 0:00–0:20 | Problem | “You come to a festival with your friends. One set later, you are in different parts of the crowd. You try to send a message, but everybody is competing for the same connection. The phones are there. The infrastructure is the bottleneck.” Let the opening camera move through the crowd as you scroll into the illuminated mesh. |
| 0:20–0:40 | Mesh | “AIRPING starts with the devices already around you. Nearby phones connect and relay messages. As people move, new forwarding opportunities appear. Watch this connection disappear and another relay take over. Nobody needs participant internet, though delivery still depends on the peers that become available.” Scroll through the alternative path. |
| 0:40–0:55 | Private messages | “This is our actual Android chat interface. A message can travel through intermediate devices, and a receipt can come back. We show the relay journey here so you can understand what happens beyond the send button.” Watch Mara’s Android screen send and Ioana’s receive the same message. Continue the scroll to bring the receipt back. |
| 0:55–1:10 | Group chats | “Our next step is to take that same idea from two friends to the whole crew. One message, multiple people, even across different stages. This group experience is a product concept, not a feature we are claiming is finished.” Watch the three branches reach the main stage, food court and gate. |
| 1:10–1:25 | Find my friend | “We also want to turn finding a friend into a direction, rather than another conversation. Location exchange has a separate prototype. The compass you see is our proposed interface; it still needs integration, location permission and a usable position fix.” Follow the rotating direction. |
| 1:25–1:40 | Meeting points | “Once we have positions and crowd conditions together, coordination becomes more interesting. Could we suggest a better place to meet, then guide everyone toward it? This visualization explains the idea. The recommendation algorithm is future work, not an optimization guarantee.” Start at the geometric midpoint. Scroll through the staged crowd hotspot, shifted meeting point and direction arrows. |
| 1:40–1:55 | SOS | “For help, our code includes an encrypted priority SOS pipeline through a gateway to persistent organizer incidents, with acknowledgements. The latest phone screen currently uses the simpler demo flow. Neither sends SOS location or guarantees delivery; this supplements emergency services.” Follow the priority packet to the organizer and the white acknowledgement back. |
| 1:55–2:10 | Organizers | “For organizers, the other side is visibility: participant distribution, crowd density, busy zones and incident management. This is the actual console with clearly simulated crowd data. Let’s finish by opening the working product, rather than another slide.” Scroll through zones, heatmap and the staged SOS action panel. |
| 2:10–2:15 | Reveal | “AIRPING. No signal. Still connected. The crowd becomes the network.” Let the participants form the Android mark, then scroll through the signal pulse to reveal both buttons. |
| 2:15–3:00 | Live product | Click **Organizer Login**, then **Open local organizer console**. “This version runs on the event computer; account sign-in is not implemented. The crowd data is simulated. Here are the zones and density controls. I can isolate a zone, adjust the congestion threshold, and change the map layers. If a rehearsal SOS has arrived, here are its receipt and management actions. The map position is simulated, because the phone sends no SOS location.” Demonstrate a rehearsed existing incident only; do not activate a real emergency or promise a live physical mesh round trip. Finish by 3:00. |

## Verified product boundaries

V2 was branched from the exact V1 snapshot at `5d50a1a`. It includes teammate integration through `origin/integration/design-sos` at `fa8054c`, including Festival HQ, the demo SOS list updates and the Nearby list fix. Location coordinate exchange remains on its separate prototype branch.

| Surface | Evidence and presentation treatment |
|---|---|
| Identity | `app/app/src/main/java/com/airping/app/ui/theme/{Color,Theme,Type}.kt`, Android launcher vector, dashboard `app/globals.css`. Black/white surfaces, system typography, hairlines, rounded controls, signal green. The official two-arc/one-dot mark is recreated from its existing geometry, not generated. |
| Messaging | Real `ChatContent` rendered by the existing Robolectric screenshot fixture. Demonstration messages, no user data. Mesh router and receipt implementation preserved. Radio transport uses Google Nearby; do not describe the website animation as BLE performance telemetry. |
| Group conversations | No group-chat UI or group conversation model found on the inspected branches. Labeled concept. Broadcast on the separate location branch is not a shipped group-chat experience. |
| Compass | Separate branch adds coordinate requests and updates; it does not supply a compass screen. The landing compass points toward a moving illustrative friend, but is labeled concept. No distance or navigation capability is claimed. |
| Meeting points | No participant meeting-point algorithm found. The dashboard's `lib/response.ts` concerns organizer response planning, not friend meeting-point optimization. The spatial/density sequence is explicitly a concept, with no claimed congestion guarantee. |
| SOS | Encrypted service, priority routing, gateway authentication, durable API storage and acknowledgement code remain unchanged. Newest `SosScreen` calls `sendSos`, routing chat-form demo SOS to the organizer phone and a public demo feed. It does not currently call the separate encrypted `activateSos` path. The pitch describes this distinction. Neither pipeline contains SOS location. Existing dashboard random SOS positions/medic routes are simulated; never identify them as phone positions. |
| Organizer access | Latest integration explicitly removed account sign-in. `/organizer-login` honestly explains local access and links to the existing console only on loopback hosts. `/dashboard` and `/sos-live.html` redirect public hosts; existing API host/gateway checks remain. This is not new authentication. Bind the console to loopback; host checks are not a replacement for authentication or a trusted reverse-proxy policy. Remote organizer sessions require future implementation. |
| Android download | No GitHub APK release was available. No local debug APK is published. Both final CTAs navigate, but download currently opens a truthful release-pending page. Configure an audited HTTPS release URL as below to enable delivery. |

## Android release integration

Set `AIRPING_ANDROID_DOWNLOAD_URL` in the server/build environment to an HTTPS release asset or the project's legitimate Android distribution page. For example, use the actual GitHub Release asset URL **after** it exists. Rebuild the website after changing this variable, because the landing and download pages may be statically rendered. Embedded URL credentials and unsafe schemes are rejected.

Do not commit the environment file, an APK with test provisioning, signing keys or credentials. Verify the release artifact, its permissions and secret contents before configuring it. No fake `.apk` link, disabled fake download, or guessed Release URL is shipped.

## Creative assets and reproducibility

V2 reuses the three V1 Higgsfield stills and adds one four-second Kling 3.0 Turbo shot based on the V1 crowd still. V2 consumed **6 existing credits**, leaving **268**. Seedance declined the request because the workspace is on Starter and charged zero credits.

- `public/pitch/v2/festival-*.webp` contains the scene as local still frames. The scroll position chooses the frame in either direction.
- The presentation uses real Android sending, receiving, delivered and SOS UI rendered by the Compose screenshot fixture. The chat crops remove unused white space. From `app/`, run `gradle :app:testDebugUnitTest -Pscreenshots --tests '*ScreenshotTest.pitch*'` to render the fixtures.
- The console image combines the actual map in an alert-free snapshot and the actual SOS actions pane with one synthetic incident. The crowd is simulated. The image contains no real participant data or SOS map location.
- Canvas draws the mesh, reroute, packets, compass, staged meeting point, SOS pipeline and Android mark. The canvas redraws on scroll and resize. In reduced motion, the story reads as stacked sections with a still opening.

## Validation

V2 frontend checks cover desktop, laptop and mobile layouts, chapter keys, short wheel gestures, reverse scroll, reduced motion, both CTA destinations and public-host console redirects. The production build includes TypeScript verification. No Android mesh or backend regression suite was run for these presentation changes.

From `dashboard/`, run:

```bash
npm run build
# Optional install for the browser check
npm install --no-save --package-lock=false playwright
AIRPING_BROWSER=/usr/bin/google-chrome node scripts/check-pitch.cjs
```

The browser checker defaults to http://127.0.0.1:3000; set `AIRPING_PITCH_ORIGIN` for another local port. Run without a configured APK URL to exercise the pending-release fallback. `AIRPING_PLAYWRIGHT_MODULE` supports a preinstalled Playwright module path. Review screenshots are written to `/tmp`, not the repository.

## Publication

V1 is preserved on `backup/landing-v1` and the original `feat/cinematic-landing` branch. V2 is published separately on `feat/cinematic-landing-v2`. Both pull requests target `main`. The V2 branch also includes the teammate integration history described above.
