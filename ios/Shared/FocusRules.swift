/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Darwin
import DeviceActivity
import FamilyControls
import Foundation
import ManagedSettings

struct FocusRule: Codable, Identifiable {
    enum Kind: String, Codable, CaseIterable {
        case dailyLimit
        case schedule

        var title: String { self == .dailyLimit ? "Daily limit" : "Schedule" }
    }

    static let allowances = [5, 10, 15, 20, 30, 45, 60, 90, 120, 180]
    static let threshold = DeviceActivityEvent.Name("allowance-reached")
    fileprivate static let prefix = "bw.focus."

    var id = UUID()
    var name = ""
    var kind: Kind
    var favoriteID: UUID?
    var selection = FamilyActivitySelection(includeEntireCategory: false)
    var allowanceMinutes = 30
    var weekdays: Set<Int> = [2, 3, 4, 5, 6]
    var startMinute = 9 * 60
    var endMinute = 17 * 60
    var needsSelection = false
    var enabledSetting: Bool?
    fileprivate var revision = UUID()
    fileprivate var slot = -1

    private enum CodingKeys: String, CodingKey {
        case id, name, kind, favoriteID, selection, allowanceMinutes, weekdays, startMinute, endMinute
        case needsSelection, revision, slot
        case enabledSetting = "enabled"
    }

    var enabled: Bool {
        get { enabledSetting ?? true }
        set { enabledSetting = newValue }
    }

    var active: Bool {
        enabled && !needsSelection && slot >= 0 && settings.shield.applications?.isEmpty == false
    }

    var apps: Set<ApplicationToken> { selection.applicationTokens }

    var duration: Int { (endMinute - startMinute + 24 * 60) % (24 * 60) }

    fileprivate var settings: ManagedSettingsStore {
        Self.settings(slot: slot)
    }

    fileprivate static func settings(slot: Int) -> ManagedSettingsStore {
        ManagedSettingsStore(named: .init("\(prefix)\(slot)"))
    }

    fileprivate var schedules: [DeviceActivityName: DeviceActivitySchedule] {
        guard enabled else { return [:] }
        if kind == .dailyLimit {
            return [activity(day: 0): DeviceActivitySchedule(
                intervalStart: DateComponents(hour: 0, minute: 0),
                intervalEnd: DateComponents(hour: 23, minute: 59, second: 59),
                repeats: true
            )]
        }

        return Dictionary(uniqueKeysWithValues: weekdays.map { day in
            let endDay = endMinute < startMinute ? day % 7 + 1 : day
            return (activity(day: day), DeviceActivitySchedule(
                intervalStart: DateComponents(hour: startMinute / 60, minute: startMinute % 60, weekday: day),
                intervalEnd: DateComponents(hour: endMinute / 60, minute: endMinute % 60, weekday: endDay),
                repeats: true
            ))
        })
    }

    fileprivate func startsMonitoring(using center: DeviceActivityCenter) throws {
        let events: [DeviceActivityEvent.Name: DeviceActivityEvent]
        if kind == .dailyLimit {
            events = [Self.threshold: DeviceActivityEvent(
                applications: apps,
                threshold: DateComponents(hour: allowanceMinutes / 60, minute: allowanceMinutes % 60),
                includesPastActivity: true
            )]
        } else {
            events = [:]
        }

        for (name, schedule) in schedules {
            try center.startMonitoring(name, during: schedule, events: events)
        }
    }

    fileprivate func validate() throws {
        guard !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { throw FocusRuleError.name }
        guard selection.categoryTokens.isEmpty, selection.webDomainTokens.isEmpty else {
            throw FocusRuleError.apps
        }
        if enabled || kind == .dailyLimit {
            guard !apps.isEmpty else { throw FocusRuleError.apps }
        }
        switch kind {
        case .dailyLimit:
            guard apps.count == 1 else { throw FocusRuleError.oneApp }
            guard Self.allowances.contains(allowanceMinutes) else { throw FocusRuleError.allowance }
        case .schedule:
            guard !weekdays.isEmpty, duration >= 15 else { throw FocusRuleError.schedule }
        }
    }

    fileprivate func hasSameMonitoring(as other: FocusRule) -> Bool {
        guard enabled == other.enabled, kind == other.kind, apps == other.apps else { return false }
        switch kind {
        case .dailyLimit:
            return allowanceMinutes == other.allowanceMinutes
        case .schedule:
            return weekdays == other.weekdays && startMinute == other.startMinute && endMinute == other.endMinute
        }
    }

    private func activity(day: Int) -> DeviceActivityName {
        DeviceActivityName("\(Self.prefix)\(revision.uuidString).\(day)")
    }
}

