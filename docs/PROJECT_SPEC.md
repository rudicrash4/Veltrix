# Veltrix — Project Specification

**Document status:** Design baseline v0.1  
**Project phase:** First implementation; see [STATUS.md](STATUS.md).

## 1. Product purpose

Veltrix lets a user operate a nearby Android device from another Android phone. The controller is the initiating device. The target is the device that receives control. Control is one-way: the target does not become a controller of the first device unless the user separately changes roles and starts a new session.

## 2. Supported connection modes

### Bluetooth HID
- Only the controller requires Veltrix.
- Controller advertises as a standard Bluetooth HID keyboard/mouse.
- Target connects using its normal Bluetooth settings.
- No screen preview, screen capture, remote touch injection, or target-side Veltrix features are provided in this mode.
- Runtime checks must confirm that the controller exposes Bluetooth HID Device support.

### Wi-Fi local network
- Veltrix is installed on both phones.
- Both devices can connect through either a user-enabled phone hotspot or the same Wi-Fi router.
- No internet access, cloud account, or relay server is required for a local session.
- Target Mode must be deliberately started on the target.
- Target user approves pairing and each sensitive Android permission.

## 3. Initial platform scope

- Initial compatibility tests: Android 15 (API 35) and Android 16 (API 36).
- Bluetooth HID public API baseline: API 28, subject to OEM implementation and runtime availability.
- A broader minimum Android version is not selected yet. Do not infer it from the HID API alone; settle it after a compatibility and build spike.

## 4. Feature scope

- Mouse/touchpad: pointer movement, primary/secondary click where available, double click, scroll, drag, hold, sensitivity.
- Keyboard: text entry and supported key actions; exact capability depends on connection mode and target API.
- Shortcut panel: configurable combinations, with per-shortcut compatibility notes.
- Wi-Fi screen preview: MediaProjection-based stream.
- Wi-Fi direct-touch mode: taps, double taps, long press, swipe and drag using screen-coordinate mapping.
- Wi-Fi mouse-preview mode: screen preview with a controller-side pointer and translated gestures.
- Target navigation: Home, Back, and Recents only where Android accessibility/global-action APIs permit.
- Volume/media controls: only through supported public APIs and explicit target-side capabilities.
- App launch: only for launchable activities and actions allowed by Android.
- File transfer: separate, authenticated transfer flow with progress, checksum, and resume.
- Optional clipboard synchronization: off by default and explicitly user-controlled.

## 5. Non-goals and exclusions

- No hidden or unattended remote access.
- No bypass of Android permission prompts, lock screens, secure windows, DRM, or protected content.
- No root requirement or exploit-based input injection.
- No internet relay or remote access over arbitrary distances in the initial release.
- No promise that desktop shortcuts work in Android applications.
- No silent file browsing or background clipboard collection.

## 6. Product requirements

1. The target user must be able to see and stop an active session.
2. Pairing must be authenticated and revocable.
3. Control commands must be prioritized over video and file transfer.
4. Disconnecting must stop capture, accessibility-driven control, and network resources.
5. The app must explain unavailable device capabilities instead of presenting broken controls.
6. Low memory usage is a design goal measured on real devices, not an unverified hard guarantee.
7. All user-facing text must be available in Indonesian and English.

## 7. Decisions taken in 0.1.0

- Minimum Android 10 (API 29); compile and target API 36. ABIs `arm64-v8a`, `armeabi-v7a`.
- Application ID `id.veltrix.app`.
- Video: H.264 over a second TLS 1.3 connection. WebRTC was not adopted, to avoid a large dependency. This was not decided by measurement; revisit after profiling.
- Keyboard: standard HID reports over Bluetooth (US layout); Veltrix IME with Accessibility fallback over Wi-Fi.
- Release signing: keystore from GitHub Actions secrets when present. Key custody remains the owner's decision.
