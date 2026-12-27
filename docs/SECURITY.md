# Veltrix — Security and Consent Model

## 1. Security goals

- Only an explicitly paired Controller can control a Target.
- Target user sees and approves pairing and sensitive capabilities.
- Local network traffic is authenticated and encrypted.
- Target can stop a session immediately and revoke saved devices.
- No hidden access, silent capture, or cloud relay.

## 2. Consent boundaries

Target user separately approves:
- Pairing with a controller.
- AccessibilityService enablement in Android Settings.
- MediaProjection screen-capture prompt.
- File-transfer acceptance and destination.
- Optional clipboard synchronization.

The app must explain why each permission is needed before sending the user to system settings.

## 3. Transport security

- TLS 1.3 for the reliable control channel.
- Use platform or well-maintained cryptographic libraries.
- Do not implement cryptographic primitives or key exchange manually.
- Authenticate peers; encryption without peer authentication is insufficient.
- Rotate session keys and invalidate them on disconnect/revocation.
- Pairing code is short-lived and rate-limited.

Video transport must also be encrypted and authenticated; final implementation depends on the selected transport.

## 4. Target visibility and stop behavior

- Show a persistent notification while screen capture is active.
- Show the connected controller identity inside Target Mode.
- Provide Stop Session in the notification and in the app.
- Stop capture and close sockets when user stops, permissions are revoked, or session expires.
- No unattended reconnect, except resuming an approved session as below.

### Decision: session resume (0.2.0)
- **Context:** short Wi-Fi drops ended the session and needed a new approval on the target.
- **Options:** (a) require approval every time; (b) allow a short, single-use resume bound to the controller certificate and the previous session id.
- **Choice:** (b), 120 s window. TLS mutual authentication still applies and a new session id is issued.
- **Trade-off:** someone holding the controller phone can continue the session within the window without the target user tapping again. Stopping the session, revoking the device or disabling Target Mode prevents it. Screen capture consent remains governed by Android.

## 5. Data minimization

- No account or cloud service required.
- Do not collect screen content except during an approved active stream.
- Clipboard sync is off by default.
- Transfer only files explicitly selected by the user.
- Do not log passwords, pairing secrets, file contents, clipboard contents, or screen frames.
- Logs should use redaction and bounded retention.

## 6. Threat considerations

Consider malicious devices on the same Wi-Fi, replayed messages, pairing brute force, oversized payloads, malformed frames, stale sessions, local network spoofing, and compromised target permissions. Validate every message and impose strict resource limits.

## 7. Bluetooth scan and USB (0.3.0)

- `BLUETOOTH_SCAN` is declared `neverForLocation`; location permission is requested only up to Android 11, where scanning requires it.
- Pairing is always confirmed by the Android system dialog.
- USB access to the other phone is granted by the Android USB dialog. The app only registers a HID keyboard/mouse; it reads nothing from the phone.

## 8. Platform limits

Veltrix cannot bypass Android secure-window flags, DRM/protected content, lock-screen protections, permission dialogs, or OS restrictions. Accessibility is powerful and must remain opt-in, visible, and revocable.

## 9. Decision: approval on the target only (0.4.0)
- **Context:** the user wanted "request, approve on target, connected" with no step on the controller.
- **Unchanged:** TLS 1.3 with mutual authentication, per-session keys and ids, commit/reveal code, 60 s approval timeout, rate limit, explicit reject and disconnect.
- **Trade-off:** on a first connection to a discovered or typed address the controller has no pinned key. If both users skip comparing the code, an attacker on the same network could sit in between. The code is shown on both screens for that check; QR pairing pins the target key without it. The controller warns when a saved name appears with a different key.
- **Trusted devices:** automatic accept is per controller certificate, off by default, set only on the target, removed by revoking the device.
