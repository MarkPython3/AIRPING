# AIRPING SOS

AIRPING is a supplementary assistance channel for a festival. Delivery is not guaranteed. Call [112 in the EU](https://digital-strategy.ec.europa.eu/en/policies/112) when you need emergency services. Use synthetic incidents for this version. Location is intentionally excluded. See the [team handoff](../../docs/handoffs/sos.md) for implementation entry points and integration notes.

## Build and run locally

The authorized integration baseline is `MarkPython3/AIRPING` at `00d6167` on `main`. Build the Android app with the committed Gradle wrapper, JDK 25 and the Android 37 SDK. Use Node.js 24 and OpenSSL for the dashboard and demo provisioning.

```bash
cd app
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
adb devices -l
adb -s PARTICIPANT install -r app/build/outputs/apk/debug/app-debug.apk
adb -s GATEWAY install -r app/build/outputs/apk/debug/app-debug.apk
adb -s PARTICIPANT shell am start -n com.airping.app/.MainActivity
adb -s GATEWAY shell am start -n com.airping.app/.MainActivity
```

For devices with a different signing key, build an independent debug install with `./gradlew :app:assembleDebug -PairpingIsolatedTest=true` and launch `com.airping.app.sosdemo/com.airping.app.MainActivity`. The two builds use separate storage and the same Nearby service. Updating an app signed with the same key preserves Room messages, persistent identity and SOS history. Room preserves the previous message schema through migrations from versions 1 and 2.

On the phone that will serve as the gateway, open the SOS tab, scroll to the bottom and expand **SOS setup**. Copy its device UUID. Generate credentials on the laptop, then start the existing Next.js backend and dashboard.

```bash
cd dashboard
npm install
node scripts/provision-sos.mjs GATEWAY_DEVICE_UUID
node scripts/run-sos-dev.mjs
```

Open [the local organizer dashboard](https://localhost:3443/dashboard). For the local demo, trust the generated certificate for this browser session. There is no sign-in: the dashboard only answers requests addressed to localhost. The development script creates a seven-day certificate valid for localhost and 127.0.0.1. The gateway validates the pinned certificate and hostname. A remote deployment needs an authenticated HTTPS origin, persistent private SQLite storage and environment-injected organizer and gateway secrets and an independently stored backend signing key. Limit organizer access at the deployment boundary. The original stateless hosting configuration is unsuitable for the SQLite backend.

## Demonstration with two phones

1. Install the same build on both phones and set synthetic profile names. Import `participant.json` on the participant and `gateway.json` on the provisioned gateway through **SOS setup**. Use trusted local transfer. The gateway file contains private keys and a bearer credential. Remove transfer copies once imported and keep the original private. The participant file contains public keys only.
2. Keep the two AIRPING apps open. Enable the radios and grant the app’s existing Nearby permissions. In **Nearby**, connect the participant to the gateway. Compare the code on both phones and select **Codes match** on both.
3. Disable internet connectivity on the participant while preserving the radios needed by Nearby. Grant the gateway laptop access by running `adb -s GATEWAY reverse tcp:3443 tcp:3443`. Leave the participant without that reverse mapping. The gateway screen displays Nearby link availability and backend reachability separately.
4. Hold the red **SOS** button for two seconds. A short tap does not create an incident. The participant saves the request even if it has no category, no location, no gateway route or no organizer provisioning. Location is unavailable in this version. Restore a verified route and provisioning to send a saved request within the transmission window.
5. The organizer dashboard should display one new incident with the same participant name and UUID. Click **Confirmă primirea**. The participant should display **An organizer acknowledged the SOS** after receiving the signed mesh update. The organizer can then mark assistance in progress and resolve the incident. **Report accidental activation** on the participant creates a cancellation request that the organizer accepts or declines.
6. To exercise gateway outage recovery, stop the laptop backend or temporarily remove the gateway reverse mapping before creating an incident. Confirm the participant receives only the gateway-level receipt. Restart the gateway app, restore backend access, verify Nearby again and confirm that the dashboard receives the saved incident once. Repeating the organizer action after a stale revision produces a conflict and leaves the newer state intact.

The normal Nearby session runs while AIRPING is open. If a device leaves the app or reboots, open AIRPING and reverify the link to resume. Two phones give one physical link. Use three or more for a physical relay test and arrange verified links so the participant and gateway are never directly connected. The JVM relay test uses two three-hop routes to cover that topology in simulation.

## Lifecycle and queue recovery

All states are stored in Room. `QUEUED` means the phone saved the alert. After two minutes without a receipt the participant displays `DELIVERY_UNCONFIRMED`. A signed `GATEWAY_RECEIVED` means the gateway saved the alert. `BACKEND_RECEIVED` means the incident reached SQLite. The operator states reflect authorized backend actions, and `IN_PROGRESS` is the organizer’s explicit report. A cancelled request stays visible as pending until an authoritative decision arrives. `EXPIRED` refers to the transmission window when the participant has no backend receipt. A newer authenticated backend update can still arrive later.

The gateway uploads from Room, including after a restart. It polls the backend gateway route and reports each revision only after persisting it. A participant returns a separate authenticated confirmation via the mesh. The gateway regenerates an unconfirmed status envelope after one hour, for up to seven days from gateway receipt. That report has separate semantics from the gateway’s backend polling cursor. Queue item IDs, gateway row IDs and backend incident UUIDs have different lifetimes. An alert UUID and its immutable metadata remain stable across retransmissions.

## Local endpoints and location integration

| Endpoint | Authentication | Behavior |
| --- | --- | --- |
| `POST /api/sos` | Gateway UUID and scoped bearer | Insert by alert UUID, check immutable metadata and apply a newer cancellation request |
| `GET /api/sos` and `GET /api/sos/{id}` | Organizer session | Dashboard snapshot and incident detail |
| `GET /api/sos/stream` | Organizer session | Server-sent incident snapshots |
| `POST /api/sos/{id}/acknowledge` | Organizer session and same origin | Record acknowledgement with the current revision |
| `PATCH /api/sos/{id}/status` | Organizer session and same origin | Set in progress or resolved, or accept or decline cancellation, with the current revision |
| `GET /api/sos/gateway` | Gateway UUID and scoped bearer | Fetch pending incident revisions routed through that gateway |
| `POST /api/sos/gateway` | Gateway UUID and scoped bearer | Confirm durable per-gateway receipt of the incident revision |

The backend returns `location: null`. The dashboard’s `SosLocation` contract defines latitude, longitude, accuracy in meters, observation timestamp in Unix milliseconds and optional festival zone. The positioning teammate can populate it from an authorized location observation associated with the incident UUID and persistent participant ID. Use a separate location observation timestamp and retain it across status changes. If mesh transmission is required later, introduce it in a versioned encrypted SOS body. Gate the details, future marker and map movement on a present location object.

## Test commands

```bash
cd dashboard
npm run test:sos
NODE_EXTRA_CA_CERTS=.airping/demo/tls-cert.pem \
  node --env-file=.airping/demo/backend.env scripts/smoke-sos.mjs
```

In `app/`, use `:app:testDebugUnitTest` for the production router and cryptography tests and `:app:connectedDebugAndroidTest` for Room persistence and Android tests. The HTTP smoke test creates and resolves a synthetic alert through the real API and SSE. The phone workflow additionally checks actual Nearby transport and the dashboard UI. Keep the credentials, SQLite file, reverse tunnel and phone copy of the gateway setup private.

## Verification

On December 12, 2026, the two Samsung test phones exchanged a synthetic SOS over a verified one-hop Nearby connection. The participant had mobile data, Wi-Fi and location disabled. A short tap left the hold button available. A continuous hold sent the alert and the gateway returned its durable receipt while its laptop connection was unavailable. The gateway retained the alert across a process restart and uploaded it over USB-reversed HTTPS. The organizer dashboard displayed one incident and persisted an acknowledgement. After re-pairing, the participant displayed the authenticated acknowledgement, then the in-progress status and the organizer’s acceptance of the cancellation request. The gateway received the participant’s mesh confirmation. The test used separate debug installs and ADB provisioning to preserve the installed AirPing apps and their data.

The Android build, 46 Gradle JVM tests, Android lint, two SOS instrumentation tests, four backend regression tests, local HTTPS smoke test, organizer browser test and dashboard production build passed. The JVM mesh test exercised separate three-hop paths with the production router and encrypted message format. Physical multi-hop remains unverified.
