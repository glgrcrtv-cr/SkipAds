#!/usr/bin/env bash
# Run inside Termux on the phone. No PC needed.
# Downloads the latest arm64 daemon from the public GitHub prerelease,
# stages it on /sdcard, then copies it to /data/local/tmp via rish (Shizuku).
set -euo pipefail

URL="https://github.com/glgrcrtv-cr/SkipAds/releases/download/daemon-latest/skipads-daemon"
STAGE="/sdcard/Download/skipads-daemon"
TARGET="/data/local/tmp/skipads-daemon"

curl -fL --retry 3 -o "$STAGE" "$URL"
rish -c "cp '$STAGE' '$TARGET' && chmod 755 '$TARGET' && ls -l '$TARGET'"