enum FocusRuleError: LocalizedError {
    case storage, name, apps, oneApp, allowance, schedule, monitor, restore, access, tooMany

    var errorDescription: String? {
        switch self {
        case .storage: "Couldn’t read or save Screen Time rules."
        case .name: "Give the rule a name."
        case .apps: "Select individual apps in Apple’s picker."
        case .oneApp: "Choose one app for this daily limit."
        case .allowance: "Choose a daily allowance."
        case .schedule: "Choose at least one start day and a window of 15 minutes or longer."
        case .monitor: "Screen Time couldn’t start the rule. Check access and review your schedules."
        case .restore: "Screen Time couldn’t restore the previous rule. Choose its apps again to restart it."
        case .access: "Allow Screen Time access to use this rule."
        case .tooMany: "Screen Time has reached its limit for monitored intervals. Remove a rule or schedule day and retry."
        }
    }
}

enum FocusRuleStore {
    private static let group = "group.dev.blackwhite.phone"
    // Screen Time accepts up to 20 simultaneous monitored intervals. Keep one extra store for a replacement.
    private static let slots = 0...20

    private struct State: Codable {
        var rules: [FocusRule] = []
        var pending: FocusRule?
        var reachedDay: [Int: Int] = [:]
        var retiredSlots: Set<Int> = []
    }

    static func rules() throws -> [FocusRule] {
        try withState { _, state in state.rules }
    }

    static func shieldDetails(for token: ApplicationToken) -> (rule: FocusRule, end: Date?)? {
        try? withState { _, state in
            let rules = state.rules.filter { $0.enabled && !$0.needsSelection && $0.apps.contains(token) }
            let active = rules.filter { $0.settings.shield.applications?.contains(token) == true }
            guard let first = active.first else { return nil }
            let now = Date.now
            var activeEnds: [Date] = []
            var upcomingStarts: [Date] = []
            for rule in rules {
                let isShielded = active.contains { $0.id == rule.id }
                if rule.kind == .dailyLimit {
                    let calendar = Calendar.autoupdatingCurrent
                    guard isShielded, state.reachedDay[rule.slot] == today,
                          let midnight = calendar.dateInterval(of: .day, for: now)?.end else { return (first, nil) }
                    activeEnds.append(midnight)
                } else {
                    let intervals = rule.schedules.values.compactMap(\.nextInterval)
                    let current = intervals.filter { $0.start <= now && now < $0.end }
                    guard intervals.count == rule.weekdays.count, isShielded == !current.isEmpty else {
                        return (first, nil)
                    }
                    activeEnds.append(contentsOf: current.map(\.end))
                    upcomingStarts.append(contentsOf: intervals.map(\.start).filter { $0 > now })
                }
            }
            guard let end = activeEnds.max(), upcomingStarts.allSatisfy({ $0 > end }) else { return (first, nil) }
            return (first, end)
        }
    }

    @MainActor
    static func save(_ draft: FocusRule) throws {
        try draft.validate()
        if draft.kind == .schedule && !draft.enabled {
            try saveDisabled(draft)
            return
        }
        guard AuthorizationCenter.shared.authorizationStatus == .approved else { throw FocusRuleError.access }

        let center = DeviceActivityCenter()
        let previous = try recover(center: center).first { $0.id == draft.id }
        let oldActivities = Set(previous?.schedules.keys.map { $0 } ?? [])
        let monitoring = Set(center.activities)
        let activeOldActivities = monitoring.intersection(oldActivities)
        var replacement = draft
        replacement.name = draft.name.trimmingCharacters(in: .whitespacesAndNewlines)
        if let previous, !previous.needsSelection, oldActivities.isSubset(of: monitoring),
           previous.hasSameMonitoring(as: draft) {
            try withState { url, state in
                guard let index = state.rules.firstIndex(where: { $0.id == previous.id }) else { return }
                state.rules[index].name = replacement.name
                state.rules[index].favoriteID = replacement.favoriteID
                try write(state, to: url)
            }
            return
        }
        replacement.needsSelection = false
        replacement.revision = UUID()
        let monitorCount = monitoring.count + replacement.schedules.count
        guard monitorCount - activeOldActivities.count <= 20 else { throw FocusRuleError.tooMany }
        let mustReplaceInPlace = monitorCount > 20
        try withState { url, state in
            let occupied = Set(state.rules.map(\.slot))
            guard let slot = slots.first(where: { !occupied.contains($0) }) else { throw FocusRuleError.tooMany }
            replacement.slot = slot
            state.pending = replacement
            try write(state, to: url)
        }

        do {
            if mustReplaceInPlace { center.stopMonitoring(Array(activeOldActivities)) }
            try replacement.startsMonitoring(using: center)
            try withState { url, state in
                state.pending = nil
                if let index = state.rules.firstIndex(where: { $0.id == replacement.id }) {
                    state.rules[index] = replacement
                } else {
                    state.rules.append(replacement)
                }
                if let previous {
                    let currentDay = today
                    if previous.kind == .dailyLimit, replacement.kind == .dailyLimit,
                       previous.apps == replacement.apps, replacement.allowanceMinutes < previous.allowanceMinutes,
                       state.reachedDay[previous.slot] == currentDay {
                        state.reachedDay[replacement.slot] = currentDay
                    }
                    retire(previous, in: &state)
                }
                try write(state, to: url)
                apply(replacement, in: state)
                try? clearRetiredSlots(in: &state, at: url)
            }
        } catch {
            center.stopMonitoring(Array(replacement.schedules.keys))
            _ = try? recover(center: center)
            if mustReplaceInPlace, let previous {
                do {
                    try previous.startsMonitoring(using: center)
                } catch {
                    _ = try? refresh(access: .approved)
                    throw FocusRuleError.restore
                }
            }
            if let error = error as? FocusRuleError { throw error }
            if let error = error as? DeviceActivityCenter.MonitoringError, error == .excessiveActivities {
                throw FocusRuleError.tooMany
            }
            throw FocusRuleError.monitor
        }
        if !mustReplaceInPlace, !oldActivities.isEmpty { center.stopMonitoring(Array(oldActivities)) }
    }

