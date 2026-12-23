# Veltrix — System Architecture

**Status:** Architecture baseline v0.1  
**Implementation status:** Implemented in 0.1.0; see [STATUS.md](STATUS.md). Where this baseline lists video transport as open, 0.1.0 uses H.264 over TLS/TCP ([WIRE_PROTOCOL.md](WIRE_PROTOCOL.md)).

## 1. Architecture summary

Veltrix uses a **Rust-first hybrid architecture**:

- **Kotlin:** Android UI, lifecycle, permissions, Bluetooth HID APIs, AccessibilityService, MediaProjection, MediaCodec, Android network discovery, notifications, and system integration.
- **Rust:** transport-independent control model, input normalization, session/protocol logic, bounded queues, file-transfer engine, checksums, and reusable data processing.
- **JNI:** a small, explicit boundary between Kotlin and Rust. Keep calls coarse-grained; do not cross JNI for every pixel or every tiny event.
- **Android Views:** initial UI toolkit. Jetpack Compose is not part of the first implementation plan.
- **C++:** not required for the initial design.

## 2. High-level components

```text
Veltrix Android App
├── UI (Kotlin / Android Views)
│   ├── Home, Devices, Mouse, Keyboard, Screen
│   └── Shortcuts, File Transfer, Settings
├── Android Platform Layer (Kotlin)
│   ├── Bluetooth HID Device adapter
│   ├── AccessibilityService adapter
│   ├── MediaProjection + MediaCodec
│   ├── NSD/mDNS discovery
│   ├── Lifecycle, permissions, foreground services
│   └── Insets, notifications, system integration
├── Session & Transport Layer
│   ├── Pairing and device identity
│   ├── Authenticated control channel
│   ├── Independent video channel
│   └── Independent file-transfer channel
└── Rust Core (via JNI)
    ├── Input event model and normalization
    ├── Session state machine
    ├── Protocol framing and validation
    ├── Priority queues / backpressure
    ├── File transfer / checksums
    └── Resource and buffer management
```

## 3. Process roles

### Controller role
- Displays available targets and connection status.
- Generates mouse, keyboard, shortcut, navigation, and touch commands.
- Displays the target's screen stream in Wi-Fi mode.
- Sends and receives files only through an explicitly opened transfer session.
- Does not accept control commands from the target during a normal session.

### Target role
- Must be explicitly enabled by the target user.
- Displays pairing and permission explanations.
- Hosts the authenticated local session.
- Uses AccessibilityService only after the user enables it in Android Settings.
- Starts MediaProjection only after the system consent dialog is approved.
- Displays a persistent foreground notification while screen capture is active, as required by Android.
- Offers a visible Stop Session action.

## 4. Kotlin platform adapters

Keep platform-specific operations behind interfaces so Rust does not depend on Android framework classes.

- `BluetoothHidAdapter`: registration, profile state, reports, capability diagnostics.
- `AccessibilityInputAdapter`: supported gestures and global actions.
- `ScreenCaptureAdapter`: MediaProjection lifecycle and MediaCodec output.
- `LocalDiscoveryAdapter`: NSD/mDNS registration and discovery.
- `PermissionStateAdapter`: current permission/capability state.
- `FileAccessAdapter`: Android Storage Access Framework integration.

The adapters must report capability and failure states explicitly. Never assume an OEM device implements every optional profile or behavior.

## 5. Rust core boundaries

Rust owns deterministic, platform-independent logic:
- typed control messages;
- validation and size limits;
- sequence numbers and session state;
- priority scheduling;
- bounded queues and backpressure;
- chunked transfer, hashes, and resume metadata;
- configuration parsing.

Rust does not directly call Android APIs. Kotlin owns all Android framework interaction.

## 6. Networking

- Local discovery: Android NSD/mDNS where available.
- Pairing fallback: QR or short pairing code, with manual IP entry as a recovery path.
- Control channel: authenticated encrypted reliable channel, initially TCP with TLS 1.3.
- File transfer: separate logical channel and bounded chunk stream; never block input processing.
- Video: independent channel and queue. Candidate transports are WebRTC (DTLS-SRTP) or a smaller encrypted media transport. Final selection is an architecture decision gate after measuring RAM, latency, loss recovery, and implementation complexity on target devices.
- No cloud dependency.

## 7. Screen pipeline

Target:
1. User approves MediaProjection.
2. Kotlin starts the correctly typed foreground service.
3. MediaProjection supplies frames to a virtual display.
4. MediaCodec encodes frames (initial candidate: H.264).
5. Encoded frames are passed to the video transport using bounded buffers.

Controller:
1. Receives and decodes frames.
2. Renders the latest useful frame.
3. Drops stale frames rather than building a long queue.
4. Maps touch coordinates to the target's reported display dimensions and orientation.

Resolution and frame rate adapt to network quality, device load, and user settings. Initial test profiles should include low-bandwidth 480p and a moderate 720p profile; these are test profiles, not guaranteed performance levels.

## 8. Input pipeline

Controller UI -> normalized event -> Rust validation/sequence -> prioritized control transport -> Target Kotlin adapter -> Android API.

For Wi-Fi:
- Touch actions are mapped to target display coordinates.
- AccessibilityService dispatches supported gestures.
- A Veltrix IME may provide text entry after the user enables and selects it.
- Arbitrary global hardware-key injection is not promised.

For Bluetooth:
- Kotlin sends standard HID reports through BluetoothHidDevice.
- Target behavior is determined by its Bluetooth HID Host support and Android input handling.

## 9. Resource management

- Event-driven; no periodic polling loop for session traffic.
- Bounded queues for control, video, and file data.
- Control queue has highest priority.
- Reuse byte buffers and avoid frame copies where possible.
- Limit worker threads; avoid one thread per feature.
- Release MediaProjection, VirtualDisplay, MediaCodec, sockets, and JNI resources immediately on stop/disconnect.
- Initialize video and file-transfer components lazily.
- No persistent target service when Target Mode is off.

## 10. Android window and UI behavior

- Adaptive light/dark theme.
- Android Views with vector assets.
- During an active control surface, request immersive-sticky hiding of the navigation bar where allowed.
- Respect WindowInsets, status bar, display cutout, and bottom gesture area. Keep the header below the status-bar inset.
- Android may temporarily reveal system bars; the app cannot override system policy.

## 11. Build and native integration

- Gradle Android project with Kotlin.
- Rust Android library built for required ABIs using a pinned Rust toolchain and Android NDK.
- cargo-ndk or an equivalent reproducible NDK build integration is a candidate; validate exact versions in a small build spike before locking workflow YAML.
- JNI API should be versioned and tested.
- GitHub Actions will build APKs and attach release APKs to GitHub Releases after the project compiles and tests pass.

## 12. Architecture decision gates

1. Prove BluetoothHidDevice registration and host pairing on actual controller hardware.
2. Prove AccessibilityService gesture control on Android 15 and 16.
3. Prove MediaProjection consent and foreground-service lifecycle on Android 15 and 16.
4. Compare video transport candidates using measured PSS, CPU, latency, and packet-loss behavior.
5. Lock minSdk, ABI list, package ID, and release signing after build validation.
