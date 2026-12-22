#!/bin/bash
set -euo pipefail

cd "$(dirname "$0")/../.."
mkdir -p ios/build

# EAS installs CocoaPods before running its post-install hook.
project=(-project ios/BlackWhitePhone.xcodeproj)
if [ -d ios/BlackWhitePhone.xcworkspace ]; then
    project=(-workspace ios/BlackWhitePhone.xcworkspace)
fi

xcodebuild build "${project[@]}" \
    -scheme BlackWhitePhone -configuration Release \
    -destination 'generic/platform=iOS' \
    -derivedDataPath ios/build/device-derived \
    CODE_SIGNING_ALLOWED=NO 2>&1 | tee ios/build/device-build.log
