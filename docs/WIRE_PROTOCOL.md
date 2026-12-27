# Veltrix Wire Protocol v1.0 (implementation contract)

## Transport
One TLS 1.3 server socket on the target (port 47113, or any free port if taken; advertised by NSD `_veltrix._tcp.`).
Both peers present a self-signed EC P-256 certificate whose key lives in AndroidKeyStore (mutual TLS).
Peer identity = SHA-256 of the DER certificate. Three connections per session: control, video, file.

## Frame
`u32 length (BE, of everything after it) | u8 version=1 | u8 type | u32 seq | payload`
Max `length`: control and file connections 131072; video connection 4194304.
All integers big-endian. `str` = u16 byte length + UTF-8. `f32` coordinates are normalized 0..1 of the target display.

## Messages
| type | name | dir | payload |
|--:|---|---|---|
|1|HELLO|C>T|u8 major, u8 minor, str deviceName (<=64 B), 32B commit=SHA-256(clientNonce), str qrToken (empty if none, <=64 B)|
|2|HELLO_ACK|T>C|u8 major, u8 minor, str deviceName, 32B serverNonce, u8 trusted|
|3|PAIR_REVEAL|C>T|32B clientNonce|
|4|PAIR_ACCEPT|T>C|16B sessionId, u32 capabilities|
|5|PAIR_REJECT|T>C|u8 reason (1 user, 2 timeout, 3 busy, 4 version, 5 auth, 6 rate limit)|
|6|SESSION_STOP|both|empty|
|7|HEARTBEAT|both|empty|
|8|ERROR|both|u16 code, str message|
|9|CAPABILITIES|T>C|u32 capabilities|
|16|POINTER_GESTURE|C>T|u8 kind (1 tap, 2 double tap, 3 long press), f32 x, f32 y|
|17|STROKE|C>T|u8 kind (1 swipe, 2 drag = hold then move), u16 durationMs (1..10000), u16 count (2..64), count*(f32 x, f32 y)|
|18|SCROLL|C>T|f32 x, f32 y, f32 dx, f32 dy (dx,dy in -1..1 screen fractions)|
|19|NAV_ACTION|C>T|u8 (1 back, 2 home, 3 recents, 4 notifications, 5 quick settings)|
|20|KEY_ACTION|C>T|u8 (1 enter, 2 backspace, 3 delete, 4 tab, 5 left, 6 right, 7 up, 8 down, 9 line start, 10 line end, 11 select all, 12 copy, 13 cut, 14 paste)|
|21|TEXT_COMMIT|C>T|str (<=4096 B)|
|22|MEDIA_ACTION|C>T|u8 (1 play/pause, 2 next, 3 previous, 4 volume up, 5 volume down, 6 mute)|
|23|POINTER|C>T|u8 action (1 move, 2 click, 3 long press, 4 press, 5 release, 6 scroll, 7 hide), f32 a, f32 b (-1..1, fraction of the short side)|
|24|DISPLAY_INFO|T>C|u16 width, u16 height, u8 rotation (0..3)|
|25|STREAM_CONFIG|C>T|u8 action (1 start/update, 2 stop), u16 maxShortSide (240..1080), u8 fps (5..60), u32 bitrateKbps (200..20000)|
|26|STREAM_STATUS|T>C|u8 state (1 waiting consent, 2 active, 3 denied, 4 stopped)|
|27|CLIPBOARD|both|u32 byte length (<=65536) + UTF-8|
|28|KEY_EVENT|C>T|u16 HID keyboard usage (1..0xE7), u8 modifiers (1 ctrl, 2 shift, 4 alt, 8 meta)|
|29|TOUCH_STREAM|C>T|u8 phase (1 down, 2 move, 3 up, 4 cancel), f32 x, f32 y; the target lifts after 10 s without an update|
|32|AUX_HELLO|C>T|u8 channel (1 video, 2 file), 16B sessionId (first frame on aux connection; same client certificate required)|
|40|VIDEO_CONFIG|T>C|u16 width, u16 height, u32 csdLength (<=4096), csd (H.264 Annex-B SPS+PPS)|
|41|VIDEO_FRAME|T>C|u8 flags (1 keyframe), u64 ptsUs, rest = Annex-B access unit|
|42|VIDEO_ACK|C>T (control)|u64 ptsUs of a received frame; the target holds at most 4 unacknowledged frames (2 s expiry)|
|48|FILE_OFFER|both|u32 id, u64 size, 32B sha256, str name (<=255 B, no path separators)|
|49|FILE_ACCEPT|both|u32 id, u64 offset (resume point)|
|50|FILE_REJECT|both|u32 id|
|51|FILE_CHUNK|both|u32 id, u64 offset, u32 crc32, rest = data (1..65536 B)|
|52|FILE_ACK|both|u32 id, u64 offset (bytes durably written)|
|53|FILE_COMPLETE|both|u32 id, u8 ok (receiver's final SHA-256 verdict)|
|54|FILE_CANCEL|both|u32 id|

Capability bits: 1 touch (accessibility), 2 text (Veltrix IME active), 4 screen capture available, 8 file, 16 clipboard enabled, 32 media, 64 pointer (accessibility running), 128 KEY_EVENT, 256 full keyboard (Veltrix IME active), 512 TOUCH_STREAM, 1024 VIDEO_ACK.
A peer closes the link on an unknown message type, so 28, 29 and 42 are sent only when the matching bit is announced.

ERROR codes sent by the target: 1 accessibility off, 2 accessibility not running, 3 gesture rejected, 4 gesture cancelled, 5 screen off, 6 key needs the Veltrix keyboard.

## Pairing
1. Controller sends HELLO with commit; target answers HELLO_ACK with serverNonce; controller sends PAIR_REVEAL; target verifies the commit.
2. Both compute the 6-digit code `pairingCode(targetCertFp, controllerCertFp, serverNonce, clientNonce)` and show it. The target user compares and accepts (or rejects). When the controller has no pinned fingerprint (discovery or manual IP), its user must also confirm that the codes match before any input is sent.
3. QR (`veltrix://pair?h=<ip>&p=<port>&fp=<hex target fp>&t=<one-time token>&n=<name>`): controller pins fp; target checks token (single use, 2 min expiry). Target user still approves.
4. A remembered controller still needs an approval tap; a remembered target is pinned by fingerprint on the controller.
Limits: one pairing/session at a time, pairing timeout 60 s, 5 failed attempts per source per minute.
HEARTBEAT every 3 s; peer considered lost after 20 s of silence.

## Session resume
After an accidental link loss the controller reconnects with the previous sessionId (32 hex characters) in the HELLO token field. The target accepts without a new approval only if all hold: within 120 s, same client certificate, matching sessionId, not yet used. The resumed session gets a new sessionId. Explicit stop, disconnect, revoke or disabling Target Mode discards the record. Peers on 0.1.0 do not resume.
