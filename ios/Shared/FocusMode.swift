/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation
#if os(Linux)
import Glibc
#else
import Combine
import Darwin
import FamilyControls
import ManagedSettings
import WidgetKit
#endif

struct FocusMode: Codable, Equatable {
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

    var itemCount: Int { selection.focusItemCount }
    var hasSelection: Bool { itemCount > 0 }
    var selectionSummary: String { selection.focusSummary }
}

enum FocusModeError: LocalizedError {
    case storage, damaged, access, noAction

    var errorDescription: String? {
        switch self {
        case .storage: "Couldn’t load or save Focus settings. Try reopening Black&White Phone."
        case .damaged: "Couldn’t read your saved Focus apps. Choose them again."
        case .access: "Open Black&White Phone and allow Screen Time access first."
        case .noAction: "Open Black&White Phone and choose apps to block first."
        }
    }
}

@MainActor
final class FocusModeStore: ObservableObject {
    static let shared = FocusModeStore()

    @Published private(set) var mode = FocusMode()
    @Published private(set) var message: String?

    private let settings = ManagedSettingsStore(named: .init("bw.manual-focus"))
    private var authorizationObserver: AnyCancellable?
    private var previousAccess = AuthorizationStatus.notDetermined
    private var restoring: Task<Void, Never>?

    private init() {
        Self.clearLegacyFeedLock()
        do {
            mode = try Self.withLockedState { _, current in current }
        } catch {
            if case FocusModeError.damaged = error {
                settings.clearAllSettings()
                publishSnapshot(for: mode, authorized: FocusSwitchStatusStore.load().authorized)
            }
            message = error.localizedDescription
        }
        authorizationObserver = AuthorizationCenter.shared.$authorizationStatus
            .removeDuplicates()
            .receive(on: DispatchQueue.main)
            .sink { [weak self] access in
                guard let self else { return }
                let lost = self.previousAccess.canManageScreenTime && !access.canManageScreenTime
                self.previousAccess = access
                do {
                    try self.refresh(access: access, observedLoss: lost)
                } catch {
                    self.message = error.localizedDescription
                }
            }
    }

    // Authorization starts at .notDetermined in a new process. Restore only a
    // prior grant. Never prompt for first-time access from a background intent.
    func restorePreviousAuthorization() async {
        if let restoring {
            await restoring.value
            return
        }
        guard AuthorizationCenter.shared.authorizationStatus == .notDetermined,
              FocusSwitchStatusStore.load().authorized else { return }
        let task = Task { @MainActor in
            do {
                try await AuthorizationCenter.shared.requestAuthorization(for: .individual)
            } catch {
                // A failed request can also mean the device is locked. Only a
                // confirmed revocation should invalidate the saved selection.
                message = FocusModeError.access.localizedDescription
            }
        }
        restoring = task
        await task.value
        restoring = nil
    }

    func setEnabledFromIntent(_ enabled: Bool?) async throws {
        if enabled ?? !mode.enabled { await restorePreviousAuthorization() }
        if let enabled {
            try setEnabled(enabled)
        } else {
            try toggle()
        }
    }

    func setEnabled(_ enabled: Bool) throws {
        try update { $0.enabled = enabled }
    }

    @discardableResult
    func toggle() throws -> Bool {
        try update { $0.enabled.toggle() }
        return mode.enabled
    }

    func setSelection(_ selection: FamilyActivitySelection, enableOnSave: Bool = false) throws {
        guard AuthorizationCenter.shared.authorizationStatus.canManageScreenTime else { throw FocusModeError.access }
        if let message = selection.shieldLimitMessage { throw FocusRuleError.oversizedSelection(message) }
        try update(replacingSelection: true) { next in
            next.selection = selection
            next.needsSelection = false
            next.enabled = next.hasSelection && (next.enabled || enableOnSave)
        }
    }

    private func update(replacingSelection: Bool = false, change: (inout FocusMode) -> Void) throws {
        let access = AuthorizationCenter.shared.authorizationStatus
        let updated = try Self.withLockedState(replaceDamaged: replacingSelection) { url, current in
            var next = current
            change(&next)
            if next.enabled {
                guard access.canManageScreenTime else { throw FocusModeError.access }
                guard !next.needsSelection, next.hasSelection else { throw FocusModeError.noAction }
                if let message = next.selection.shieldLimitMessage { throw FocusRuleError.oversizedSelection(message) }
            }
            // Persist first so an interrupted update can be reconciled on launch.
            try Self.write(next, to: url)
            next.selection.applyShields(to: settings, active: next.enabled)
            return next
        }
        mode = updated
        message = nil
        let authorized = access.canManageScreenTime ||
            (access == .notDetermined && FocusSwitchStatusStore.load().authorized)
        publishSnapshot(for: updated, authorized: authorized)
    }

