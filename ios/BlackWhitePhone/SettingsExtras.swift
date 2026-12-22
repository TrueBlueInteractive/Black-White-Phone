/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import FamilyControls
import Photos
import StoreKit
import SwiftUI
import UIKit

extension AuthorizationStatus {
    var accessSummary: String {
        #if targetEnvironment(simulator)
        return "Screen Time requires a physical iPhone"
        #else
        if canManageScreenTime { return "Screen Time allowed" }
        return self == .denied ? "Screen Time denied" : "Screen Time access required"
        #endif
    }
}

struct PermissionsScreen: View {
    @Environment(\.scenePhase) private var scenePhase
    @State private var photos = PHPhotoLibrary.authorizationStatus(for: .addOnly)
    @Environment(\.openURL) private var openURL
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @State private var message: String?
    private let showDetox: () -> Void

    init(showDetox: @escaping () -> Void) {
        self.showDetox = showDetox
    }

    var body: some View {
        BWPage(title: "Permissions") {
            BWRow("Screen Time", detail: authorization.authorizationStatus.accessSummary, action: showDetox)
            BWCopy("Used for Focus, limits, schedules and private usage reports. Change access in Settings → Screen Time → Apps with Screen Time Access.", size: 14)
            BWDivider()
            BWRow("Add to Photos", detail: photosStatus, action: openSettings)
            BWCopy("Only used to save a black wallpaper. The app can’t read your library.", size: 14)
            BWRow("Open app settings", action: openSettings)
            BWDivider()
            FeedAppLockSection()
            if let message { BWCopy(message, size: 13) }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { photos = PHPhotoLibrary.authorizationStatus(for: .addOnly) }
        }
    }

    private var photosStatus: String {
        switch photos {
        case .authorized, .limited: "Allowed"
        case .restricted: "Restricted"
        case .denied: "Not allowed"
        case .notDetermined: "Not requested"
        @unknown default: "Check access"
        }
    }

    private func openSettings() {
        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
        openURL(url) { opened in
            if !opened { message = "iPhone Settings could not be opened." }
        }
    }
}

struct SupportScreen: View {
    private enum Step { case donate, share, review }
    static let productIDs = ["tip_small", "tip_medium", "tip_large"]

    @Environment(\.purchase) private var purchase
    @Environment(\.openURL) private var openURL
    @Environment(\.dismiss) private var dismiss
    @Environment(\.dynamicTypeSize) private var dynamicType
    @Environment(\.verticalSizeClass) private var vertical
    @State private var index = 0
    @State private var tips = [Product]()
    @State private var loading = true
    @State private var purchasing = false
    @State private var sharing = false
    @State private var message: String?
    @ScaledMetric(relativeTo: .title) private var titleSize = 26.0

    private var steps: [Step] { tips.isEmpty ? [.share, .review] : [.donate, .share, .review] }
    private var step: Step { steps[index] }
    private var scrollActions: Bool { dynamicType.isAccessibilitySize || vertical == .compact }
    private var reviewPage: URL? {
        // Only offer the App Store action once the listing has an actual numeric ID.
        guard let id = Bundle.main.object(forInfoDictionaryKey: "AppStoreID") as? String,
              !id.isEmpty, id.allSatisfy(\.isNumber) else { return nil }
        return URL(string: "https://apps.apple.com/app/id\(id)?action=write-review")
    }

