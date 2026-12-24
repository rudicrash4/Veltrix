# Veltrix — Build and Release Guide

## Current status

`.github/workflows/android.yml` runs on every push: JDK 17, Gradle 8.11.1, AGP 8.9.1, Kotlin 2.0.21, NDK 27.2.12479018, Rust 1.97.0, cargo-ndk 3.5.4. It runs `cargo test`, a JNI smoke test (`tools/jni-smoke.sh`), builds the native libraries, runs Kotlin unit tests and Android lint, builds debug and release APKs and uploads them as the `veltrix-apk` artifact. The `emulator` job runs instrumented tests and a release-APK smoke test on API 35 and 36 (`tools/emulator-test.sh`). After both pass, a push to `main` publishes `v<versionName>` as a GitHub Release if it does not exist yet; pushing a `v*` tag does the same for that tag. The `build-logs` artifact keeps the logs; errors also appear as run annotations.

Without signing secrets the release APK is signed with a debug key kept in the Actions cache. Builds install over each other while the cache survives (GitHub evicts entries unused for 7 days); otherwise, and when coming from 0.1.0, uninstall first (this also resets the Accessibility permission). The Release is marked as a pre-release.

To sign releases, add the repository secrets `VELTRIX_KEYSTORE_BASE64`, `VELTRIX_KEYSTORE_PASSWORD`, `VELTRIX_KEY_ALIAS` and `VELTRIX_KEY_PASSWORD`. Keep a backup of the keystore outside GitHub.

## Reproducibility

- Pin toolchain versions rather than using floating latest versions.
- Cache Gradle and Cargo dependencies safely.
- Do not commit generated build output.
- Keep build logs available for diagnosis.
- Fail the workflow if tests or native linking fail.

## Signing

- Debug builds may use the standard debug signing configuration for device testing.
- A distributable release should use a user-controlled release keystore stored only in GitHub Actions Secrets.
- Never commit keystore files, passwords, or signing credentials.
- Signing strategy and key backup must be decided before the first public release.

## Phone-only workflow

Repository edits, workflow runs, logs, artifacts, and Releases should be accessible through GitHub's mobile website/app. The APK should be attached directly to the Release, not only placed inside a ZIP.