    func refresh(access: AuthorizationStatus, observedLoss: Bool = false) throws {
        // An unresolved cold launch must not replace a configured widget with
        // a setup button or remove the person's shields.
        let revoked = access == .denied || observedLoss
        guard revoked || access.canManageScreenTime else { return }
        if revoked {
            settings.clearAllSettings()
            publishSnapshot(for: FocusMode(), authorized: false)
        }
        let updated = try Self.withLockedState { url, current -> FocusMode in
            var next = current
            if revoked {
                next.enabled = false
                next.needsSelection = current.needsSelection || current.hasSelection
                next.selection = FamilyActivitySelection(includeEntireCategory: false)
            } else if next.needsSelection || !next.hasSelection || next.selection.shieldLimitMessage != nil {
                next.enabled = false
            }
            if next != current { try Self.write(next, to: url) }
            if !revoked { next.selection.applyShields(to: settings, active: next.enabled) }
            return next
        }
        mode = updated
        if !revoked {
            message = updated.selection.shieldLimitMessage
            publishSnapshot(for: updated, authorized: true)
        }
    }

    private func publishSnapshot(for mode: FocusMode, authorized: Bool) {
        #if targetEnvironment(simulator)
        let snapshot = FocusSwitchSnapshot.empty
        #else
        let snapshot = FocusSwitchSnapshot(
            enabled: authorized && !mode.needsSelection && mode.hasSelection && mode.enabled,
            itemCount: mode.itemCount,
            summary: mode.selectionSummary,
            needsSelection: mode.needsSelection || mode.selection.shieldLimitMessage != nil,
            authorized: authorized
        )
        #endif
        guard FocusSwitchStatusStore.load() != snapshot else { return }
        do {
            try FocusSwitchStatusStore.save(snapshot)
        } catch {
            message = "Couldn’t update the Focus widget. Reopen the app to sync it."
            return
        }
        WidgetCenter.shared.reloadTimelines(ofKind: FocusSwitchKind.widget)
        if #available(iOS 18.0, *) {
            ControlCenter.shared.reloadControls(ofKind: FocusSwitchKind.control)
        }
    }

    private static func clearLegacyFeedLock() {
        ManagedSettingsStore(named: .init("bw.feed-lock")).clearAllSettings()
        guard let directory = FileManager.default.containerURL(
            forSecurityApplicationGroupIdentifier: FocusSwitchKind.appGroup
        ) else { return }
        let legacyFile = directory.appendingPathComponent("feed-lock.json")
        if FileManager.default.fileExists(atPath: legacyFile.path) {
            try? FileManager.default.removeItem(at: legacyFile)
        }
    }

    private static func withLockedState<T>(
        replaceDamaged: Bool = false,
        _ work: (URL, FocusMode) throws -> T
    ) throws -> T {
        guard let directory = FileManager.default.containerURL(
            forSecurityApplicationGroupIdentifier: FocusSwitchKind.appGroup
        ) else {
            throw FocusModeError.storage
        }
        let lockPath = directory.appendingPathComponent("manual-focus.lock").path
        let lock = open(lockPath, O_CREAT | O_RDWR, 0o600)
        guard lock >= 0 else { throw FocusModeError.storage }
        defer { close(lock) }
        guard flock(lock, LOCK_EX) == 0 else { throw FocusModeError.storage }
        defer { flock(lock, LOCK_UN) }

        let file = directory.appendingPathComponent("manual-focus.json")
        let current: FocusMode
        do {
            current = try JSONDecoder().decode(FocusMode.self, from: Data(contentsOf: file))
        } catch let error as CocoaError where error.code == .fileReadNoSuchFile {
            current = FocusMode()
        } catch is DecodingError {
            guard replaceDamaged else { throw FocusModeError.damaged }
            current = FocusMode()
        } catch {
            throw FocusModeError.storage
        }
        return try work(file, current)
    }

    private static func write(_ mode: FocusMode, to url: URL) throws {
        do {
            try JSONEncoder().encode(mode).write(to: url, options: .atomic)
        } catch {
            throw FocusModeError.storage
        }
    }
}