    @MainActor
    static func setEnabled(_ enabled: Bool, for rule: FocusRule) throws {
        guard rule.kind == .schedule else { return }
        guard var saved = try rules().first(where: { $0.id == rule.id }) else { return }
        saved.enabled = enabled
        try save(saved)
    }

    @MainActor
    private static func saveDisabled(_ draft: FocusRule) throws {
        let center = DeviceActivityCenter()
        _ = try recover(center: center)
        let activities = try withState { url, state -> [DeviceActivityName] in
            var updated = draft
            updated.name = draft.name.trimmingCharacters(in: .whitespacesAndNewlines)
            updated.slot = -1
            updated.revision = UUID()
            let old: FocusRule?
            if let index = state.rules.firstIndex(where: { $0.id == draft.id }) {
                old = state.rules[index]
                if AuthorizationCenter.shared.authorizationStatus != .approved {
                    updated.selection = state.rules[index].selection
                    updated.needsSelection = state.rules[index].needsSelection
                }
                state.rules[index] = updated
            } else {
                old = nil
                state.rules.append(updated)
            }
            if let old { retire(old, in: &state) }
            try write(state, to: url)
            try? clearRetiredSlots(in: &state, at: url)
            return old.map { Array($0.schedules.keys) } ?? []
        }
        if !activities.isEmpty { center.stopMonitoring(activities) }
    }

    @MainActor
    static func remove(_ rule: FocusRule) throws {
        let activities = try withState { url, state -> [DeviceActivityName] in
            guard let index = state.rules.firstIndex(where: { $0.id == rule.id }) else { return [] }
            let removed = state.rules.remove(at: index)
            retire(removed, in: &state)
            try write(state, to: url)
            try? clearRetiredSlots(in: &state, at: url)
            return Array(removed.schedules.keys)
        }
        if !activities.isEmpty { DeviceActivityCenter().stopMonitoring(activities) }
    }

    @MainActor
    static func refresh(access: AuthorizationStatus) throws -> [FocusRule] {
        let center = DeviceActivityCenter()
        if access == .denied {
            let activities = center.activities.filter { $0.rawValue.hasPrefix(FocusRule.prefix) }
            try withState { url, state in
                let updated = state.rules.contains { !$0.needsSelection } || state.pending != nil
                if updated {
                    if let pending = state.pending { retire(pending, in: &state) }
                    state.pending = nil
                    for index in state.rules.indices { suspend(index, in: &state) }
                    try write(state, to: url)
                }
                try clearRetiredSlots(in: &state, at: url)
            }
            if !activities.isEmpty { center.stopMonitoring(activities) }
        }
        guard access == .approved else { return try rules() }

        _ = try recover(center: center)
        let monitored = Set(center.activities)
        let (rules, changed) = try withState { url, state in
            var changed = false
            for index in state.rules.indices where state.rules[index].enabled && !state.rules[index].needsSelection {
                let rule = state.rules[index]
                if !Set(rule.schedules.keys).isSubset(of: monitored) {
                    suspend(index, in: &state)
                    changed = true
                } else {
                    apply(rule, in: state)
                }
            }
            if changed {
                try write(state, to: url)
                try clearRetiredSlots(in: &state, at: url)
            }
            return (state.rules, changed)
        }
        if changed { _ = try recover(center: center) }
        return rules
    }

