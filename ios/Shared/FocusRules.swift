/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation
#if os(Linux)
import Glibc
#else
import Darwin
import DeviceActivity
import FamilyControls
import ManagedSettings
#endif

extension AuthorizationStatus {
    var canManageScreenTime: Bool {
        #if compiler(>=6.3)
        if #available(iOS 26.4, *), self == .approvedWithDataAccess { return true }
        #endif
        return self == .approved
    }
}

extension FamilyActivitySelection {
    var focusItemCount: Int {
        applicationTokens.count + categoryTokens.count + webDomainTokens.count
    }

    var focusSummary: String {
        let apps = applicationTokens.count
        let categories = categoryTokens.count
        let sites = webDomainTokens.count
        var parts: [String] = []
        if apps > 0 { parts.append(apps == 1 ? "1 app" : "\(apps) apps") }
        if categories > 0 { parts.append(categories == 1 ? "1 category" : "\(categories) categories") }
        if sites > 0 { parts.append(sites == 1 ? "1 site" : "\(sites) sites") }
        return parts.joined(separator: ", ")
    }

    var shieldLimitMessage: String? {
        FocusPolicy.shieldLimitMessage(apps: applicationTokens.count,
                                       categories: categoryTokens.count,
                                       sites: webDomainTokens.count)
    }

    func applyShields(to settings: ManagedSettingsStore, active: Bool) {
        let apps = active && !applicationTokens.isEmpty ? applicationTokens : nil
        let categories: ShieldSettings.ActivityCategoryPolicy<Application>? = active && !categoryTokens.isEmpty
            ? .specific(categoryTokens) : nil
        let websites = active && !webDomainTokens.isEmpty ? webDomainTokens : nil
        let webCategories: ShieldSettings.ActivityCategoryPolicy<WebDomain>? = active && !categoryTokens.isEmpty
            ? .specific(categoryTokens) : nil
        if settings.shield.applications != apps { settings.shield.applications = apps }
        if settings.shield.applicationCategories != categories { settings.shield.applicationCategories = categories }
        if settings.shield.webDomains != websites { settings.shield.webDomains = websites }
        if settings.shield.webDomainCategories != webCategories { settings.shield.webDomainCategories = webCategories }
    }
}

struct FocusRule: Codable, Identifiable {
    enum Kind: String, Codable, CaseIterable {
        case dailyLimit
        case schedule

        var title: String { self == .dailyLimit ? "Daily limit" : "Schedule" }
    }

    static let allowances = [5, 10, 15, 20, 30, 45, 60, 90, 120, 180]
    static let allowanceRange = FocusPolicy.allowances
    static let threshold = DeviceActivityEvent.Name("allowance-reached")
    fileprivate static let prefix = "bw.focus."

    var id = UUID()
    var name = ""
    var kind: Kind
    var selection = FamilyActivitySelection(includeEntireCategory: false)
    var allowanceMinutes = 30
    var weekdays: Set<Int> = [2, 3, 4, 5, 6]
    var startMinute = 9 * 60
    var endMinute = 17 * 60
    var needsSelection = false
    var enabledSetting: Bool?
    fileprivate var revision = UUID()
    fileprivate var slot = -1
    fileprivate var combineEveryDay: Bool?

    init(kind: Kind) {
        self.kind = kind
    }

    private enum CodingKeys: String, CodingKey {
        case id, name, kind, selection, allowanceMinutes, weekdays, startMinute, endMinute
        case needsSelection, revision, slot, combineEveryDay
        case enabledSetting = "enabled"
    }

    var enabled: Bool {
        get { enabledSetting ?? true }
        set { enabledSetting = newValue }
    }

    var apps: Set<ApplicationToken> { selection.applicationTokens }
    var categories: Set<ActivityCategoryToken> { selection.categoryTokens }
    var webDomains: Set<WebDomainToken> { selection.webDomainTokens }

    var itemCount: Int { selection.focusItemCount }
    var hasSelection: Bool { itemCount > 0 }

