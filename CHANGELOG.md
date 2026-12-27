# Changelog

## 0.4.0

Based on physical-device feedback for 0.3.0. Tested by unit and emulator tests only; **not re-tested on physical devices**.

**Bluetooth users:** the mouse report gained a horizontal wheel. Remove the pairing on both devices and pair again, otherwise the other device keeps the old description.

### Added
- Mouse settings per connection type: sensitivity, pointer speed, acceleration, vertical and horizontal scroll, Bluetooth report rate, reset. Applied immediately.
- Combo mode: PC keyboard and trackpad together.
- Horizontal scrolling with two fingers.
- Optional automatic accept for a trusted controller, turned on per device on the target (off by default).
- Reconnect to the last Bluetooth host from the control screen.
- From the Wi-Fi mouse screen, switch to a connected Bluetooth or USB mouse.

### Changed
- Trackpad has a fixed 3:4 shape, with separate scroll strip and buttons.
- Bluetooth reports default to 60 per second (was about 90), with a QoS request that allows several reports in a row.
- Wi-Fi connections are approved on the target only. The 6-digit code is still shown for optional comparison.

### Fixed
- A report the Bluetooth or USB stack refused was thrown away, which could lose a click or leave a button held.
- Ctrl/Shift/Alt/Meta held or latched on the on-screen keyboard did not apply to mouse clicks and scrolling.
- A Bluetooth pairing result could be missed while the system pairing dialog was open.

## 0.3.0

Based on physical-device feedback for 0.2.0 (Samsung Galaxy A07, Oppo A18). Tested by unit and emulator tests only; **not re-tested on physical devices**.

### Added
- Bluetooth: scan for nearby devices, pair from inside the app, reconnect to the last host.
- USB cable mode (mouse and keyboard only): this phone is the USB host and registers a HID keyboard/mouse on the other phone (Android Open Accessory 2.0). No root, nothing to install on the other phone.
- One control screen with Mouse, Keyboard and Shortcuts tabs; switching does not drop the connection.
- PC keyboard over Wi-Fi, Fn layer (media keys, Home/End/PgUp/PgDn, Delete).
- Live touch on the screen view: the finger is streamed while it moves.
- Accessibility diagnostic report that can be copied.
- New translucent UI with vector icons.

### Changed
- HID reports are paced and motion is merged while waiting, with a bounded backlog; a low-latency QoS is requested from the Bluetooth stack.
- The video sender stops queueing frames when the viewer falls behind.
- The accessibility service is declared `exported="true"` as in the platform guide (only the system can bind it).
- Only English and Indonesian resources and no unused metadata are packaged.

### Fixed
- With a language or theme chosen in Settings, screens kept the orientation and size they were opened with (a rotated keyboard stayed in portrait layout).
- Editing without the Veltrix keyboard could use stale text and cursor position.
- The pointer jumped by the touch slop distance when a drag started.
- Discovery could stay stuck after being stopped during a resolve.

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
