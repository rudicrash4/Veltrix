# Veltrix — Performance and Memory Plan

## 1. Goals

Low RAM use, responsive input, predictable battery use, and fast cleanup are primary design goals. Numerical targets below are provisional measurement goals, not promises.

## 2. Provisional targets

| Scenario | Initial goal |
|---|---:|
| Idle app, no session | PSS <= 35 MB |
| Controller, input only | PSS <= 65 MB |
| Target service, no video | PSS <= 45 MB |
| Active 720p stream | Measure separately; aim to keep incremental use <= 100 MB |

These numbers must be validated on actual Android 15/16 devices. Codec buffers, graphics memory, vendor services, and system accounting can materially change totals.

## 3. Measurement method

Record:
- Total PSS and private dirty memory.
- Java heap, native heap, graphics memory where observable.
- CPU utilization and thread count.
- Battery drain over a repeatable session.
- Input round-trip latency (median and p95).
- Stream resolution, frame rate, bitrate, dropped frames, and end-to-end latency.
- Memory after disconnect and after repeated connect/disconnect cycles.

Use Android Studio/Perfetto where available and adb dumpsys meminfo when test access permits. Keep a lightweight in-app diagnostic export for phone-only testing.

## 4. Optimization rules

- Event-driven networking; no tight polling.
- Bounded queues and backpressure.
- Prioritize input over video and file transfer.
- Reuse buffers; avoid unnecessary copies.
- Keep only the newest useful video frame when decoding/rendering falls behind.
- Initialize capture, codecs, and file transfer only when requested.
- Limit worker threads.
- Stop and release resources promptly.
- Avoid large image caches and heavyweight UI dependencies.

## 5. Streaming profiles

Test 480p at a conservative frame rate first, then 720p. Adapt bitrate and frame rate to measured network and thermal conditions. Do not force high resolution on a device under load.

## 6. Performance test matrix

- Hotspot and router Wi-Fi.
- Strong, medium, and weak local signal.
- Input-only, video-only, and input plus video.
- Repeated file transfer during control.
- Screen rotation and display-size changes.
- 15-minute and 60-minute sessions.
- Repeated disconnect/reconnect.
- Android 15 and Android 16.

## 7. Acceptance criteria

Do not declare a performance target met until a repeatable test log records device model, OS build, app version, test duration, scenario, and measurement method.

## Measurements: 0.2.0 → 0.3.0 (CI, release build)
| | 0.2.0 | 0.3.0 |
|---|--:|--:|
| APK bytes | 1,020,955 | 1,066,707 (+4.5%) |
| classes.dex | 252,108 | 283,020 |
| libveltrix_core.so arm64 / armv7 | 412,840 / 285,512 | 415,600 / 282,304 |
| resources.arsc | 26,280 | 33,604 |
| PSS, main screen, API 35 emulator (KB) | 15,721 | 16,684 |
| PSS, main screen, API 36 emulator (KB) | 19,182 | 19,067 |

One sample each, so differences of this size in PSS may be noise. The app is **not** smaller than 0.2.0: the new features outweigh the
size savings (dropped metadata and unused languages, Rust `opt-level = "z"`). CPU, latency and battery were not measured.

## Measurements: 0.3.0 -> 0.4.0 (CI, release build, one sample each)
| | 0.3.0 | 0.4.0 |
|---|--:|--:|
| APK bytes | 1,066,707 | 1,069,683 (+0.3%) |
| classes.dex | 283,020 | 294,032 |
| PSS, main screen, API 35 emulator (KB) | 16,684 | 16,640 |
| PSS, main screen, API 36 emulator (KB) | 19,067 | 18,541 |

PSS differences are within noise. CPU, input latency and battery were not measured.
