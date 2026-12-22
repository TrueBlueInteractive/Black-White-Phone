/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import SwiftUI
import FamilyControls

// Remain behind the system picker without navigating away from Home.
@available(iOS 27.0, *)
struct FeedHandoffView: View {
    let handoff: FeedHandoff
    @State private var details = false
    @AppStorage("bw.skipFeedGuide") private var skipGuide = false

    private var feed: String {
        handoff.app == .tiktok ? "the Home feed" : handoff.app.feed
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                switch handoff.step {
                case .guide:
                    heading("Block \(feed)")
                    step(1, "Accept screen sharing when iOS asks.")
                    step(2, "Tap outside the panel to open \(handoff.app.rawValue).")
                    Text("Detection stays on this iPhone. No screen content is saved or sent.")
                        .font(.subheadline)
                        .foregroundStyle(BWPalette.muted)
                        .accessibilityIdentifier("feedSharingPrivacy")
                    BWAction("OK", primary: true) { ReelSession.shared.acceptGuide() }
                    BWRow("How it works", chevron: details ? "chevron.up" : "chevron.down") {
                        details.toggle()
                    }
                    if details {
                        Text("iOS shares the full screen with Black&White Phone. It checks the selected tab, title and video controls for \(feed).")
                            .accessibilityIdentifier("feedSharingDetails")
                        Text("Sharing stops when the blocker detects \(feed), loses track of the app or reaches 10 minutes. Another app may briefly appear when you switch.")
                        if handoff.app == .youtube {
                            Text("YouTube hides its tabs as you scroll. On Home, the blocker waits up to 8 seconds for them to return.")
                        }
                        BWToggle("Skip this guide next time", detail: "iOS will still ask for permission.", isOn: $skipGuide)
                    }
                    cancel
                case .permission:
                    heading("Allow screen sharing")
                    Text("Accept the iOS request. Then tap outside the panel to open \(handoff.app.rawValue).")
                    cancel
                case .approved, .opening:
                    heading("Sharing is on")
                    Text("Tap outside the panel to open \(handoff.app.rawValue). Leave sharing on.")
                    if handoff.step == .approved { cancel }
                case .failed(let reason):
                    heading("Couldn’t open \(handoff.app.rawValue)")
                    Text(reason)
                    Button("Close") { ReelSession.shared.stop() }
                        .frame(minHeight: 44)
                }
            }
            .font(.body)
            .frame(maxWidth: 560, alignment: .leading)
            .padding(28)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .foregroundStyle(BWPalette.ink)
        .background(BWPalette.paper.ignoresSafeArea())
    }

    private func heading(_ title: String) -> some View {
        Text(title)
            .font(.title.weight(.semibold))
            .accessibilityAddTraits(.isHeader)
    }

    private func step(_ number: Int, _ text: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text("\(number).").foregroundStyle(BWPalette.muted)
            Text(text)
        }
        .accessibilityElement(children: .combine)
    }

    private var cancel: some View {
        Button("Cancel") { ReelSession.shared.stop("Screen sharing cancelled.") }
            .frame(minHeight: 44)
    }
}

@available(iOS 27.0, *)
struct ReelBlockerScreen: View {
    let app: FeedTarget
    let isFavorite: Bool
    let addFavorite: () -> Void
    @ObservedObject private var session = ReelSession.shared
    @ObservedObject private var prompts = ReelBreak.shared
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @ObservedObject private var appLock = FeedAppLockStore.shared

    private var feedName: String { app == .tiktok ? "the Home feed" : app.feed }

    private var sessionStatus: String? {
        #if !targetEnvironment(simulator)
        guard prompts.enabled(app) else { return nil }
        #endif
        if let message = session.status[app] { return message }
        guard let token = prompts.selection(app) else { return nil }
        return FeedShieldNotice.recent(for: token)?.explanation(app: app.rawValue, feed: feedName)
    }

    var body: some View {
        BWPage(title: app.rawValue) {
            if let status = sessionStatus {
                BWCopy(status).accessibilityIdentifier("reelSessionStatus")
            }
            if session.current != nil {
                BWAction("Stop session", primary: true) { session.stop() }
            } else {
                #if targetEnvironment(simulator)
                simulatorControls
                #else
                if let token = prompts.selection(app) {
                    protectionControls
                    if authorization.authorizationStatus.canManageScreenTime {
                        if appLock.locked.applicationTokens.contains(token) {
                            BWCopy("Unlock \(app.rawValue) in Black&White Phone → Settings → Permissions before continuing.", size: 14)
                        } else if prompts.enabled(app) {
                            BWAction("Open \(app.rawValue)", primary: true) { _ = session.startFromFavorite(app) }
                            favoriteControls
                            BWDivider()
                            BWSection("When you open \(app.rawValue)")
                            FeedSessionGuide()
                        }
                        if let message = prompts.message { BWCopy(message, size: 14) }
                        BWSection("Selected app")
                        Label(token).labelStyle(.titleOnly).padding(8)
                    } else {
                        ReelBreakSection(app: app)
                    }
                    BWAction("Clear selection") { prompts.clear(app) }
                } else {
                    BWCopy("Block \(feedName) in \(app.rawValue). Choose only \(app.rawValue) in Screen Time.")
                    ReelBreakSection(app: app)
                    BWCopy("Each visit needs screen sharing to detect \(feedName) on this iPhone. No screen content is saved or sent.", size: 14)
                }
                #endif
                FeedPrivacyNote()
            }
        }
    }

    private var protectionControls: some View {
        let enabled = prompts.enabled(app)
        let allowed = authorization.authorizationStatus.canManageScreenTime
        let title = if !enabled {
            "Protection is off"
        } else if allowed && prompts.isShielded(app) {
            "Protection is on"
        } else {
            "Check Screen Time"
        }
        return BWToggle(title, detail: "Block \(feedName)", isOn: Binding(
            get: { prompts.enabled(app) },
            set: { prompts.arm(app, $0) }
        ))
        .disabled(!allowed && !enabled)
    }

    @ViewBuilder private var favoriteControls: some View {
        if isFavorite {
            BWCopy("In Favorites")
        } else {
            BWAction("Add to favorites", action: addFavorite)
        }
    }

    #if targetEnvironment(simulator)
    @ViewBuilder private var simulatorControls: some View {
        if ProcessInfo.processInfo.environment["BW_BAR_TEST"] == "1" {
            BWAction("Simulate feed", primary: true) {
                let feed = BarSample.simulated(app, isFeed: true)
                session.simulate(app, samples: [feed, feed])
            }
            BWAction("Simulate exit") {
                let normal = BarSample.simulated(app, isFeed: false)
                session.simulate(app, samples: [normal, normal] + Array(repeating: nil, count: 10))
            }
            if isFavorite || session.status[app] != nil { favoriteControls }
            BWSection("When you open \(app.rawValue)")
            FeedSessionGuide()
        } else {
            BWCopy("Screen Time protection requires an iPhone.", size: 14)
        }
    }
    #endif
}