    static func intervalChanged(_ activity: DeviceActivityName) {
        try? withState { _, state in
            if let rule = monitoredRule(for: activity, rules: state.rules) { apply(rule, in: state) }
        }
    }

    static func reachedAllowance(_ activity: DeviceActivityName, event: DeviceActivityEvent.Name) {
        guard event == FocusRule.threshold else { return }
        try? withState { url, state in
            let active = monitoredRule(for: activity, rules: state.rules)
            let pending = state.pending.flatMap { monitoredRule(for: activity, rules: [$0]) }
            guard let rule = active ?? pending, rule.kind == .dailyLimit else { return }
            guard Self.isCurrent(rule.schedules[activity], at: .now) else { return }
            state.reachedDay[rule.slot] = today
            try write(state, to: url)
            if active != nil { apply(rule, in: state) }
        }
    }

    private static var today: Int {
        Calendar.autoupdatingCurrent.ordinality(of: .day, in: .era, for: .now) ?? 0
    }

    private static func monitoredRule(for activity: DeviceActivityName, rules: [FocusRule]) -> FocusRule? {
        rules.first { $0.enabled && !$0.needsSelection && $0.schedules[activity] != nil }
    }

    private static func isCurrent(_ schedule: DeviceActivitySchedule?, at now: Date) -> Bool {
        guard let interval = schedule?.nextInterval else { return false }
        return interval.start <= now && now < interval.end
    }

    private static func apply(_ rule: FocusRule, in state: State) {
        guard rule.enabled, !rule.needsSelection, rule.slot >= 0 else { return }
        let shouldShield: Bool
        switch rule.kind {
        case .dailyLimit:
            shouldShield = state.reachedDay[rule.slot] == today
        case .schedule:
            let now = Date.now
            shouldShield = rule.schedules.values.contains { isCurrent($0, at: now) }
        }
        let requested = shouldShield ? rule.apps : nil
        let settings = rule.settings
        if settings.shield.applications != requested { settings.shield.applications = requested }
    }

    @MainActor
    private static func recover(center: DeviceActivityCenter) throws -> [FocusRule] {
        let state = try withState { url, state in
            if let pending = state.pending {
                state.pending = nil
                retire(pending, in: &state)
                try write(state, to: url)
            }
            try clearRetiredSlots(in: &state, at: url)
            return state
        }
        let expected = Set(state.rules.filter { $0.enabled && !$0.needsSelection }.flatMap { $0.schedules.keys })
        let orphans = center.activities.filter { $0.rawValue.hasPrefix(FocusRule.prefix) && !expected.contains($0) }
        if !orphans.isEmpty { center.stopMonitoring(orphans) }
        return state.rules
    }

    private static func suspend(_ index: Int, in state: inout State) {
        retire(state.rules[index], in: &state)
        state.rules[index].needsSelection = true
        state.rules[index].slot = -1
        state.rules[index].selection = FamilyActivitySelection(includeEntireCategory: false)
    }

    private static func retire(_ rule: FocusRule, in state: inout State) {
        guard rule.slot >= 0 else { return }
        state.reachedDay.removeValue(forKey: rule.slot)
        state.retiredSlots.insert(rule.slot)
    }

    private static func clearRetiredSlots(in state: inout State, at url: URL) throws {
        guard !state.retiredSlots.isEmpty else { return }
        for slot in state.retiredSlots { FocusRule.settings(slot: slot).clearAllSettings() }
        state.retiredSlots.removeAll()
        try write(state, to: url)
    }

    private static func withState<T>(_ change: (URL, inout State) throws -> T) throws -> T {
        guard let directory = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group) else {
            throw FocusRuleError.storage
        }
        let lock = open(directory.appendingPathComponent("focus-rules.lock").path, O_CREAT | O_RDWR, 0o600)
        guard lock >= 0 else { throw FocusRuleError.storage }
        defer { close(lock) }
        guard flock(lock, LOCK_EX) == 0 else { throw FocusRuleError.storage }
        defer { flock(lock, LOCK_UN) }

        let url = directory.appendingPathComponent("focus-rules.json")
        var state: State
        do {
            state = try JSONDecoder().decode(State.self, from: Data(contentsOf: url))
        } catch let error as CocoaError where error.code == .fileReadNoSuchFile {
            state = State()
        } catch {
            throw FocusRuleError.storage
        }
        return try change(url, &state)
    }

    private static func write(_ state: State, to url: URL) throws {
        do {
            try JSONEncoder().encode(state).write(to: url, options: .atomic)
        } catch {
            throw FocusRuleError.storage
        }
    }
}
