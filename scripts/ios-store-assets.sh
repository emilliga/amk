#!/bin/bash
# Capture genuine app screens for the App Store on each supported device family.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/store/screenshots
xcodebuild -project ios/AMK.xcodeproj -scheme AMK -configuration Debug \
  -sdk iphonesimulator -derivedDataPath build/store/DerivedData \
  CODE_SIGNING_ALLOWED=NO build > build/store/build.log 2>&1
xcrun simctl list devices available -j > build/store/devices.json
python3 - <<'PY' > build/store/capture-devices.tsv
import json
from pathlib import Path
devices=[d for group in json.loads(Path('build/store/devices.json').read_text())['devices'].values() for d in group if d.get('isAvailable')]
for family, predicate in [('iphone', lambda n: 'iPhone' in n and 'Pro' in n and 'Max' not in n), ('ipad',lambda n: 'iPad' in n and '13-inch' in n)]:
    matches=[d for d in devices if predicate(d['name'])]
    if not matches: raise SystemExit('Required store screenshot simulator missing: '+family)
    print(f"{family}\t{matches[0]['udid']}")
PY
while IFS=$'\t' read -r family device; do
  xcrun simctl boot "$device" >/dev/null 2>&1 || true
  xcrun simctl bootstatus "$device" -b
  xcrun simctl status_bar "$device" override --time '9:41' --batteryState charged --batteryLevel 100
  xcrun simctl install "$device" build/store/DerivedData/Build/Products/Debug-iphonesimulator/AMK.app
  xcrun simctl launch "$device" com.emili.amk
  sleep 8
  xcrun simctl io "$device" screenshot "build/store/screenshots/amk-${family}-setup.png"
  xcrun simctl shutdown "$device"
done < build/store/capture-devices.tsv
