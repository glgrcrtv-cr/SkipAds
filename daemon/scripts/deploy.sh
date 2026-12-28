#!/usr/bin/env bash
# Pushes the release binary to the phone, same pattern as social-tuner's installer.
set -euo pipefail
cd "$(dirname "$0")/.."
BIN=target/aarch64-linux-android/release/skipads-daemon
adb push "$BIN" /data/local/tmp/skipads-daemon
adb shell chmod 755 /data/local/tmp/skipads-daemon
