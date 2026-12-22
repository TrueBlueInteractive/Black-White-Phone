/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import FamilyControls
import ManagedSettings
import SwiftUI
import UIKit

// The named store itself holds the lock across launches. Never recreate a
// shield from a draft, a previous permission grant or an old preference.
@MainActor
final class FeedAppLockStore: ObservableObject {
    static let shared = FeedAppLockStore()
    private lazy var settings = ManagedSettingsStore(named: .init("bw.feed-app-lock"))
    @Published private(set) var locked = FamilyActivitySelection(includeEntireCategory: false)
    @Published private(set) var error: String?

    private init() {}

    func refresh(access: AuthorizationStatus, observedLoss: Bool = false) {
        #if !targetEnvironment(simulator)
        if observedLoss || access == .denied {
            unlock()
        } else {
            readLock()
        }
        #endif
    }

    fileprivate func lock(_ selection: FamilyActivitySelection) {
        guard AuthorizationCenter.shared.authorizationStatus.canManageScreenTime else {
            error = "Allow Screen Time access, then choose the apps again."
            return
        }
        if let warning = Self.selectionError(selection) {
            error = warning
            return
        }
        settings.shield.applications = selection.applicationTokens
        readLock()
        if locked.applicationTokens != selection.applicationTokens {
            unlock()
            if error == nil { error = "Screen Time couldn’t lock these apps. Choose them again." }
        }
    }

    fileprivate func unlock() {
        // This path must stay available even when permission is unresolved.
        settings.clearAllSettings()
        readLock()
        if !locked.applicationTokens.isEmpty {
            error = "Screen Time still shows a lock. Try unlocking again or revoke access in Settings → Screen Time."
        }
    }

    fileprivate static func selectionError(_ selection: FamilyActivitySelection) -> String? {
        guard !selection.applicationTokens.isEmpty, selection.categoryTokens.isEmpty,
              selection.webDomainTokens.isEmpty else {
            return "Choose individual apps only. Deselect any categories or websites."
        }
        return selection.shieldLimitMessage == nil ? nil : "Choose up to 50 individual apps."
    }

    private func readLock() {
        let tokens = settings.shield.applications ?? []
        if locked.applicationTokens != tokens { locked.applicationTokens = tokens }
        error = nil
    }
}

struct FeedAppLockSection: View {
    @Environment(\.openURL) private var openURL
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @ObservedObject private var store = FeedAppLockStore.shared
    @State private var draft = FamilyActivitySelection(includeEntireCategory: false)
    @State private var picking = false
    @State private var requesting = false
    @State private var accessError: String?

    private var allowed: Bool { authorization.authorizationStatus.canManageScreenTime }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            BWSection("Optional app lock")
            #if targetEnvironment(simulator)
            BWCopy("App locking requires Screen Time on a physical iPhone.", size: 14)
            #else
            if !store.locked.applicationTokens.isEmpty {
                BWCopy(allowed ? "App lock on" : "App lock saved · Check Screen Time access")
                BWAction("Unlock now", primary: true) {
                    if allowed { draft = store.locked }
                    store.unlock()
                }
                if allowed { SelectedTokensList(selection: store.locked) }
                BWCopy("Unlocking here leaves Focus, daily limits and schedules in place.", size: 14)
            } else {
                BWCopy("A lock blocks the entire app, including messages. Unlock it here to use feed blocking.", size: 14)
                if allowed {
                    selectionControls
                } else {
                    accessControls
                }
            }
            if let message = store.error ?? accessError {
                BWCopy(message, size: 14)
            }
            #endif
        }
        .onAppear { store.refresh(access: authorization.authorizationStatus) }
        .onChange(of: authorization.authorizationStatus) { old, new in
            if new.canManageScreenTime { accessError = nil }
            if old.canManageScreenTime && !new.canManageScreenTime {
                picking = false
                draft = FamilyActivitySelection(includeEntireCategory: false)
            }
        }
    }

    @ViewBuilder private var selectionControls: some View {
        let empty = draft.focusItemCount == 0
        BWRow(empty ? "Choose apps to lock" : "Change selection", detail: "Individual apps only") {
            picking = true
        }
        .familyActivityPicker(isPresented: $picking, selection: $draft)
        if !empty {
            if let warning = FeedAppLockStore.selectionError(draft) {
                BWCopy(warning, size: 14)
            } else {
                SelectedTokensList(selection: draft)
                BWCopy("Every selected app will stay locked until you unlock it here. Keep Phone, Settings and Black&White Phone available.", size: 14)
                BWAction("Lock selected apps", primary: true) { store.lock(draft) }
            }
            BWAction("Clear selection") { draft = FamilyActivitySelection(includeEntireCategory: false) }
        }
    }

    @ViewBuilder private var accessControls: some View {
        BWAction(requesting ? "Checking…" : "Allow Screen Time access") {
            requesting = true
            accessError = nil
            Task { @MainActor in
                defer { requesting = false }
                do {
                    try await authorization.requestAuthorization(for: .individual)
                    store.refresh(access: authorization.authorizationStatus)
                    if !allowed { accessError = "Screen Time access is unavailable." }
                } catch {
                    accessError = "Check access for Black&White Phone in Settings → Screen Time."
                }
            }
        }
        .disabled(requesting)
        if authorization.authorizationStatus == .denied,
           let settings = URL(string: UIApplication.openSettingsURLString) {
            BWRow("Open iPhone Settings") { openURL(settings) }
        }
    }
}
