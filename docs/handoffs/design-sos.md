# Design and SOS integration

## Sources and merge strategy

`integration/design-sos` starts from `origin/redesign` at `6328ac4` and merges
`origin/feat/sos-emergency` at `b3bf894` (PR #1). Both histories are retained.
The inspected main baseline is `00d6167`. Main is not merged or rewritten.

The redesign supplies the ink-on-paper light/dark theme, typography, shared controls,
chat transitions, Nearby, network diagnostics, onboarding, settings and launcher art.
SOS uses those same components and spacing, with the theme's danger color reserved
for the emergency entry and hold control. Signal green retains its connection meaning.

## Navigation and behavior

- The persistent, labeled SOS tab opens the single production SOS screen. A chat
  header link and the onboarding emergency link reach that same screen. A profile
  name is not required to save an offline incident. Settings links to the same
  screen and gateway provisioning. Back returns to Nearby/onboarding.
- The hold control remains a continuous two-second press; a short tap does not
  activate it. The accessible confirmation retains its two-second delay.
- `SosScreen` calls `AirPingViewModel.activateSos(category)` and `cancelSos(id)`.
  The existing ViewModel calls the production `SosService`, not a UI substitute.
- The activation control precedes historical incident detail. Delivery states,
  organizer acknowledgements and timestamps, cancellation requests and decisions,
  recent incidents, setup imports and gateway backend reachability remain visible.

## Conflict decisions and preserved pipeline

Conflicts were limited to `AirPingApp.kt`, `ProfileScreens.kt` and
`app/app/build.gradle.kts`. Navigation and profile/settings use the redesign while
retaining SOS access before onboarding. Gson remains a production dependency for
SOS; the redesign's optional screenshot dependencies and the separate debug install
option are both retained. Screenshot callers follow the integrated screen signatures.
`MainActivity` auto-merged the redesigned system bars with the gateway keep-awake logic.

The SOS ViewModel/service, packet encryption/authentication, critical-priority mesh
routing, durable queues and retry/deduplication/recovery logic, Room schema/migrations,
gateway HTTPS client, backend API/SQLite persistence, SSE dashboard alerts, organizer
actions and authenticated return acknowledgements are unchanged from `b3bf894`.
The dashboard source is also unchanged from that tested commit. No mock SOS data or
location payload has been introduced.

The independent `location-broadcast-and-coordinate-requests` branch (`cf7beb2`) is
not part of either integration source and is left untouched. This integration does
not replace or reimplement that teammate's work. Its separate mesh extensions still
need their own integration/review; SOS intentionally excludes location.

## Verification

On December 12, 2026:

- **Android:** `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug` passed
  using JDK 25, Android SDK 37 and the locally installed Gradle 9.6.0 distribution.
  All 46 JVM tests passed, including the production mesh/SOS cryptography tests.
  Lint reported 34 warnings and no errors. Optional screenshot rendering was not run.
- **Dashboard:** Node.js 24 `npm run test:sos` passed all four backend tests;
  `npm run build` passed, including TypeScript and the SOS API routes.
- **Phone instrumentation:** four focused tests passed on one connected Samsung
  phone, using the separate `com.airping.app.sosdemo` debug install. These cover real
  activity navigation/back/settings entry, short-tap rejection and one activation
  for a continuous hold, accessible two-second confirmation in dark mode, and
  Room persistence/restart with gateway receipt before backend delivery. The Room
  test uses production routers in software, not physical radio links. The new
  accessibility test explicitly invokes the accessibility semantics action rather
  than injecting a short touch tap.
- **Physical, one-phone local flow:** the installed production SOS screen was opened
  before completing profile onboarding. A short tap left the incident count unchanged.
  A 2.4-second continuous hold saved one incident and a 1,059-byte encrypted request
  in the persistent mesh queue at critical priority (2). The incident survived app
  restart. Reporting accidental activation through the real UI persisted the
  cancellation request. The test had no verified gateway route; it proves UI to
  production service/database/outbound queue, not physical mesh/backend delivery.
  Only public participant provisioning was installed for this local check.
- **Preservation checks:** the SOS ViewModel, mesh/protocol, Room, SOS service/client
  and entire dashboard source compare identically with `b3bf894`. The redesign's
  chat/Nearby/network screens, shared components and theme compare identically with
  `6328ac4`. No generated credentials, databases, screenshots or APKs are tracked.

The standard APK is `app/app/build/outputs/apk/debug/app-debug.apk` from the repository
root. A copy is available at
`app/app/build/outputs/integration/airping-design-sos-debug.apk`.
Build the separate test install with `:app:assembleDebug -PairpingIsolatedTest=true`.
The normal installed application was not replaced during phone checks.

## Focused SOS retest

A follow-up check on December 12, 2026 used the one available phone, as requested:

- All four SOS instrumentation tests passed together on the installed isolated app
  (`SosNavigationTest`, `SosRoomTest`, and both `SosInteractionTest` cases).
- Both focused `SosMeshTest` JVM tests passed, including encrypted three-hop forward
  and signed acknowledgement return paths, restart/relay behavior, tamper rejection,
  priority scheduling, reserved chat capacity, duplicate suppression and queue bounds.
  These mesh paths are simulated.
- `smoke-sos.mjs` passed against the real local HTTPS Next.js server and SQLite using
  private local test provisioning. It checked unauthenticated access rejection,
  incident creation and idempotent retry, live SSE updates, organizer acknowledgement,
  backend signature verification, gateway revision polling/confirmation and resolution.
  SOS location remained null. Organizer actions were exercised through the real API;
  this was not a new browser UI or Android-to-gateway radio test.

No application code fix was needed. The temporary server was stopped after testing.
No physical two-phone mesh round trip is claimed by this retest.

## Remaining limits

Only one phone was connected during integration, so no new physical participant to
mesh to gateway to backend to dashboard to participant round trip was performed.
The earlier physical one-hop result in [the SOS handoff](sos.md) belongs to `b3bf894`;
it is not presented as a fresh test of this integration. JVM multi-hop routing is
simulated, and physical multi-hop still needs three or more phones. Operational
provisioning and deployment limits from the SOS handoff continue to apply.
