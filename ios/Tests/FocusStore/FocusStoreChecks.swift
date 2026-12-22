/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

#if os(Linux)
import Foundation

@MainActor
@main
enum FocusStoreChecks {
    private static let group = FileManager.testGroup
    private static let file = group.appendingPathComponent("focus-rules.json")
    private static let selection = FamilyActivitySelection(
        includeEntireCategory: false, applicationTokens: ["app1"],
        categoryTokens: ["games"], webDomainTokens: ["example.com"]
    )

    static func main() async throws {
        try FileManager.default.createDirectory(at: group, withIntermediateDirectories: false)
        defer { try? FileManager.default.removeItem(at: group) }
        try await checkManualFocus()
        try await checkRuleChanges()
        try await checkRecovery()
        print("Focus stores passed with simulated Screen Time services.")
    }

    private static func checkManualFocus() async throws {
        let legacy = ManagedSettingsStore(named: "bw.feed-lock")
        legacy.shield.applications = ["legacy"]
        try Data("invalid".utf8).write(to: group.appendingPathComponent("manual-focus.json"))
        let store = FocusModeStore.shared
        precondition(legacy.shield.applications == nil)
        await store.restorePreviousAuthorization()
        precondition(AuthorizationCenter.shared.authorizationStatus == .notDetermined)

        AuthorizationCenter.shared.authorizationStatus = .approved
        try store.setSelection(selection, enableOnSave: true)
        precondition(FocusSwitchStatusStore.load().enabled)
        let manual = ManagedSettingsStore(named: "bw.manual-focus")
        precondition(manual.shield.applications == selection.applicationTokens)
        precondition(manual.shield.webDomains == selection.webDomainTokens)
        precondition(manual.shield.applicationCategories == .specific(selection.categoryTokens))
        precondition(manual.shield.webDomainCategories == .specific(selection.categoryTokens))

        try store.refresh(access: .notDetermined)
        precondition(FocusSwitchStatusStore.load().enabled)
        try await store.setEnabledFromIntent(nil)
        precondition(!FocusSwitchStatusStore.load().enabled)
        AuthorizationCenter.shared.authorizationStatus = .notDetermined
        try await store.setEnabledFromIntent(true)
        precondition(FocusSwitchStatusStore.load().enabled)

        try store.refresh(access: .notDetermined, observedLoss: true)
        precondition(!FocusSwitchStatusStore.load().enabled && !store.mode.hasSelection)
        precondition(manual.shield.applications == nil && manual.shield.webDomainCategories == nil)
        try store.setSelection(selection, enableOnSave: true)
    }

    private static func checkRuleChanges() async throws {
        var daily = FocusRule(kind: .dailyLimit)
        daily.selection = selection
        daily.allowanceMinutes = 17
        DeviceActivityCenter.immediateThreshold = true
        try await FocusRuleStore.save(daily)
        var rules = try await FocusRuleStore.rules()
        precondition(rules.count == 1 && rules[0].active)
        let oldMonitor = DeviceActivityCenter.monitors.first!

        var repeating = FocusRule(kind: .schedule)
        repeating.weekdays = Set(1...7)
        repeating.selection = selection
        try await FocusRuleStore.save(repeating)
        rules = try await FocusRuleStore.rules()
        precondition(rules.count == 2 && rules.allSatisfy(\.active))
        precondition(DeviceActivityCenter.monitors.count == 2)
        try FocusModeStore.shared.setEnabled(false)
        precondition(rules.allSatisfy(\.active))
        try await FocusRuleStore.setEnabled(false, for: repeating)
        rules = try await FocusRuleStore.rules()
        precondition(!rules[1].active && rules[0].active)
        try await FocusRuleStore.setEnabled(true, for: repeating)

        // Lowering a reached limit keeps its shield. Raising it waits for the
        // new threshold, even if an old callback arrives after replacement.
        DeviceActivityCenter.immediateThreshold = false
        daily.allowanceMinutes = 15
        try await FocusRuleStore.save(daily)
        rules = try await FocusRuleStore.rules()
        precondition(rules.allSatisfy(\.active))
        daily.allowanceMinutes = 20
        try await FocusRuleStore.save(daily)
        FocusRuleStore.reachedAllowance(oldMonitor, event: FocusRule.threshold)
        rules = try await FocusRuleStore.rules()
        precondition(!rules[0].active)

        DeviceActivityCenter.monitors.removeAll()
        rules = try await FocusRuleStore.refresh(access: .approved)
        precondition(DeviceActivityCenter.monitors.count == 2)
        precondition(rules[1].active && !rules[0].active)

        let original = DeviceActivityCenter.monitors
        daily.allowanceMinutes = 15
        try await expectRollback(daily)
        for i in 1...18 { DeviceActivityCenter.monitors.insert(DeviceActivityName("external-\(i)")) }
        try await expectRollback(daily)
        precondition(DeviceActivityCenter.monitors.count == 20)
        precondition(original.isSubset(of: DeviceActivityCenter.monitors))
    }

    private static func expectRollback(_ daily: FocusRule) async throws {
        DeviceActivityCenter.failNext = true
        do {
            try await FocusRuleStore.save(daily)
            preconditionFailure("Expected failed registration")
        } catch FocusRuleError.tooMany {}
        let rules = try await FocusRuleStore.rules()
        precondition(rules[0].allowanceMinutes == 20)
    }

    private static func checkRecovery() async throws {
        let valid = try Data(contentsOf: file)
        var rules = try await FocusRuleStore.refresh(access: .denied)
        precondition(rules.allSatisfy { $0.needsSelection && !$0.hasSelection && !$0.active })
        precondition(DeviceActivityCenter.monitors.count == 18)

        try valid.write(to: file)
        _ = try await FocusRuleStore.refresh(access: .approved)
        try await FocusRuleStore.resetDamagedRules()
        precondition(DeviceActivityCenter.monitors.count == 20)

        try Data("invalid".utf8).write(to: file)
        do {
            _ = try await FocusRuleStore.rules()
            preconditionFailure("Expected damaged state")
        } catch FocusRuleError.damaged {}
        try await FocusRuleStore.resetDamagedRules()
        rules = try await FocusRuleStore.rules()
        precondition(rules.isEmpty && DeviceActivityCenter.monitors.count == 18)
        precondition(FocusRuleStore.shieldDetails(application: "app1") == nil)
    }
}
#endif
