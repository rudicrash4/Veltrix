# Veltrix

**Local Device Control for Android**

Veltrix is an Android application for controlling one Android device from another over Bluetooth HID, a USB cable or a local Wi-Fi network. It is designed around explicit consent on the target device, low memory use, and no root requirement.

> **Project status: 0.3.0. Changes since 0.2.0 pass unit and emulator tests (Android 15/16) but have not been tested on physical devices.** See the [changelog](CHANGELOG.md) and [implementation status](docs/STATUS.md) before relying on any feature.

## Connection modes

- **Bluetooth HID:** the controller phone acts as a standard Bluetooth keyboard/mouse. The target does not need Veltrix, but both devices must support the required Bluetooth HID roles.
- **USB cable (USB-C to USB-C):** mouse and keyboard only. The controller phone is the USB host; the other phone needs no app. See the limits below.
- **Wi-Fi Hotspot:** both phones run Veltrix and connect through a user-enabled hotspot.
- **Wi-Fi Router:** both phones run Veltrix and connect to the same local network.

Wi-Fi control requires the target user to start Target Mode and grant the required Android permissions. Local control does not require an internet connection or cloud relay.

## Design principles

- Android platform integration in Kotlin; performance-sensitive portable logic in Rust.
- Native Android Views for the initial UI.
- No root access.
- Explicit pairing, consent, encryption, and a visible disconnect control.
- Event-driven communication, bounded queues, reusable buffers, and adaptive screen streaming.
- Indonesian and English UI; adaptive light/dark theme.
- Android 15 and 16 are the initial test targets.

## Documentation

Start with:
1. [Project specification](docs/PROJECT_SPEC.md)
2. [System architecture](docs/SYSTEM_ARCHITECTURE.md)
3. [App scenarios](docs/APP_SCENARIO.md)
4. [Connection protocol](docs/CONNECTION_PROTOCOL.md)
5. [Security model](docs/SECURITY.md)
6. [Performance plan](docs/PERFORMANCE.md)
7. [Feature boundaries](docs/FEATURES.md)
8. [UI/UX guidelines](docs/UI_UX_GUIDELINES.md)
9. [Development roadmap](docs/DEVELOPMENT_ROADMAP.md)
10. [Build guide](docs/BUILD_GUIDE.md)
11. [Wire protocol v1](docs/WIRE_PROTOCOL.md)
12. [Implementation status](docs/STATUS.md)

## Important platform limitations

Android does not grant ordinary applications unrestricted global input injection. Wi-Fi touch control will depend on a user-enabled AccessibilityService and will remain subject to Android restrictions. Text entry may use a user-enabled Veltrix keyboard (IME); arbitrary hardware-key injection into every app is not promised.

Bluetooth HID uses Android's public `BluetoothHidDevice` API where the controller device and its system Bluetooth stack expose that profile. Availability must be checked at runtime; it cannot be assumed for every phone.

Screen sharing uses Android MediaProjection and requires explicit user approval. Secure windows and protected content may be unavailable.

USB mode uses Android Open Accessory 2.0 HID. It needs a controller phone with USB host support, a data cable, the controller in the host role, and a target whose system accepts accessory HID. It has not been verified on physical devices. An app cannot turn a phone into a USB HID *device* without root.

## License

Apache License 2.0. See [LICENSE](LICENSE).
