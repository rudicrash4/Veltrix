# Veltrix — Development Roadmap

**Current state:** features from all phases are written; device verification is outstanding. Unchecked items below have not been verified. See [STATUS.md](STATUS.md).

## Phase 0 — Design baseline
- [x] Choose product name: Veltrix.
- [x] Define Controller and Target roles.
- [x] Define Bluetooth HID and local Wi-Fi modes.
- [x] Support hotspot and shared router networks in the design.
- [x] Define consent, security, and Android platform boundaries.
- [x] Create project documentation.
- [ ] Review and approve open architecture decisions.

## Phase 1 — Build foundation
- [ ] Create minimal Android Gradle project.
- [ ] Pin JDK, Gradle, Android Gradle Plugin, NDK, and Rust toolchain versions.
- [ ] Build a no-feature debug APK with GitHub Actions.
- [ ] Add unit-test and lint jobs.
- [ ] Confirm direct APK release attachment workflow.

## Phase 2 — Device capability diagnostics
- [ ] Android 15/16 permission and API diagnostics.
- [ ] Bluetooth HID profile availability check.
- [ ] Local network discovery test.
- [ ] Accessibility gesture proof of concept.
- [ ] MediaProjection lifecycle proof of concept.

## Phase 3 — Basic Bluetooth HID
- [ ] Register HID Device profile.
- [ ] Pair with a known HID Host.
- [ ] Mouse reports and keyboard reports.
- [ ] Reconnect and cleanup tests.

## Phase 4 — Secure Wi-Fi control
- [ ] Target Mode and consent UX.
- [ ] Pairing and TLS control channel.
- [ ] Input message protocol.
- [ ] Accessibility gesture control.
- [ ] Text entry strategy and IME prototype.

## Phase 5 — Screen streaming
- [ ] MediaProjection and MediaCodec.
- [ ] Compare video transports.
- [ ] Direct Touch and Mouse Preview.
- [ ] Adaptive quality and bounded queues.

## Phase 6 — Additional features
- [ ] Navigation/media actions.
- [ ] File transfer with checksum/resume.
- [ ] Optional clipboard sync.
- [ ] Custom shortcuts and compatibility labels.

## Phase 7 — Stabilization
- [ ] RAM/CPU/battery profiling.
- [ ] Android 15 and 16 regression tests.
- [ ] Security review and permission-flow review.
- [ ] Release signing and GitHub Releases.
