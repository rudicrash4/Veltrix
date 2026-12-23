# Veltrix — Connection Protocol

**Status:** Design overview. The implemented wire format is [WIRE_PROTOCOL.md](WIRE_PROTOCOL.md).

## 1. Transports

- Discovery: NSD/mDNS on the local network.
- Recovery: QR pairing payload or manual local IP and pairing code.
- Control: TCP + TLS 1.3 authenticated session.
- File transfer: separate logical stream/session with independent flow control.
- Video: independent transport selected after measured prototype; candidate WebRTC with DTLS-SRTP versus a smaller encrypted media channel.

## 2. Pairing flow

1. Target creates a short-lived pairing challenge.
2. Controller scans QR or enters the displayed code.
3. Target displays controller identity and requested permissions/capabilities.
4. User explicitly accepts or rejects.
5. Both peers authenticate and derive session keys using a mature cryptographic library and TLS; no custom cryptography.
6. Target stores a revocable device identity/token only if user selects Remember Device.
7. Revoke removes stored trust and prevents future silent pairing.

Pairing codes must expire, be rate-limited, and never be treated as long-term secrets.

## 3. Message classes

Initial logical message families:
- `HELLO`, `CAPABILITIES`, `PAIR_REQUEST`, `PAIR_ACCEPT`, `PAIR_REJECT`
- `SESSION_START`, `SESSION_STOP`, `HEARTBEAT`, `ERROR`
- `POINTER_MOVE`, `POINTER_BUTTON`, `SCROLL`, `KEY_ACTION`, `TEXT_COMMIT`
- `GESTURE`, `NAVIGATION_ACTION`, `MEDIA_ACTION`
- `DISPLAY_INFO`, `STREAM_CONFIG`
- `FILE_OFFER`, `FILE_ACCEPT`, `FILE_CHUNK`, `FILE_ACK`, `FILE_COMPLETE`, `FILE_CANCEL`

The exact schema, versioning, and serialization format must be specified before implementation.

## 4. Priority and flow control

1. Emergency stop / session stop.
2. Input and navigation commands.
3. Session state and capability updates.
4. Video frames.
5. File transfer.

Use bounded queues. If video falls behind, discard stale frames. File transfer must yield to control traffic. Apply message size limits and rate limits.

## 5. Reliability

- Sequence numbers for ordered input.
- Acknowledgement for state-changing actions where useful.
- Idempotent stop and cancel operations.
- Timeouts for pairing and incomplete transfers.
- Reconnect requires fresh session authentication.
- Do not replay old input after reconnect.

## 6. Discovery limitations

mDNS may be blocked by client isolation, multicast filtering, VPNs, or hotspot implementation differences. Discovery is a convenience, not a security boundary. QR/IP fallback is required.

## 7. Protocol versioning

Every session advertises protocol major/minor version and capability flags. Incompatible major versions must fail clearly. Optional features are negotiated; a peer must never infer support from the app version alone.
