/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

#if os(Linux)
import Foundation
#else
import FamilyControls
import ManagedSettings
import SwiftUI
import UIKit
#endif

// The entry prompt, whole-app lock and Focus each own
// separate named stores. A handoff removes just the requested entry prompt.
@MainActor
final class ReelBreak: ObservableObject {
    static let shared = ReelBreak()

    private struct Choices: Codable {
        var tokens: [FeedTarget: ApplicationToken] = [:]
        var armed = Set<FeedTarget>()
        var paused = false
    }
    private static let key = "bw.feed.choices"
    private let gateName = ManagedSettingsStore.Name("bw.feed-gate")
    private let requestName = ManagedSettingsStore.Name("bw.feed-request")
    private lazy var gate = ManagedSettingsStore(named: gateName)
    private lazy var request = ManagedSettingsStore(named: requestName)
    private var admitted: FeedTarget?
    private(set) var requestGeneration = UUID()
    @Published private var choices = Choices()
    @Published private(set) var message: String?

    var enabled: Bool { !choices.paused && !choices.armed.isEmpty }
    var configured: Bool { !choices.armed.isEmpty }
    func armed(_ app: FeedTarget) -> Bool { choices.armed.contains(app) }
    func enabled(_ app: FeedTarget) -> Bool { enabled && armed(app) }
    var awaitingAccess: Bool { AuthorizationCenter.shared.authorizationStatus == .notDetermined }
    func selection(_ app: FeedTarget) -> ApplicationToken? { choices.tokens[app] }
    func ready(_ app: FeedTarget) -> Bool {
        #if targetEnvironment(simulator)
        return false
        #else
        return choices.tokens[app] != nil && AuthorizationCenter.shared.authorizationStatus.canManageScreenTime
        #endif
    }

    private init() {
        let defaults = UserDefaults.standard
        if let data = defaults.data(forKey: Self.key),
           let saved = try? JSONDecoder().decode(Choices.self, from: data) {
            choices = saved
        } else if let old = defaults.data(forKey: "reelBreak.application"),
                  let token = try? JSONDecoder().decode(ApplicationToken.self, from: old) {
            // Previous Instagram testers retain the selected app. Ask them to
            // opt in to a persistent launch prompt before adding any shield.
            choices.tokens[.instagram] = token
            save()
        }
        defaults.removeObject(forKey: "reelBreak.application")
        defaults.removeObject(forKey: "reelBlocker.automation")
        #if !targetEnvironment(simulator)
        // Older versions installed a second, timed shield. Never leave it on.
        ManagedSettingsStore(named: .init("bw.reel-break")).clearAllSettings()
        #endif
    }

    func select(_ token: ApplicationToken, for app: FeedTarget) -> Bool {
        guard AuthorizationCenter.shared.authorizationStatus.canManageScreenTime else {
            message = "Allow Screen Time access first."
            return false
        }
        guard !choices.tokens.contains(where: { $0.key != app && $0.value == token }) else {
            message = "This app is already linked. Choose a different app or clear the previous selection."
            return false
        }
        if choices.tokens[app] != token { choices.armed.remove(app) }
        choices.tokens[app] = token
        save()
        return true
    }

    func clear(_ app: FeedTarget) {
        choices.armed.remove(app)
        choices.tokens[app] = nil
        save()
    }

    func resetAccess() {
        choices = Choices()
        admitted = nil
        save()
    }

    func arm(_ app: FeedTarget, _ on: Bool) {
        if on {
            guard ready(app) else { return }
            choices.armed.insert(app)
            choices.paused = false
        } else {
            choices.armed.remove(app)
        }
        save()
    }

    func setEnabled(_ on: Bool) {
        choices.paused = !on
        save()
    }

    private func save() {
        FeedShieldNotice.clear()
        // A consumed tap must not survive a change followed by a change back.
        // Preserve a cold-launch request when repairing an unrelated selection.
        requestGeneration = UUID()
        #if !targetEnvironment(simulator)
        let eligible = choices.armed.compactMap { enabled($0) ? selection($0) : nil }
        if let pending = request.shield.applications, !pending.isSubset(of: eligible) {
            request.clearAllSettings()
        }
        #endif
        message = nil
        do {
            UserDefaults.standard.set(try JSONEncoder().encode(choices), forKey: Self.key)
        } catch { message = "Couldn’t save your selection. Choose the app again." }
        sync()
    }

