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
| 68 | 1 | `priority` (0 normal, 1 high, 2 SOS critical) |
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
| 4–7 | Reserved | Unassigned. |

Direct text uses a fresh UUID. An ACK uses the text UUID so a matching duplicate text has the same receipt. Relays identify text by type, origin and ID, and ACKs by type, origin, ID and recipient. Each transmission increments `hopCount` once immediately before sending. The first transmission uses 1. A recipient can accept at the exact limit, and a relay only stores a packet with remaining hops. One-hop packets must claim the verified neighbor as origin. Later hops carry an unverified origin claim. Only the hop count may change in transit.

The recipient writes the conversation row and queues its ACK in one durable transaction. The original sender accepts an ACK only for a matching outstanding packet with the expected recipient, reference, timestamps, limit and priority. A retransmission uses the same ID. The ACK confirms storage on the recipient, and its route can differ from the text's. Relay acceptance can update forwarding status only.

[Reference fixtures](../protocol/v2/fixtures.json) contain complete frames as hex alongside the decoded fields and samples that must be rejected. Their JSON format is for tests and does not go on the wire. See [security](../SECURITY.md) for current trust and confidentiality limits.

## SOS extension

Codes 8–14 carry SOS application messages. Codes 4–7 remain reserved. Version 2 builds that predate the extension continue to exchange chat frames. SOS transit requires the extension on every forwarding node.

| Code | Type | Recipient and meaning |
| --- | --- | --- |
| 8 | SOS_ALERT | Gateway, initial alert revision 0 |
| 9 | SOS_GATEWAY_ACK | Origin, durable gateway receipt |
| 10 | SOS_BACKEND_ACK | Origin, backend record exists |
| 11 | SOS_OPERATOR_ACK | Origin, organizer acknowledged |
| 12 | SOS_STATUS_UPDATE | Origin, current organizer lifecycle status |
| 13 | SOS_CANCEL | Gateway, participant requests cancellation at request revision 1 |
| 14 | SOS_CONFIRM | Gateway, participant stored a backend revision |

The priority code is 2 (critical), and the reference field is the incident UUID. The packet UUID identifies one envelope. Relays include an immutable frame digest in the SOS queue key so a corrupted copy cannot suppress a later valid copy with the same packet UUID. Mesh endpoints permit up to eight links and SOS frames expire within one hour. SOS queues are separate from chat. Local SOS uses 64 slots, relay SOS uses 96 slots with at most 24 incident envelopes admitted per ingress neighbor. When routine frames are ready, the 12-frame scheduler reserves up to three slots for them. Attempts use the existing bounded exponential retry on each verified link and fresh budgets when a link is reverified. Intermediate nodes store opaque envelopes and never create incident records.

The payload is unpadded base64url. For participant requests it contains a 384-byte RSA-OAEP wrapped AES key, a 12-byte nonce, then AES-256-GCM ciphertext and a 16-byte tag. RSA-OAEP uses SHA-256 for both the digest and MGF1. Gateway replies contain a 384-byte SHA-256 RSA signature, a 12-byte nonce and AES-256-GCM ciphertext with a 16-byte tag. They use a separate gateway signing key and the 32-byte incident capability as the AES key. The signature covers the same authenticated header followed by the nonce, ciphertext and tag. The authenticated header is 84 bytes, in this order.

1. SOS protocol version, packet type, priority and maximum hops, each one byte.
2. Packet UUID, origin UUID, destination UUID and incident UUID, each 16 bytes.
3. Creation and expiry in Unix milliseconds, each a big-endian signed 64-bit integer.

The encrypted bodies use UTF-8 JSON. An alert body contains the incident UUID, participant UUID, display name, category, creation and expiration, optional battery, version and random capability. Cancellation carries the same immutable alert body with a request revision of 1. Gateway responses carry the highest request revision saved at the gateway and the highest backend revision it knows. Organizer states include the stored acknowledgement timestamp when applicable. Recipients ignore older backend revisions and may accept late replies with a newer revision even after the initial send window expires. The participant confirms a backend revision with an encrypted message that includes the incident capability. [SOS operations](SOS.md) and [security details](../SECURITY.md).

Backend revisions additionally carry a detached SHA-256 RSA signature in `backendSignature`. The app uses the separately provisioned backend authority public key to verify it. Sign the newline-separated UTF-8 bytes of the literal `AIRPING-SOS-STATUS/1`, alert UUID, participant UUID, status name, numeric backend revision, acknowledgement timestamp or 0, cancellation-pending flag as 0 or 1, and cancellation revision, with no trailing newline. The gateway-level request revision remains covered by the enclosing gateway signature.

## Location, group chat and meeting extension (code 5)

Code 5 carries every location, group chat and meeting message, so these features never use the chat, receipt or SOS codes. It is taken from the reserved range above. Code 4 stays reserved (the `reserved-type` fixture), as do 6 and 7. The SOS rule `code >= 8` is unchanged. Code 5 is never `CRITICAL` priority, and relays treat it like chat (`RELAY_TEXT` queue, same hop and lifetime rules).

The payload is `<sub-type>:<body>`. Each sub-type has its own envelope rules (see `protocol/Extension.kt`):

| Sub-type | Name | Recipient | Reference | Body |
| --- | --- | --- | --- | --- |
| `B` | Broadcast | none (flooded once per node) | none | text |
| `LQ` | Location request | target | none | empty |
| `LU` | Location update | requester | the request | `lat,lon,accuracy,fixTime` or `unavailable` |
| `GI` | Group invite | invitee | none | `groupId\|name\|id=name;…` |
| `GJ` | Group answer | inviter | none | `groupId\|yes or no\|name` |
| `GU` | Group members | each member | none | `groupId\|name\|id=name;…` |
| `GL` | Group leave | each member | none | `groupId` |
| `GM` | Group message | each member, same packet id | none | `groupId\|senderName\|text` |
| `GA` | Group receipt | sender | the message | `groupId` |
| `MR` | Meet request | each person asked | none | `meetingId\|groupId or empty\|name` |
| `MA` | Meet answer | requester | none | `meetingId\|yes\|lat,lon,accuracy,fixTime`, `meetingId\|no` or `meetingId\|nofix` |
| `MP` | Meeting point | each person who accepted | none | `meetingId\|lat,lon\|id=lat,lon;…` |
| `MC` | Meet cancel | the others | none | `meetingId` |
