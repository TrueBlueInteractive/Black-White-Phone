/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Combine
import FamilyControls
import Foundation
import ManagedSettings

struct FocusMode: Codable {
    var enabled = false
    var selection = FamilyActivitySelection(includeEntireCategory: false)
    var needsSelection = false

    private enum CodingKeys: String, CodingKey {
        case enabled, selection, needsSelection
    }

    init() {}

    init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        enabled = try values.decodeIfPresent(Bool.self, forKey: .enabled) ?? false
        selection = try values.decodeIfPresent(FamilyActivitySelection.self, forKey: .selection)
            ?? FamilyActivitySelection(includeEntireCategory: false)
        needsSelection = try values.decodeIfPresent(Bool.self, forKey: .needsSelection) ?? false
    }
}

enum FocusModeError: LocalizedError {
    case storage, access, selection, noAction, editing

    var errorDescription: String? {
        switch self {
        case .storage: "Couldn’t save these settings. Try reopening the app."
        case .access: "Allow Screen Time access to block selected apps."
        case .selection: "Choose individual apps, not categories or websites."
        case .noAction: "Choose apps before turning this on."
        case .editing: "Turn this off before changing its apps."
        }
    }
}

@MainActor
final class FocusModeStore: ObservableObject {
    static let shared = FocusModeStore(store: "bw.manual-focus", file: "manual-focus.json")
    // Locks the real Instagram and YouTube apps so they're used without Reels in this app.
    // The shield extension checks the same store name.
    static let feedLock = FocusModeStore(store: "bw.feed-lock", file: "feed-lock.json")

    @Published private(set) var mode = FocusMode()
    @Published private(set) var message: String?

    private let settings: ManagedSettingsStore
    private let file: URL?
    private var authorizationObserver: AnyCancellable?
    private var previousAccess = AuthorizationStatus.notDetermined

    private init(store: String, file name: String) {
        settings = ManagedSettingsStore(named: .init(store))
        file = FileManager.default.containerURL(
            forSecurityApplicationGroupIdentifier: "group.dev.blackwhite.phone"
        )?.appendingPathComponent(name)

        do {
            guard let file else { throw FocusModeError.storage }
            mode = try JSONDecoder().decode(FocusMode.self, from: Data(contentsOf: file))
        } catch let error as CocoaError where error.code == .fileReadNoSuchFile {
            settings.clearAllSettings()
        } catch {
            settings.clearAllSettings()
            message = "Couldn’t read your saved apps. Choose them again."
        }

        authorizationObserver = AuthorizationCenter.shared.$authorizationStatus
            .removeDuplicates()
            .sink { [weak self] access in
                guard let self else { return }
                do {
                    try self.refresh(access: access, observedLoss: self.previousAccess == .approved && access != .approved)
                } catch {
                    self.message = error.localizedDescription
                }
                self.previousAccess = access
            }
    }

    func setEnabled(_ enabled: Bool) throws {
        var updated = mode
        if enabled {
            guard AuthorizationCenter.shared.authorizationStatus == .approved else { throw FocusModeError.access }
            guard !updated.needsSelection, !updated.selection.applicationTokens.isEmpty else {
                throw FocusModeError.noAction
            }
            try validate(updated.selection)
        }
        updated.enabled = enabled
        try save(updated)
    }

    func setSelection(_ selection: FamilyActivitySelection) throws {
        guard !mode.enabled else { throw FocusModeError.editing }
        guard AuthorizationCenter.shared.authorizationStatus == .approved else { throw FocusModeError.access }
        try validate(selection)
        var updated = mode
        updated.selection = selection
        updated.needsSelection = false
        try save(updated)
    }

    func refresh(access: AuthorizationStatus, observedLoss: Bool = false) throws {
        if access == .denied || observedLoss {
            var updated = mode
            updated.enabled = false
            updated.needsSelection = updated.needsSelection || !updated.selection.applicationTokens.isEmpty
            updated.selection = FamilyActivitySelection(includeEntireCategory: false)
            // Permission loss releases this mode's store even when its recovery state cannot be written.
            settings.clearAllSettings()
            mode = updated
            try write(updated)
        } else if access == .approved {
            if mode.enabled {
                guard !mode.needsSelection else {
                    try setEnabled(false)
                    return
                }
                do {
                    try validate(mode.selection)
                } catch {
                    try setEnabled(false)
                    return
                }
            }
            apply(mode)
        }
    }

    private func validate(_ selection: FamilyActivitySelection) throws {
        guard !selection.applicationTokens.isEmpty,
              selection.categoryTokens.isEmpty, selection.webDomainTokens.isEmpty else {
            throw FocusModeError.selection
        }
    }

    private func save(_ updated: FocusMode) throws {
        // Persist ownership before applying a shield so relaunch can reconcile interrupted changes.
        try write(updated)
        mode = updated
        apply(updated)
        message = nil
    }

    private func write(_ updated: FocusMode) throws {
        guard let file else { throw FocusModeError.storage }
        do {
            try JSONEncoder().encode(updated).write(to: file, options: .atomic)
        } catch {
            throw FocusModeError.storage
        }
    }

    private func apply(_ mode: FocusMode) {
        let shouldBlock = mode.enabled && !mode.needsSelection
        if shouldBlock && AuthorizationCenter.shared.authorizationStatus != .approved { return }
        let apps = shouldBlock ? mode.selection.applicationTokens : nil
        if settings.shield.applications != apps { settings.shield.applications = apps }
    }
}
