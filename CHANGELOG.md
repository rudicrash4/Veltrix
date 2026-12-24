# Changelog

## 0.2.0

Based on physical-device feedback for 0.1.0 (Samsung Galaxy A07, Android 16; Oppo A18). The changes below have **not** been re-tested on physical devices.

### Added
- Bluetooth mouse: bordered touchpad, separate vertical scroll strip, hold buttons.
- Full PC keyboard layout in portrait and landscape, sticky and held modifiers, rotate button.
- Wi-Fi "Mouse only" mode with a pointer overlay on the target, independent of screen mirroring.
- Controller foreground service and Wi-Fi low-latency lock; wake locks on the target while a session is approved.
- Automatic reconnect after an accidental link loss (120 s window, see [SECURITY](docs/SECURITY.md)).
- Accessibility status (off / enabled but not connected / working), self test, guidance for restricted settings, diagnostics counters, and error messages shown on the controller.
- Emulator tests (Android 15 and 16) and a JNI smoke test in CI.

### Changed
- Bluetooth mouse movement is merged when reports queue up, to reduce delay.
- Heartbeat every 3 s, link considered lost after 20 s (was 5 s / 15 s).
- Adaptive bitrate when the network falls behind; shorter video queue; low-latency codec hints; encoder restart after a failure.

### Fixed
- A missing Accessibility callback could block all later gestures.
- Light mode showed white status bar icons on a white background.
- A double tap on the touchpad sent three clicks (found by testing this version before release).

## 0.1.0

First implementation: Bluetooth HID mouse/keyboard/shortcuts, encrypted and paired Wi-Fi control, Target Mode, screen mirroring, file transfer, clipboard, diagnostics.
