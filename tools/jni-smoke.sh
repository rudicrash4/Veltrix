#!/usr/bin/env bash
# Loads the host build of the Rust core in a JVM and exercises every JNI signature.
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
mkdir -p "$work/id/veltrix/app/core"
python3 tools/gen-native-stub.py app/src/main/kotlin/id/veltrix/app/core/NativeCore.kt > "$work/id/veltrix/app/core/NativeCore.java"
cargo build --quiet --release --locked --manifest-path rust/Cargo.toml
javac -d "$work" "$work/id/veltrix/app/core/NativeCore.java" tools/Smoke.java
java -Xcheck:jni -cp "$work" Smoke "$PWD/rust/target/release/libveltrix_core.so"
