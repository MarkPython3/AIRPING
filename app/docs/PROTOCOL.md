# AirPing wire protocol, version 2

AirPing uses Nearby Connections byte payloads on service ID `com.airping.app.offline.v2`, with Android `Strategy.P2P_CLUSTER` for both advertising and discovery. An endpoint ID is valid only for its current Nearby session. Every connection requires both people to compare and accept the pairing code. After Nearby reports success, the devices exchange HELLO frames. The controller checks the username against the verified connection name and binds the sender UUID to that endpoint.

Version 1 uses service ID `com.airping.app.offline.v1` and a different direct-only envelope. A v1 app and a v2 app form separate discovery cohorts. Install the same v2 build on all participating devices. Updating in place preserves the app's stored identity and conversation history.

## Binary layout

All offsets and sizes are in bytes. Integers are unsigned where their width is one or two bytes. Timestamps are signed 64-bit Unix milliseconds with a positive value. Multibyte fields are big-endian. UUIDs are the 16 raw bytes in canonical UUID text order, with no braces or hyphens on the wire.

| Offset | Size | Field |
| --- | ---: | --- |
| 0 | 1 | `version` (2) |
| 1 | 16 | `id`, a nonzero message UUID |
| 17 | 16 | `sender`, the persistent origin device UUID |
| 33 | 16 | `recipient`, the persistent final device UUID |
| 49 | 8 | `createdAt` |
| 57 | 8 | `expiresAt`, the first instant the packet is expired |
| 65 | 1 | `type` |
| 66 | 1 | `hopCount` |
| 67 | 1 | `maxHops` |
| 68 | 1 | `priority` (0 normal, 1 high) |
| 69 | 16 | `acknowledgement`, the original message UUID or all zeros |
| 85 | 2 | Payload length |
| 87 | 0–4,096 | `payload`, strict UTF-8 bytes |

The complete frame is at most 4,183 bytes. Decode only a complete frame whose declared payload length equals the remaining bytes. Malformed UTF-8, surrogate code points, trailing bytes, unknown codes and unsupported versions are rejected. Text uses UTF-8 without a BOM or Unicode normalization. A U+FEFF character explicitly entered as content is preserved.

The sender must be nonzero and different from the recipient. `createdAt` must be positive, `expiresAt` must be strictly greater and at most one hour later, and both must be at most 253402300799999. A live receiver or relay accepts creation times up to five minutes in the future and expires a packet at `local time >= expiresAt`. Unsynchronized clocks can cause early expiration or rejection. The default lifetime is 15 minutes.

## Packet types

| Code | Type | Constraints |
| --- | --- | --- |
| 1 | HELLO | All-zero recipient and reference, zero hop fields, normal priority, username payload. A username is 1–32 UTF-16 code units, trimmed, with no ISO controls, BMP format characters or Unicode line and paragraph separators. HELLO stays on the verified direct link. |
| 2 | DIRECT_MESSAGE | Nonzero recipient, all-zero reference, nonblank payload of 1–4,096 UTF-8 bytes, maximum hops 1–8. |
| 3 | ACKNOWLEDGEMENT | Nonzero recipient, empty payload, reference equal to the packet ID and to the ID of the corresponding text. The sender and recipient reverse, the timestamp fields, maximum hops and priority match the text, and the ACK starts with its own hop count of zero. |
| 4–7 | Reserved | Potential future group message, location update, meeting point and SOS alert. These frames are rejected in Phase 2. |

Direct text uses a fresh UUID. An ACK uses the text UUID so a matching duplicate text has the same receipt. Relays identify text by type, origin and ID, and ACKs by type, origin, ID and recipient. Each transmission increments `hopCount` once immediately before sending. The first transmission uses 1. A recipient can accept at the exact limit, and a relay only stores a packet with remaining hops. One-hop packets must claim the verified neighbor as origin. Later hops carry an unverified origin claim. Only the hop count may change in transit.

The recipient writes the conversation row and queues its ACK in one durable transaction. The original sender accepts an ACK only for a matching outstanding packet with the expected recipient, reference, timestamps, limit and priority. A retransmission uses the same ID. The ACK confirms storage on the recipient, and its route can differ from the text's. Relay acceptance can update forwarding status only.

[Reference fixtures](../protocol/v2/fixtures.json) contain complete frames as hex alongside the decoded fields and samples that must be rejected. Their JSON format is for tests and does not go on the wire. See [security](../SECURITY.md) for current trust and confidentiality limits.
