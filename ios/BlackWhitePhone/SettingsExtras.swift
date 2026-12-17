/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import FamilyControls
import StoreKit
import SwiftUI
import UIKit

struct PermissionsScreen: View {
    @Environment(\.openURL) private var openURL
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @State private var message: String?
    private let showDetox: () -> Void

    // Detox opens through the app's own route, so its favorite changes reach the main screen.
    init(showDetox: @escaping () -> Void) {
        self.showDetox = showDetox
    }

    var body: some View {
        BWPage(title: "Permissions") {
            BWRow("Screen Time", detail: screenTimeStatus, action: showDetox)
            BWRow("Open iPhone Settings", action: openSettings)
            if let message { BWCopy(message, size: 13) }
        }
    }

    private var screenTimeStatus: String {
        #if targetEnvironment(simulator)
        "Requires a physical iPhone"
        #else
        switch authorization.authorizationStatus {
        case .approved: "Allowed"
        case .denied: "Not allowed"
        case .notDetermined: "Access required"
        @unknown default: "Check access"
        }
        #endif
    }

    private func openSettings() {
        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
        openURL(url) { opened in
            if !opened { message = "iPhone Settings could not be opened." }
        }
    }
}

struct RecommendRow: View {
    let label: String
    @Environment(\.colorScheme) private var scheme
    @ScaledMetric(relativeTo: .body) private var size = 18.0

    private static let pitch = "I recommend Black&White Phone™. It blocks Reels and Shorts, and it is free and open source."

    var body: some View {
        if let url = URL(string: "https://trueblueinteractive.com/black-white-phone/") {
            ShareLink(item: url, subject: Text("Black&White Phone"), message: Text(Self.pitch)) { row }
                .buttonStyle(.plain)
        }
    }

    private var row: some View {
        HStack(spacing: 12) {
            Text(label)
                .font(.system(size: size))
                .frame(maxWidth: .infinity, alignment: .leading)
            Image(systemName: "chevron.right")
                .font(.system(size: 14))
                .foregroundStyle(BWPalette(scheme: scheme).muted)
        }
        .padding(8)
        .frame(minHeight: 48)
        .contentShape(Rectangle())
    }
}

// Support asks three questions in turn: a tip, a public post so others find the app, then an email with a request or bug. Tips go through Apple's In-App Purchase and unlock nothing:
// each one is a consumable that is finished as soon as it is paid. Until the products exist in App Store
// Connect the page opens on the second question. There is no App Store review link yet.
struct SupportScreen: View {
    /// Consumables to create in App Store Connect. Google Play uses the same ids.
    static let productIDs = ["tip_small", "tip_medium", "tip_large"]

    @Environment(\.purchase) private var purchase
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @State private var tips: [Product]?
    @State private var thanked = false
    @State private var step = 0

    var body: some View {
        let current = tips?.isEmpty == true ? max(step, 1) : step
        // Nothing shows while the App Store is being asked.
        BWPage(title: tips == nil ? nil : ["Donate?", "Help others detox?", "Request a feature?"][current]) {
            if current == 2 {
                BWRow("Request a feature / report a bug") { openURL(URL(string: "mailto:contact@trueblueinteractive.com")!) }
                BWRow("Not now") { dismiss() }
            } else if current == 1 {
                if thanked { BWCopy("Thank you.") }
                RecommendRow(label: "Share on social media")
                BWRow("Not now") { step = 2 }
            } else if let tips {
                ForEach(tips) { tip in
                    BWRow(tip.displayName, detail: tip.displayPrice) { Task { await give(tip) } }
                }
                BWRow("Maybe next time") { step = 1 }
            }
        }
        .task {
            tips = ((try? await Product.products(for: Self.productIDs)) ?? []).sorted { $0.price < $1.price }
        }
    }

    private func give(_ tip: Product) async {
        guard case .success(.verified(let transaction))? = try? await purchase(tip) else { return }
        await transaction.finish()
        thanked = true
        step = 1
    }
}
