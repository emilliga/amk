#!/bin/bash
# Run from Terminal with: bash ios/mac-build.sh
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
if ! xcodebuild -version >/dev/null 2>&1; then
  echo "Install full Xcode, open it once, and select it in Xcode > Settings > Locations > Command Line Tools."
  exit 1
fi
if [ -f CHECKSUMS.sha256 ]; then shasum -a 256 -c CHECKSUMS.sha256; fi
mkdir -p build/mac
# A caller can select an installed simulator explicitly using AMK_DESTINATION.
DESTINATION="${AMK_DESTINATION:-}"
if [ -z "$DESTINATION" ]; then
  DEVICE_ID="$(xcrun simctl list devices available -j | python3 -c 'import json,sys; devices=json.load(sys.stdin)["devices"]; print(next((d["udid"] for group in devices.values() for d in group if d.get("isAvailable") and "iPhone" in d["name"]), ""))')"
  if [ -z "$DEVICE_ID" ]; then
    echo "Install an iOS Simulator runtime in Xcode > Settings > Components, then run this script again."
    exit 1
  fi
  DESTINATION="platform=iOS Simulator,id=$DEVICE_ID"
  # Wait for SpringBoard/accessibility before starting the UI runner. Starting
  # parallel simulator clones on the Intel CI host can leave AX uninitialized.
  xcrun simctl boot "$DEVICE_ID" >/dev/null 2>&1 || true
  xcrun simctl bootstatus "$DEVICE_ID" -b
fi
STAMP="$(date +%Y%m%d-%H%M%S)"
# Retain extension launch/crash diagnostics even when XCTest fails.
collect_keyboard_diagnostics() {
  if [ -d "build/mac/AMK-$STAMP.xcresult" ]; then
    xcrun xcresulttool export attachments --path "build/mac/AMK-$STAMP.xcresult" \
      --output-path build/mac/attachments >/dev/null 2>&1 || true
  fi
  if [ -n "${DEVICE_ID:-}" ]; then
    xcrun simctl spawn "$DEVICE_ID" log show --style compact --last 15m \
      --predicate 'process == "AMKKeyboard" OR eventMessage CONTAINS "com.emili.amk.keyboard"' \
      > "build/mac/keyboard-extension-$STAMP.log" 2>&1 || true
  fi
  find "$HOME/Library/Logs/DiagnosticReports" -maxdepth 1 -type f -name '*AMK*' \
    -exec cp {} build/mac/ \; 2>/dev/null || true
}
trap collect_keyboard_diagnostics EXIT
xcodebuild -project ios/AMK.xcodeproj -scheme AMK \
  -destination "$DESTINATION" -derivedDataPath build/mac/DerivedData \
  -parallel-testing-enabled NO -maximum-concurrent-test-simulator-destinations 1 \
  -resultBundlePath "build/mac/AMK-$STAMP.xcresult" \
  CODE_SIGNING_ALLOWED=NO ONLY_ACTIVE_ARCH=YES test 2>&1 | tee "build/mac/AMK-$STAMP.log"
echo "Simulator build and XCTest passed."
