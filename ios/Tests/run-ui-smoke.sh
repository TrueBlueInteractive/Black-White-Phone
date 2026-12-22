#!/bin/bash
set -euo pipefail

ui_smoke_root=$(cd "$(dirname "$0")/../.." && pwd)
cd "$ui_smoke_root"
mkdir -p ios/build

ui_smoke_template=$(xcrun simctl list devices available -j | python3 -c '
import json, sys
devices = [(runtime, device["deviceTypeIdentifier"]) for runtime, group in json.load(sys.stdin)["devices"].items()
           if "iOS" in runtime for device in group
           if device.get("isAvailable") and "iPhone" in device["name"] and device.get("deviceTypeIdentifier")]
if not devices:
    raise SystemExit("No available iPhone simulator found")
# Choose a compact portrait phone over the wide model when possible.
preferred = ["iPhone-13-mini", "iPhone-16e", "iPhone-17e", "iPhone-17", "iPhone-17-Pro", "iPhone-18-Pro"]
def rank(pair):
    runtime, device = pair
    model = device.rsplit(".", 1)[-1]
    return (runtime, -preferred.index(model) if model in preferred else -len(preferred), device)
print(*max(devices, key=rank))
')
read -r ui_smoke_runtime ui_smoke_type <<< "$ui_smoke_template"
ui_smoke_device=$(xcrun simctl create "BlackWhitePhone UI QA $$" "$ui_smoke_type" "$ui_smoke_runtime")
ui_smoke_result_dir=$(mktemp -d)

cleanup_ui_smoke() {
    xcrun simctl shutdown "$ui_smoke_device" 2>/dev/null || true
    xcrun simctl delete "$ui_smoke_device" 2>/dev/null || true
    rm -rf "$ui_smoke_result_dir"
}
trap cleanup_ui_smoke EXIT

xcrun simctl boot "$ui_smoke_device"
xcrun simctl bootstatus "$ui_smoke_device" -b

ui_smoke_status=0
ui_smoke_project=(-project ios/BlackWhitePhone.xcodeproj)
if [ -d ios/BlackWhitePhone.xcworkspace ]; then
    ui_smoke_project=(-workspace ios/BlackWhitePhone.xcworkspace)
fi
xcodebuild test \
    "${ui_smoke_project[@]}" \
    -scheme BlackWhitePhone \
    -configuration Release \
    -destination "platform=iOS Simulator,id=$ui_smoke_device" \
    -derivedDataPath ios/build/ui-derived \
    -resultBundlePath "$ui_smoke_result_dir/ui-smoke.xcresult" \
    -parallel-testing-enabled NO \
    ONLY_ACTIVE_ARCH=YES \
    CODE_SIGNING_ALLOWED=NO \
    2>&1 | tee ios/build/ui-smoke.log || ui_smoke_status=$?

if [ -d "$ui_smoke_result_dir/ui-smoke.xcresult" ]; then
    xcrun xcresulttool export attachments \
        --path "$ui_smoke_result_dir/ui-smoke.xcresult" \
        --output-path ios/build/ui-smoke-attachments || true
    ditto -c -k --sequesterRsrc --keepParent \
        "$ui_smoke_result_dir/ui-smoke.xcresult" ios/build/ui-smoke.xcresult.zip
fi

exit "$ui_smoke_status"
