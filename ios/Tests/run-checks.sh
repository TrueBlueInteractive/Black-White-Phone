#!/bin/bash
set -euo pipefail

cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
python3 ios/Tests/check-project.py
# Parse every source on Linux too. Apple framework type checking requires Xcode.
swiftc -frontend -parse ios/*/*.swift
swiftc ios/Shared/Favorite*.swift ios/Tests/FavoriteChecks.swift -o "$work/favorites"
"$work/favorites"
swiftc ios/Shared/SupportHistory.swift ios/Tests/SupportHistoryChecks.swift -o "$work/support"
"$work/support"
swiftc ios/BlackWhitePhone/{BarDetector,FeedTarget}.swift ios/Tests/BarDetectorChecks.swift -o "$work/bar"
"$work/bar"
swiftc ios/Shared/UsageWindows.swift ios/Tests/UsageWindowChecks.swift -o "$work/usage"
"$work/usage"
swiftc ios/Shared/FocusPolicy.swift ios/Tests/FocusPolicyChecks.swift -o "$work/focus"
"$work/focus"
if [[ $(uname -s) == Linux ]]; then
    swiftc -swift-version 5 ios/Shared/Focus{Mode,Policy,Rules,SwitchStatus}.swift \
        ios/Tests/FocusStore/*.swift -o "$work/focus-store"
    "$work/focus-store"
    swiftc -swift-version 5 -D FEED_SESSION_CHECKS ios/BlackWhitePhone/{BarDetector,FeedTarget,ReelBreak,ReelSession}.swift \
        ios/Shared/FeedShieldNotice.swift ios/ShieldAction/ShieldActionHandler.swift ios/Tests/BarDetectorChecks.swift \
        ios/Tests/FeedSession/*.swift -o "$work/feed-session"
    XDG_CONFIG_HOME="$work/paused" "$work/feed-session" --paused
    XDG_CONFIG_HOME="$work/enabled" "$work/feed-session"
fi