    private var title: String {
        switch step {
        case .donate: return "Donate?"
        case .share: return "Help others detox?"
        case .review: return reviewPage == nil ? "Have a suggestion?" : "Review or request a feature?"
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Button(action: back) {
                    Image(systemName: "arrow.backward")
                        .font(.system(size: 20)).frame(width: 48, height: 48).contentShape(Rectangle())
                }
                .accessibilityLabel("Back")
                Spacer()
            }
            .padding(.horizontal, 12)
            GeometryReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        if loading {
                            ProgressView("Checking available options…").padding(8)
                        } else {
                            question
                        }
                        if scrollActions { skip }
                    }
                    .padding(.vertical, 12)
                    .padding(.horizontal, 24)
                    .frame(maxWidth: 600)
                    .frame(maxWidth: .infinity, minHeight: proxy.size.height)
                }
                .id(index)
            }
            if !scrollActions { skip.padding(.horizontal, 24).padding(.bottom, 12).frame(maxWidth: 600) }
        }
        .disabled(purchasing)
        .foregroundStyle(BWPalette.ink)
        .background(BWPalette.paper.ignoresSafeArea())
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .bwBackSwipe(perform: back)
        .sheet(isPresented: $sharing) {
            ProjectShare { completed in
                sharing = false
                if completed { advance() }
            }
        }
        .task {
            guard loading else { return }
            #if !targetEnvironment(simulator)
            let products = (try? await Product.products(for: Self.productIDs)) ?? []
            guard !Task.isCancelled else { return }
            tips = products.filter { $0.type == .consumable }.sorted { $0.price < $1.price }
            #endif
            loading = false
        }
    }

    private var skip: some View {
        BWAction(step == .donate ? "Maybe next time" : "Not now", action: advance)
    }

    @ViewBuilder private var question: some View {
        Text(title)
            .font(.system(size: titleSize, weight: .medium))
            .tracking(-titleSize * 0.015)
            .fixedSize(horizontal: false, vertical: true)
            .padding(8)
            .accessibilityAddTraits(.isHeader)
        if step == .donate {
            BWCopy("Black&White Phone is a free, open-source app that helps people scroll less.")
        }
        switch step {
        case .donate:
            ForEach(tips) { tip in
                BWRow(tip.displayName, detail: tip.displayPrice) {
                    guard !purchasing else { return }
                    purchasing = true
                    message = nil
                    Task { await give(tip) }
                }
            }
            if purchasing { BWCopy("Waiting for the App Store…", size: 14) }
        case .share:
            BWRow("Share on social media") { sharing = true }
        case .review:
            if let reviewPage {
                BWRow("Leave a review") { feedback(reviewPage, failure: "Couldn’t open the App Store.") }
            }
            BWRow("Request a feature / report a bug") {
                feedback(URL(string: "mailto:contact@trueblueinteractive.com")!,
                         failure: "Email contact@trueblueinteractive.com")
            }
        }
        if let message { BWCopy(message, size: 14).textSelection(.enabled) }
    }

    private func advance() {
        guard !loading, index + 1 < steps.count else { dismiss(); return }
        message = nil
        index += 1
    }

    private func back() {
        guard !purchasing else { return }
        guard index > 0 else { dismiss(); return }
        message = nil
        index -= 1
    }

    private func feedback(_ url: URL, failure: String) {
        openURL(url) { opened in
            guard opened else { message = failure; return }
            dismiss()
        }
    }

    @MainActor private func give(_ tip: Product) async {
        defer { purchasing = false }
        do {
            switch try await purchase(tip) {
            case .success(.verified(let transaction)):
                await transaction.finish()
                UIAccessibility.post(notification: .announcement, argument: "Thank you for supporting Black&White Phone.")
                advance()
            case .success(.unverified):
                message = "Check your App Store purchase history before trying again."
            case .pending:
                message = "Your tip is awaiting approval."
            case .userCancelled: return
            @unknown default:
                message = "Check your purchase status in the App Store."
            }
        } catch {
            message = "Couldn’t complete the tip. Check your connection or App Store account."
        }
        if let message { UIAccessibility.post(notification: .announcement, argument: message) }
    }
}

private struct ProjectShare: UIViewControllerRepresentable {
    let finish: @MainActor (Bool) -> Void

    func makeUIViewController(context: Context) -> UIActivityViewController {
        let items: [Any] = ["Black&White Phone", URL(string: "https://github.com/TrueBlueInteractive/Black-White-Phone")!]
        let controller = UIActivityViewController(activityItems: items, applicationActivities: nil)
        controller.completionWithItemsHandler = { _, completed, _, _ in
            Task { @MainActor in finish(completed) }
        }
        return controller
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

struct PrivacyPolicyScreen: View {
    private static let paragraphs: [String] = {
        guard let url = Bundle.main.url(forResource: "Privacy", withExtension: "md"),
              let policy = try? String(contentsOf: url, encoding: .utf8) else {
            return ["Couldn’t load the policy. Contact contact@trueblueinteractive.com."]
        }
        return policy.components(separatedBy: "\n\n")
    }()

    var body: some View {
        BWPage(title: "Privacy policy") {
            ForEach(Self.paragraphs, id: \.self) { paragraph in
                if paragraph.hasPrefix("#") {
                    BWSection(String(paragraph.drop(while: { $0 == "#" || $0 == " " })))
                } else {
                    BWCopy(paragraph).textSelection(.enabled)
                }
            }
        }
    }
}
