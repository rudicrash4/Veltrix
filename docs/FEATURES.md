# Veltrix — Feature Matrix and Platform Boundaries

| Feature | Bluetooth HID | Wi-Fi |
|---|---|---|
| Mouse movement/buttons | Yes, if HID roles supported | Gesture-based approximation via Accessibility |
| Keyboard | Standard HID reports | Text through optional IME; limited supported actions |
| Screen preview | No | Yes, after MediaProjection consent |
| Direct touch | No | Yes, for supported gestures via Accessibility |
| Mouse preview | No | Yes, controller-side pointer translated to gestures |
| Home / Back / Recents | Depends on target's HID/system behavior | Accessibility global actions where allowed |
| Volume/media | Depends on target HID/system behavior | Supported public APIs only |
| File transfer | No | Yes, separately accepted |
| Clipboard sync | No | Optional, off by default |
| Target companion app | Not required | Required |

## Keyboard boundary

Bluetooth HID is the mode intended to behave like a physical keyboard. In Wi-Fi mode, an ordinary Android app cannot inject arbitrary hardware key events into every other app. A Veltrix Input Method Service can provide text entry after the user enables and selects it. Accessibility may support a limited set of navigation/actions. Do not advertise universal Ctrl/Alt/Fn/F-key support in Wi-Fi mode.

## Mouse boundary

Wi-Fi mouse mode is not a privileged system mouse driver. It renders a pointer on the controller's preview, or in "Mouse only" mode as an Accessibility overlay on the target, and converts clicks, drags, and scrolling into supported target gestures. App-specific behavior may vary.

## Screen boundary

MediaProjection is user-approved screen capture. Some secure or protected surfaces may appear blank or be unavailable. System dialogs and protected content are not guaranteed to stream or accept remote interaction.

## Compatibility diagnostics

Before a feature is enabled, show:
- Supported / unsupported / permission required / temporarily unavailable.
- Which Android permission or system setting is needed.
- A safe fallback (for example, Wi-Fi when Bluetooth HID is unavailable).

## 0.3.0 boundaries
| Mode | Mouse | Keyboard | Screen | Files |
|---|---|---|---|---|
| Bluetooth HID | yes | full PC layout | no | no |
| USB cable | yes | full PC layout | no | no |
| Wi-Fi, Accessibility only | pointer overlay | text, basic editing, Ctrl+A/C/X/V, Esc, Alt/Meta+Tab | yes | yes |
| Wi-Fi with Veltrix keyboard | pointer overlay | key events to the focused field (apps decide what they honor) | yes | yes |

## 0.4.0 pointer behaviour
| Action | Bluetooth / USB (real mouse) | Wi-Fi (touch through Accessibility) |
|---|---|---|
| Move | mouse pointer | drawn cursor |
| Left click, drag | mouse button 1 | tap, finger held |
| Right click | mouse button 2 | long press |
| Middle click | mouse button 3 | not available |
| Scroll, two directions | wheel and horizontal wheel | swipe at the cursor |
| Modifier + click | yes | no |

Android gives an ordinary app no way to inject mouse events into another app, so Wi-Fi cannot match a real mouse (web apps such as Blockbench see touches).
