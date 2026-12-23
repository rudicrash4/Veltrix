# Veltrix — Build and Release Guide

## Current status

This is a planned build process. The repository does not yet contain an Android Gradle project or a working GitHub Actions workflow.

## Build environment

The intended build is performed by GitHub Actions so a local PC is not required.

The workflow will eventually:
1. Check out the repository.
2. Install a pinned JDK.
3. Install Android SDK and the required build tools.
4. Install a pinned Android NDK.
5. Install a pinned Rust toolchain and Android Rust targets.
6. Build Rust native libraries for selected Android ABIs.
7. Run Rust and Kotlin tests.
8. Build the Android APK with Gradle.
9. Upload the APK as a workflow artifact.
10. Attach the APK directly to a GitHub Release when a version tag is pushed.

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

## Next implementation prerequisite

Before writing workflow YAML, create the minimal Gradle project and validate the exact Rust/NDK integration and ABI list in a clean GitHub Actions run.