    func sync() {
        #if !targetEnvironment(simulator)
        guard #available(iOS 27.0, *) else { return }
        let status = AuthorizationCenter.shared.authorizationStatus
        guard status.canManageScreenTime else {
            if status == .denied || !enabled { gate.clearAllSettings() }
            return
        }
        let gated = choices.armed.filter { $0 != admitted && enabled }
        let tokens = Set(gated.compactMap { choices.tokens[$0] })
        if tokens.isEmpty {
            gate.clearAllSettings()
        } else {
            gate.shield.applications = tokens
            if gate.shield.applications != tokens {
                message = "Screen Time couldn’t update the prompts. Check access and select the apps again."
            }
        }
        #endif
    }

    func discardRequest() {
        requestGeneration = UUID()
        #if !targetEnvironment(simulator)
        request.clearAllSettings()
        #endif
    }

    // The shield action and app run in separate processes. Focus, a daily
    // limit or a lock can start between the tap and the system approval.
    func canOpen(_ app: FeedTarget) -> Bool {
        guard let token = selection(app) else { return false }
        if #available(iOS 27.0, *) {
            for name in ManagedSettingsStore.stores where name != gateName && name != requestName {
                let store = ManagedSettingsStore(named: name)
                if store.isActive, store.shield.applications?.contains(token) == true { return false }
            }
        }
        return true
    }

    func canRequest(_ app: FeedTarget) -> Bool {
        isShielded(app) && canOpen(app)
    }

    func consumeRequest() -> FeedTarget? {
        #if !targetEnvironment(simulator)
        guard let pending = request.shield.applications, !pending.isEmpty else { return nil }
        request.clearAllSettings()
        guard pending.count == 1, let token = pending.first,
              let app = choices.tokens.first(where: { $0.value == token })?.key,
              canRequest(app) else { return nil }
        return app
        #else
        return nil
        #endif
    }

    func admit(_ app: FeedTarget) -> Bool {
        guard ready(app), let token = selection(app), canOpen(app) else { return false }
        admitted = app
        sync()
        return gate.shield.applications?.contains(token) != true
    }

    func rearm() {
        admitted = nil
        sync()
    }

    func isShielded(_ app: FeedTarget) -> Bool {
        guard #available(iOS 27.0, *), enabled(app), let token = selection(app) else { return false }
        return gate.isActive && gate.shield.applications?.contains(token) == true
    }
}

#if !os(Linux)
struct ReelBreakSection: View {
    let app: FeedTarget
    @ObservedObject private var store = ReelBreak.shared
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @State private var selection = FamilyActivitySelection(includeEntireCategory: false)
    @State private var picking = false
    @State private var requesting = false
    @State private var accessError: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            #if targetEnvironment(simulator)
            BWCopy("Choosing an app requires Screen Time on an iPhone.", size: 14)
            #else
            if authorization.authorizationStatus.canManageScreenTime {
                selectionControls
            } else {
                BWAction(requesting ? "Checking…" : "Allow Screen Time access", primary: true) {
                    requestAccess()
                }
                .disabled(requesting)
            }
            if let message = accessError ?? store.message { BWCopy(message, size: 14) }
            #endif
        }
        .onChange(of: authorization.authorizationStatus) { _, status in
            if status.canManageScreenTime {
                accessError = nil
            } else {
                picking = false
                selection = FamilyActivitySelection(includeEntireCategory: false)
            }
        }
    }

    #if !targetEnvironment(simulator)
    private var selectionControls: some View {
        VStack(alignment: .leading, spacing: 0) {
            if selection.focusItemCount == 0 || picking {
                BWAction("Choose \(app.rawValue)", primary: true) { picking = true }
            } else if selection.focusItemCount == 1, let token = selection.applicationTokens.first {
                Label(token).labelStyle(.titleOnly).padding(8)
                BWCopy("Check that this is \(app.rawValue). Apple hides the name from us.", size: 14)
                BWAction("Enable for \(app.rawValue)", primary: true) {
                    guard store.select(token, for: app) else { return }
                    store.arm(app, true)
                }
                BWAction("Cancel") { selection = FamilyActivitySelection(includeEntireCategory: false) }
            } else {
                BWCopy("Select one app. Leave categories and websites unchecked.", size: 14)
                BWAction("Choose again", primary: true) {
                    selection = FamilyActivitySelection(includeEntireCategory: false)
                    picking = true
                }
            }
        }
        .familyActivityPicker(isPresented: $picking, selection: $selection)
    }

    private func requestAccess() {
        requesting = true
        accessError = nil
        Task { @MainActor in
            defer { requesting = false }
            do {
                try await authorization.requestAuthorization(for: .individual)
                if authorization.authorizationStatus.canManageScreenTime { return }
            } catch {
                // Both denial and an unavailable permission sheet need the same recovery.
            }
            accessError = "Check access for Black&White Phone in Settings → Screen Time."
        }
    }
    #endif
}
#endif
