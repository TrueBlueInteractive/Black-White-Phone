/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import SwiftUI
import WebKit

struct FeedSettingsScreen: View {
    let choose: (FeedTarget) -> Void
    @ObservedObject private var prompts = ReelBreak.shared
    @AppStorage("bw.skipFeedGuide") private var skipGuide = false
    @State private var details = false

    var body: some View {
        BWPage(title: "Block infinite feeds") {
            if #available(iOS 27.0, *) {
                BWCopy("Choose an app to block its video feed.", size: 14)
                ForEach(FeedTarget.allCases) { app in
                    BWRow(app.rawValue, detail: app == .tiktok ? "Home video feed" : app.feed,
                          trailing: prompts.selection(app) == nil ? nil : (prompts.enabled(app) ? "On" : "Off")) {
                        choose(app)
                    }
                }
                if let message = prompts.message { BWCopy(message, size: 14) }
                BWDivider()
                BWRow("How it works", chevron: details ? "chevron.up" : "chevron.down") { details.toggle() }
                if details {
                    FeedSessionGuide()
                    BWToggle("Skip the sharing guide", detail: "iOS will still ask for permission.", isOn: $skipGuide)
                    FeedPrivacyNote()
                }
            } else {
                BWCopy("Blocking feeds inside other apps requires iOS 27 or later.")
            }
        }
    }
}

struct FeedSessionGuide: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            BWCopy("1. Open the app from Favorites or the widget. From its own icon, tap Continue.")
            BWCopy("2. Tap OK on the guide, then accept the iOS screen sharing request.")
            BWCopy("3. Tap outside the panel to open the app. Leave sharing on.")
            BWCopy("When a feed is detected, sharing stops. Tap Close on the Screen Time prompt.", size: 14)
            BWCopy("Sharing stops if the controls stay hidden or after 10 minutes. To stop sooner, tap the iOS capture indicator.", size: 14)
        }
    }
}

struct FeedPrivacyNote: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            BWSection("Privacy and limits")
            BWCopy("iOS shares the full screen. This iPhone checks the selected tab, title and video controls. No screen images, text or audio are saved or uploaded.", size: 14)
            BWCopy("The blocker can miss a feed or interrupt a regular video. When you switch apps, sharing may continue briefly, up to 8 seconds if YouTube Home hid its controls.", size: 14)
        }
    }
}

// Only touch the dedicated store when an upgrading user explicitly asks.
// No web views, Safari data or Instagram app data are involved.
struct LegacySignInCleanup: View {
    private static let storeID = UUID(uuidString: "4BDE782C-E5A4-44CB-94C3-208C3C9039BB")!
    @AppStorage("bw.offerSignInCleanup") private var offered = false
    @State private var confirming = false
    @State private var busy = false

    var body: some View {
        if offered {
            BWRow("Clear old Instagram sign-in", detail: "Only data saved by earlier versions of this app") {
                confirming = true
            }
            .disabled(busy)
            .confirmationDialog("Remove old Instagram cookies and website data from Black&White Phone?",
                                isPresented: $confirming, titleVisibility: .visible) {
                Button("Clear data", role: .destructive) {
                    busy = true
                    let store = WKWebsiteDataStore(forIdentifier: Self.storeID)
                    store.removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince: .distantPast) {
                        busy = false
                        offered = false
                    }
                }
            }
        }
    }
}
