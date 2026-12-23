# Veltrix — Application Scenarios

## Roles

- **Controller:** the phone operated by the user.
- **Target:** the phone being controlled.
- A Wi-Fi session is initiated by Controller and accepted by Target. The target never silently accepts a connection.

## Scenario A — Bluetooth HID

1. User opens Veltrix on Controller.
2. User selects **Bluetooth HID**.
3. Veltrix checks whether Bluetooth is enabled, permissions are granted, and the Android Bluetooth stack exposes the HID Device profile.
4. If unavailable, Veltrix explains that this phone cannot use HID mode and offers Wi-Fi mode.
5. If available, user registers Veltrix as a HID device and selects a paired target from the system device list.
6. Target pairs/connects using its normal Bluetooth settings.
7. User opens Mouse or Keyboard in Veltrix and sends standard HID reports.
8. User disconnects from Veltrix or Android Bluetooth settings.

Limitations: no target app, screen preview, file transfer, remote touch injection, or target-side navigation service.

## Scenario B — Wi-Fi through Controller hotspot

1. User enables a hotspot in Android Settings on either phone. Veltrix does not assume it can toggle hotspot state itself.
2. The other phone joins that hotspot.
3. Both phones open Veltrix.
4. Target user selects **Enable Target Mode**.
5. Target reviews the purpose of Accessibility and screen-capture permissions and grants only the capabilities they want.
6. Controller discovers Target through local discovery. If discovery fails, user scans a QR code or enters the target's local IP and pairing code.
7. Target displays the pairing request with controller identity and requested capabilities.
8. Target user approves. Both sides establish an authenticated encrypted session.
9. Controller selects Screen, Mouse, Keyboard, Shortcuts, or File Transfer.
10. Target shows an active-session notification and a visible Stop Session control.
11. Either side can disconnect. Target cleanup releases capture, sockets, and active adapters.

## Scenario C — Wi-Fi through a router

1. Both phones join the same Wi-Fi network.
2. Target enables Target Mode and grants selected permissions.
3. Controller discovers Target using NSD/mDNS.
4. If client isolation, multicast filtering, or router policy blocks discovery, the user uses QR/IP fallback.
5. Target approves pairing and the encrypted session starts.
6. Controller uses the same Wi-Fi feature set as hotspot mode.

## Scenario D — Direct Touch and Mouse Preview

- **Direct Touch:** the controller shows the target screen; controller taps/swipes are mapped to target coordinates.
- **Mouse Preview:** the controller shows the target screen with a controller-side pointer; pointer actions are translated to supported target gestures.
- User can switch modes without reconnecting.
- Pinch/zoom is capability-gated and must be tested; do not show it as universally supported.

## Scenario E — File transfer

1. User opens File Transfer on Controller.
2. User selects a file through Android's document picker.
3. Target receives a transfer request showing filename and size.
4. Target accepts or rejects.
5. Transfer runs on its own channel with progress, chunk checks, checksum verification, and resume support.
6. Target user chooses the destination using Android's document picker.
7. Transfer completion is reported to both devices.

## Failure and recovery scenarios

- Target rejects pairing: return to device list; do not retry silently.
- Wi-Fi changes or drops: pause session and offer reconnect; invalidate stale session keys.
- Screen-capture permission revoked: stop video immediately; control may continue only if separately authorized and technically available.
- Accessibility disabled: disable touch-control features and explain how to re-enable it.
- Bluetooth HID unsupported: keep Wi-Fi available.
- App process killed: target foreground service must stop or clean up according to Android lifecycle; no hidden auto-reconnect.
