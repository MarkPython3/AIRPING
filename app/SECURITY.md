# Security and privacy

Compare the Nearby pairing code in person and accept on both devices. A successful pairing authorizes the current connection to carry AirPing traffic, including relay traffic. The app exchanges persistent UUIDs only after verification and binds the claimed name and UUID to the live endpoint. Reconnection requires fresh verification. A remote UUID used for mesh addressing is a claimed identity, and a past connection grants no automatic authorization.

Nearby Connections protects each direct transport link. AirPing Phase 2 has no application-level end-to-end encryption or persistent cryptographic identity. Relay devices handle plaintext, can read queued traffic, and a malicious verified relay can alter or impersonate a remote origin or receipt. The sender validates a receipt's address, reference, metadata and remaining lifetime. These checks do not authenticate a remote person. Use synthetic data for demonstrations.

Android app-private Room storage holds conversations and a bounded queue of full relay frames. Transit packets are absent from ordinary chat history and expire from the logical queue. App-level storage encryption and secure erasure are outside Phase 2. AirPing excludes chat and identity from backup. Diagnostics collect connection and delivery metadata without recording message bodies, pairing codes, GPS coordinates or credentials. The local Network view displays the device UUID so people can share it deliberately.

A later protocol version can authenticate immutable envelope headers and carry authenticated ciphertext, with persistent peer keys and replay controls using established cryptographic libraries. Future location sharing requires explicit consent. Future SOS is an organizer coordination feature with explicit receipts and limited radio reach.

Report security issues privately to the maintainers. Include the app revision, device Android version and minimal steps. Remove message bodies, device identifiers and pairing codes from shared diagnostics.
