# AIRPING: three-minute presentation

## Run the website

Requires Node.js 24 or newer. From the repository root:

```bash
cd dashboard
npm ci
npm run build
npm run start -- --hostname 127.0.0.1 --port 3000
```

Open http://127.0.0.1:3000. Use a fullscreen browser at 1440×900 or 1280×720. The landing page uses local optimized images and code-driven Canvas; it needs no generation API, external fonts, videos, audio or live participant data. The operational dashboard retains its existing public demo-feed network dependency.

For development: `npm run dev -- --hostname 127.0.0.1`. Existing HTTPS gateway rehearsal: `npm run demo` (requires the existing local provisioning described in `handoffs/sos.md`). Do not change or publish provisioning to present the landing page.

## Presenter controls

- Scroll normally for packets, network formation and reversible transitions. No wheel interception, autoplay or scroll lock.
- Right arrow / Page Down: next chapter. Left arrow / Page Up: previous. Home: opening. End: final reveal. These keys leave focused links and controls alone.
- The right-hand chapter rail jumps directly to a feature. The top “Get connected” link skips to the two final actions. Tab first reaches a skip link.
- The page preserves anchor links and browser history. Reloading a chapter link returns to that chapter.
- Reduced-motion preference replaces the pinned experience with nine readable stacked sections and a static network. No required animation.
- Set browser zoom before rehearsal. Keep the pointer away from the chapter rail during delivery. Practice scrolling through each 15-second feature so packets traverse the full route; keyboard jumps are a reliable fallback.

## Timed speaking script

The scroll portion is **135 seconds**. All six features receive **15 seconds each**. Leave **45 seconds** for the real console. Timings are a rehearsal guide, never a timer enforced by the website. Speak naturally and leave small pauses for the visuals.

| Clock | Chapter | Speaking script / cue |
|---|---|---|
| 0:00–0:20 | Problem | “You come to a festival with your friends. One set later, you are in different parts of the crowd. You try to send a message, but everybody is competing for the same connection. The phones are there. The infrastructure is the bottleneck.” Slowly scroll from crowd to isolated participants. |
| 0:20–0:40 | Mesh | “AIRPING starts with the devices already around you. Nearby phones connect and relay messages. As people move, new forwarding opportunities appear. Watch this connection disappear and another relay take over. Nobody needs participant internet, though delivery still depends on the peers that become available.” Scroll through the alternative path. |
| 0:40–0:55 | Private messages | “This is our actual Android chat interface. A message can travel through intermediate devices, and a receipt can come back. We show the relay journey here so you can understand what happens beyond the send button.” Scroll packet out and receipt back. |
| 0:55–1:10 | Group chats | “Our next step is to take that same idea from two friends to the whole crew. One message, multiple people, even across different stages. This group experience is a product concept, not a feature we are claiming is finished.” Let the packet branch to group members. |
| 1:10–1:25 | Find my friend | “We also want to turn finding a friend into a direction, rather than another conversation. Location exchange has a separate prototype. The compass you see is our proposed interface; it still needs integration, location permission and a usable position fix.” Follow the rotating direction. |
| 1:25–1:40 | Meeting points | “Once we have positions and crowd conditions together, coordination becomes more interesting. Could we suggest a better place to meet, then guide everyone toward it? This visualization explains the idea. The recommendation algorithm is future work, not an optimization guarantee.” Reveal density, contributions, meeting point and direction arrows. |
| 1:40–1:55 | SOS | “For help, our code includes an encrypted priority SOS pipeline through a gateway to persistent organizer incidents, with acknowledgements. The latest phone screen currently uses the simpler demo flow. Neither sends SOS location or guarantees delivery; this supplements emergency services.” Follow the schematic, not a location marker. |
| 1:55–2:10 | Organizers | “For organizers, the other side is visibility: participant distribution, crowd density, busy zones and incident management. This is the actual console with clearly simulated crowd data. Let’s finish by opening the working product, rather than another slide.” Prepare to open the console. |
| 2:10–2:15 | Reveal | “AIRPING. No signal. Still connected. The crowd becomes the network.” Finish the brand convergence. |
| 2:15–3:00 | Live product | Click **Organizer Login**, then **Open local organizer console**. “This version runs on the event computer; account sign-in is not implemented. The crowd data is simulated. Here are the zones and density controls. I can isolate a zone, adjust the congestion threshold, and change the map layers. If a rehearsal SOS has arrived, here are its receipt and management actions. The map position is simulated, because the phone sends no SOS location.” Demonstrate a rehearsed existing incident only; do not activate a real emergency or promise a live physical mesh round trip. Finish by 3:00. |