    var trimmedName: String { name.trimmingCharacters(in: .whitespacesAndNewlines) }

    var selectionSummary: String { selection.focusSummary }

    var timeWindowLabel: String {
        let calendar = Calendar.current
        let reference = Date(timeIntervalSinceReferenceDate: 0)
        let start = calendar.date(bySettingHour: startMinute / 60, minute: startMinute % 60, second: 0, of: reference) ?? reference
        let end = calendar.date(bySettingHour: endMinute / 60, minute: endMinute % 60, second: 0, of: reference) ?? reference
        return "\(start.formatted(date: .omitted, time: .shortened))–\(end.formatted(date: .omitted, time: .shortened))"
    }

    var displayTitle: String {
        if !trimmedName.isEmpty { return trimmedName }
        if kind == .schedule { return timeWindowLabel }
        return hasSelection ? selectionSummary : "Daily limit"
    }

    var active: Bool {
        guard enabled, !needsSelection, slot >= 0 else { return false }
        let shield = settings.shield
        if !apps.isEmpty, shield.applications?.isEmpty == false { return true }
        if !webDomains.isEmpty, shield.webDomains?.isEmpty == false { return true }
        guard !categories.isEmpty else { return false }
        if case .specific(let blocked, _) = shield.applicationCategories, !blocked.isEmpty { return true }
        if case .specific(let blocked, _) = shield.webDomainCategories, !blocked.isEmpty { return true }
        return false
    }

    fileprivate var window: FocusWindow {
        FocusWindow(weekdays: weekdays, startMinute: startMinute, endMinute: endMinute)
    }

    var duration: Int { window.duration }

    func matches(
        application: ApplicationToken?,
        category: ActivityCategoryToken?,
        webDomain: WebDomainToken?
    ) -> Bool {
        if let application, apps.contains(application) { return true }
        if let category, categories.contains(category) { return true }
        if let webDomain, webDomains.contains(webDomain) { return true }
        return false
    }

    func shields(
        application: ApplicationToken?,
        category: ActivityCategoryToken?,
        webDomain: WebDomainToken?
    ) -> Bool {
        guard slot >= 0 else { return false }
        let shield = settings.shield
        if let application, shield.applications?.contains(application) == true { return true }
        if let webDomain, shield.webDomains?.contains(webDomain) == true { return true }
        if let category {
            if case .specific(let blocked, _) = shield.applicationCategories, blocked.contains(category) { return true }
            if case .specific(let blocked, _) = shield.webDomainCategories, blocked.contains(category) { return true }
        }
        return false
    }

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

