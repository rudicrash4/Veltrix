# Veltrix — UI/UX Guidelines

## 1. Visual direction

- Clean, compact, technical, and low-clutter.
- Adaptive light/dark theme.
- Maximum three active palette roles at once: background/surface, text/neutral, and one accent. Use opacity/tonal variants rather than introducing extra bright hues.
- Initial design tokens: dark base `#151922`, light surface `#F2F4F8`, accent `#3987F6`. Validate contrast before implementation.
- Use SVG/vector source assets; convert to Android VectorDrawable or build-time vector assets. Do not add a heavyweight runtime SVG renderer.
- No emoji as interface icons.

## 2. Navigation structure

Main destinations:
1. Home — connection state and quick actions.
2. Devices — discovered and saved targets.
3. Mouse — touchpad, buttons, scroll, sensitivity.
4. Keyboard — text entry and supported keys.
5. Screen — Direct Touch / Mouse Preview.
6. Shortcuts — presets and user-defined supported combinations.
7. File Transfer — explicit send/receive requests and progress.
8. Settings — language, theme, permissions, pairing, quality, diagnostics.

## 3. Connection and role clarity

- Label Controller and Target roles clearly.
- Target Mode must have a visible enabled/disabled state.
- Show connection method: Bluetooth HID, Hotspot, or Router Wi-Fi.
- Show capability limitations before the user starts a session.
- Never make permission status look like a connection failure.

## 4. Active session

- Show target name and session status.
- Provide a prominent disconnect/stop action.
- Distinguish video quality and input connection status.
- Keep controls reachable with one hand where practical.
- Provide a visible indicator when screen capture is active.

## 5. Window behavior

- During control surfaces, request immersive-sticky navigation-bar hiding where Android permits.
- Respect status bar and display-cutout insets. Header must never overlap clock, battery, or signal indicators.
- Respect bottom gesture/navigation inset.
- System bars may temporarily reappear due to OS policy.

## 6. Accessibility and localization

- Every icon-only control has a content description.
- Minimum touch target should follow Android accessibility guidance.
- Support Indonesian and English from the first UI implementation.
- Avoid text embedded in raster images.
- Include clear permission explanations and error recovery instructions.