## Verified product boundaries

Inspected on December 12, 2026. Authorized remote: `https://github.com/MarkPython3/AIRPING.git`. Main remains `00d6167`. This branch starts at **`origin/integration/design-sos` / `c1a29c4`**, which includes redesign, SOS and the newest Beach Please dashboard (`9350d40` merged at `b1a1e41`). Relevant open integration PR: #2. The location branch `cf7beb2` was inspected and is **not merged**.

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

Three Higgsfield stills were explicitly approved at **2 credits each / 6 total**, generated using existing credits only. Balance after generation: **274**. No video, paid infrastructure, subscription change, refill or purchase. The user subsequently authorized careful autonomous use of remaining credits; purchases, auto-refill, upgrades and monetary transactions remain prohibited. This implementation used no further credits.

`docs/creative/higgsfield-assets.json` records the exact brand lock, prompts and model parameters. Files are optimized local WebP assets under `dashboard/public/pitch/`:

- `higgsfield-festival.webp`: cinematic crowd dissolves into the persistent code-drawn participants; a faint echo returns at the closing mark.
- `higgsfield-studio.webp`: original lighting environment behind real Android messaging and SOS screenshots; no generated phone screen.
- `higgsfield-terrain.webp`: abstract spatial relief under the compass/meeting-point concept overlays; not a map or navigation source.
- `chat.webp`, `sos.webp`: real Compose UI with staged screenshot-fixture state. Android capture: from `app/`, run `gradle :app:testDebugUnitTest -Pscreenshots --tests '*ScreenshotTest.chatDark' --tests '*ScreenshotTest.sosDark'`. The small SOS screenshot fixture addition has no production effect.
- `dashboard.webp`: actual local console at 1440×900, captured with an empty isolated SOS database and the external public demo feed blocked. Contains only simulated crowd data, no participant alerts, names or identifiers. Never regenerate from a real organizer session without isolation.

All semantic overlays, mesh links, packets, compass direction, meeting-point emergence, SOS schematic and brand convergence are Canvas/HTML. No asset or generated UI changes the actual app. The animation draws only on scroll/resize, caps pixel density at 2× and uses a bounded crowd/edge count. No background animation loop runs while idle.

## Validation

- Production Next.js build and TypeScript check. Landing route: approximately 7.6 KB plus the framework shared bundle; all six optimized still/UI assets total approximately 604 KB.
- Existing four SOS backend tests plus download URL validation; no Android mesh simulations repeated.
- Real Android UI screenshot rendering for messaging, Nearby and SOS.
- Browser checks at 1440×900, 1280×720 and 390×844: all chapters, native scroll, exact reverse restoration, fractional packet movement, chapter keys, final actions, reduced motion and public-host console/API denial.
- The production local organizer entry, actual Leaflet map mount, live SSE incident and real browser acknowledgement/in-progress/resolution were verified against an isolated temporary database. The existing API smoke test also passed. Console components are retained unchanged in `DashboardClient.tsx`. No account login test can be claimed because no account login exists. No fresh physical Android→radio→gateway round trip is claimed.
- Public landing makes no external API/font/generation requests. Assets are served locally. Snapshot has no real participant data.

Run checks from `dashboard/`:

```bash
npm run test:sos
node --disable-warning=MODULE_TYPELESS_PACKAGE_JSON --test tests/download.test.mjs
npm run build
# Optional browser dependency; do not commit resulting local install changes:
npm install --no-save --package-lock=false playwright
AIRPING_BROWSER=/usr/bin/google-chrome node scripts/check-pitch.cjs
# Starts its own isolated production server; includes the pitch and real SOS API/browser checks:
AIRPING_BROWSER=/usr/bin/google-chrome node scripts/check-console.cjs
```

The browser checker defaults to http://127.0.0.1:3000; set `AIRPING_PITCH_ORIGIN` for another local port. Run without a configured APK URL to exercise the pending-release fallback. `AIRPING_PLAYWRIGHT_MODULE` supports a preinstalled Playwright module path. Review screenshots are written to `/tmp`, not the repository.

## Publication

Dedicated branch: `feat/cinematic-landing`, pull request targets `main`. The baseline includes the teammate integration history, so the PR's complete diff against old main necessarily contains those existing changes. Landing-specific operational changes are limited to a server wrapper and local-only route guard; the dashboard client is moved byte-for-byte, and backend/gateway/mesh logic is preserved. Do not merge without explicit authorization.