        let intervals = window.intervals(combineEveryDay: combineEveryDay == true)
        return Dictionary(uniqueKeysWithValues: intervals.map { interval in
            (activity(day: interval.day), DeviceActivitySchedule(
                intervalStart: interval.start,
                intervalEnd: interval.end,
                repeats: true
            ))
        })
    }

    fileprivate func startMonitoring(using center: DeviceActivityCenter, skipping monitored: Set<DeviceActivityName> = []) throws {
        let events: [DeviceActivityEvent.Name: DeviceActivityEvent]
        if kind == .dailyLimit {
            events = [Self.threshold: DeviceActivityEvent(
                applications: apps,
                categories: categories,
                webDomains: webDomains,
                threshold: DateComponents(hour: allowanceMinutes / 60, minute: allowanceMinutes % 60),
                includesPastActivity: true
            )]
        } else {
            events = [:]
        }

        for (name, schedule) in schedules where !monitored.contains(name) {
            try center.startMonitoring(name, during: schedule, events: events)
        }
    }

    fileprivate func validate() throws {
        if enabled || kind == .dailyLimit {
            guard hasSelection else { throw FocusRuleError.apps }
            if let message = selection.shieldLimitMessage { throw FocusRuleError.oversizedSelection(message) }
        }
        switch kind {
        case .dailyLimit:
            guard Self.allowanceRange.contains(allowanceMinutes) else { throw FocusRuleError.allowance }
        case .schedule:
            guard window.valid else { throw FocusRuleError.schedule }
        }
    }

    fileprivate func hasSameMonitoring(as other: FocusRule) -> Bool {
        guard enabled == other.enabled,
              kind == other.kind,
              apps == other.apps,
              categories == other.categories,
              webDomains == other.webDomains else { return false }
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
    case storage, damaged, apps, allowance, schedule, monitor, restore, access, tooMany
    case oversizedSelection(String)

    var errorDescription: String? {
        switch self {
        case .storage: "Couldn’t read or save Screen Time rules."
        case .damaged: "The saved limits and schedules are unreadable. Reset them to start again."
        case .oversizedSelection(let message): message
        case .apps: "Choose at least one app, category, or website."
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
    private static let slots = 0...FocusPolicy.monitorLimit
    private static let workQueue = DispatchQueue(label: "dev.blackwhite.phone.rules", qos: .userInitiated)

    private struct State: Codable {
        var rules: [FocusRule] = []
        var pending: FocusRule?
        var reachedDay: [Int: Int] = [:]
        var retiredSlots: Set<Int> = []

        var isValid: Bool {
            guard Set(rules.map(\.id)).count == rules.count else { return false }
            var all = rules
            if let pending { all.append(pending) }
            let assigned = all.filter { $0.enabled && !$0.needsSelection }.map(\.slot)
            let occupied = Set(assigned)
            guard Set(all.map(\.revision)).count == all.count,
                  occupied.count == assigned.count,
                  occupied.isDisjoint(with: retiredSlots),
                  retiredSlots.allSatisfy(slots.contains),
                  reachedDay.keys.allSatisfy(occupied.contains) else { return false }
            return all.allSatisfy { rule in
                let monitored = rule.enabled && !rule.needsSelection
                return (monitored ? slots.contains(rule.slot) : rule.slot == -1)
                    && (rule.kind == .schedule ? rule.window.valid : FocusRule.allowanceRange.contains(rule.allowanceMinutes))
            }
        }
    }

    // DeviceActivityCenter can wait on a system service. Serialize the entire
    // save/rollback transaction away from the UI, including reads from the app.
    // Monitor callbacks use the file lock directly and can run during registration.
    @MainActor
    private static func onWorker<T>(_ body: @escaping () throws -> T) async throws -> T {
        try await withCheckedThrowingContinuation { continuation in
            workQueue.async { continuation.resume(with: Result(catching: body)) }
        }
    }

    @MainActor
    static func rules() async throws -> [FocusRule] {
        try await onWorker { try withState { _, state in state.rules } }
    }

    @MainActor
    static func save(_ draft: FocusRule) async throws {
        let allowed = AuthorizationCenter.shared.authorizationStatus.canManageScreenTime
        try await onWorker { try save(draft, allowed: allowed) }
    }

    @MainActor
    static func setEnabled(_ enabled: Bool, for rule: FocusRule) async throws {
        guard rule.kind == .schedule else { return }
        let allowed = AuthorizationCenter.shared.authorizationStatus.canManageScreenTime
        try await onWorker {
            guard var saved = try withState({ _, state in state.rules.first { $0.id == rule.id } }) else { return }
            saved.enabled = enabled
            try save(saved, allowed: allowed)
        }
    }

    @MainActor
    static func remove(_ rule: FocusRule) async throws {
        try await onWorker { try deleteRule(rule) }
    }

    @MainActor
    static func refresh(access: AuthorizationStatus) async throws -> [FocusRule] {
        try await onWorker { try reconcile(access: access) }
    }

    // Only the explicit, confirmed reset can discard undecodable data. If
    // storage is temporarily unavailable or a new file is valid, leave it alone.
    @MainActor
    static func resetDamagedRules() async throws {
        try await onWorker {
            let reset = try withLockedFile { url -> Bool in
                do {
                    _ = try read(from: url)
                    return false
                } catch FocusRuleError.damaged {
                    var state = State(retiredSlots: Set(slots))
                    try write(state, to: url)
                    try clearRetiredSlots(in: &state, at: url)
                    return true
                }
            }
            if reset {
                let center = DeviceActivityCenter()
                let activities = center.activities.filter { $0.rawValue.hasPrefix(FocusRule.prefix) }
                if !activities.isEmpty { center.stopMonitoring(activities) }
            }
        }
    }

    static func shieldDetails(
        application: ApplicationToken? = nil,
        category: ActivityCategoryToken? = nil,
        webDomain: WebDomainToken? = nil
    ) -> (rule: FocusRule, end: Date?)? {
        try? withState { _, state in
            let rules = state.rules.filter {
                $0.enabled && !$0.needsSelection && $0.matches(application: application, category: category, webDomain: webDomain)
            }
            let active = rules.filter {
                $0.shields(application: application, category: category, webDomain: webDomain)
            }
            guard let first = active.first else { return nil }
            let now = Date.now
            var blocking: [DateInterval] = []
            for rule in rules {
                let isShielded = active.contains { $0.id == rule.id }
                if rule.kind == .dailyLimit {
                    guard isShielded else { continue }
                    guard state.reachedDay[rule.slot] == today,
                          let day = Calendar.autoupdatingCurrent.dateInterval(of: .day, for: now) else { return (first, nil) }
                    blocking.append(day)
                } else {
                    let schedules = rule.schedules
                    let intervals = schedules.values.compactMap(\.nextInterval)
                    let current = intervals.filter { $0.start <= now && now < $0.end }
                    guard intervals.count == schedules.count, isShielded == !current.isEmpty else {
                        return (first, nil)
                    }
                    blocking.append(contentsOf: intervals)
                }
            }
            return (first, FocusPolicy.blockingEnd(now: now, intervals: blocking))
        }
    }

    private static func save(_ draft: FocusRule, allowed: Bool) throws {
        try draft.validate()
        if draft.kind == .schedule && !draft.enabled {
            try saveDisabled(draft, allowed: allowed)
            return
        }
        guard allowed else { throw FocusRuleError.access }

        let center = DeviceActivityCenter()
        let previous = try recover(center: center).first { $0.id == draft.id }
        let oldActivities = Set(previous?.schedules.keys.map { $0 } ?? [])
        let monitoring = Set(center.activities)
        let activeOldActivities = monitoring.intersection(oldActivities)
        var replacement = draft
        replacement.name = draft.trimmedName
        if let previous, !previous.needsSelection, oldActivities.isSubset(of: monitoring),
           previous.hasSameMonitoring(as: draft) {
            try withState { url, state in
                guard let index = state.rules.firstIndex(where: { $0.id == previous.id }) else { return }
                state.rules[index].name = replacement.name
                try write(state, to: url)
            }
            return
        }
        replacement.needsSelection = false
        replacement.revision = UUID()
        replacement.combineEveryDay = true
        let plan = FocusPolicy.replacement(monitored: monitoring.count, replacing: activeOldActivities.count,
                                           adding: replacement.schedules.count)
        guard plan != .overCapacity else { throw FocusRuleError.tooMany }
        let mustReplaceInPlace = plan == .stopFirst
        try withState { url, state in
            let occupied = Set(state.rules.map(\.slot))
            guard let slot = slots.first(where: { !occupied.contains($0) }) else { throw FocusRuleError.tooMany }
            replacement.slot = slot
            state.pending = replacement
            try write(state, to: url)
        }

        do {
            if mustReplaceInPlace { center.stopMonitoring(Array(activeOldActivities)) }
            try replacement.startMonitoring(using: center)
            try withState { url, state in
                state.pending = nil
                if let index = state.rules.firstIndex(where: { $0.id == replacement.id }) {
                    state.rules[index] = replacement
                } else {
                    state.rules.append(replacement)
                }
                if let previous {
                    let currentDay = today
                    let sameTargets = previous.apps == replacement.apps
                        && previous.categories == replacement.categories
                        && previous.webDomains == replacement.webDomains
                    if previous.kind == .dailyLimit, replacement.kind == .dailyLimit,
                       sameTargets, replacement.allowanceMinutes <= previous.allowanceMinutes,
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
                    try previous.startMonitoring(using: center)
                } catch {
                    _ = try? reconcile(access: .approved)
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

    private static func saveDisabled(_ draft: FocusRule, allowed: Bool) throws {
        let center = DeviceActivityCenter()
        _ = try recover(center: center)
        let activities = try withState { url, state -> [DeviceActivityName] in
            var updated = draft
            updated.name = draft.trimmedName
            updated.slot = -1
            updated.revision = UUID()
            let old: FocusRule?
            if let index = state.rules.firstIndex(where: { $0.id == draft.id }) {
                old = state.rules[index]
                if !allowed {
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

    private static func deleteRule(_ rule: FocusRule) throws {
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

    private static func reconcile(access: AuthorizationStatus) throws -> [FocusRule] {
        let center = DeviceActivityCenter()
        if access == .denied {
            let activities = center.activities.filter { $0.rawValue.hasPrefix(FocusRule.prefix) }
            try withState { url, state in
                let updated = state.rules.contains { !$0.needsSelection || $0.hasSelection } || state.pending != nil
                if updated {
                    if let pending = state.pending { retire(pending, in: &state) }
                    state.pending = nil
                    for index in state.rules.indices {
                        suspend(index, in: &state)
                        state.rules[index].selection = FamilyActivitySelection(includeEntireCategory: false)
                    }
                    try write(state, to: url)
                }
                try clearRetiredSlots(in: &state, at: url)
            }
            if !activities.isEmpty { center.stopMonitoring(activities) }
        }
        guard access.canManageScreenTime else { return try withState { _, state in state.rules } }

        let saved = try recover(center: center)
        let monitored = Set(center.activities)
        // A missing interval can follow a reboot, or termination midway through
        // a replacement at capacity. Re-register it before asking for user help.
        // The system can deliver a threshold callback synchronously, so we must
        // be outside the App Group lock during registration.
        var failed: Set<UUID> = []
        for rule in saved where rule.enabled && !rule.needsSelection {
            do {
                try rule.validate()
                if !Set(rule.schedules.keys).isSubset(of: monitored) {
                    try rule.startMonitoring(using: center, skipping: monitored)
                }
            } catch {
                failed.insert(rule.id)
            }
        }
        let (rules, changed) = try withState { url, state in
            var changed = false
            for index in state.rules.indices where state.rules[index].enabled && !state.rules[index].needsSelection {
                let rule = state.rules[index]
                if failed.contains(rule.id) {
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
        rule.selection.applyShields(to: rule.settings, active: shouldShield && rule.selection.shieldLimitMessage == nil)
    }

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
        try withLockedFile { url in
            var state = try read(from: url)
            return try change(url, &state)
        }
    }

    private static func withLockedFile<T>(_ change: (URL) throws -> T) throws -> T {
        guard let directory = FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: group) else {
            throw FocusRuleError.storage
        }
        let lock = open(directory.appendingPathComponent("focus-rules.lock").path, O_CREAT | O_RDWR, 0o600)
        guard lock >= 0 else { throw FocusRuleError.storage }
        defer { close(lock) }
        guard flock(lock, LOCK_EX) == 0 else { throw FocusRuleError.storage }
        defer { flock(lock, LOCK_UN) }

        return try change(directory.appendingPathComponent("focus-rules.json"))
    }

    private static func read(from url: URL) throws -> State {
        let state: State
        do {
            state = try JSONDecoder().decode(State.self, from: Data(contentsOf: url))
        } catch let error as CocoaError where error.code == .fileReadNoSuchFile {
            return State()
        } catch is DecodingError {
            throw FocusRuleError.damaged
        } catch {
            throw FocusRuleError.storage
        }
        guard state.isValid else { throw FocusRuleError.damaged }
        return state
    }

    private static func write(_ state: State, to url: URL) throws {
        do {
            try JSONEncoder().encode(state).write(to: url, options: .atomic)
        } catch {
            throw FocusRuleError.storage
        }
    }
}
