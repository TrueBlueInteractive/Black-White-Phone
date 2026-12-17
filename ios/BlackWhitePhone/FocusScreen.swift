/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import FamilyControls
import ManagedSettings
import SwiftUI
import UIKit
import WidgetKit

struct FocusScreen: View {
    private enum Editor {
        case rule(FocusRule)
        case pause(Favorite)
    }

    let onFavoritesChange: () -> Void
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.colorScheme) private var scheme
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @State private var rules: [FocusRule] = []
    @State private var favorites = FavoriteStore.load()
    @State private var query = ""
    @State private var message: String?
    @State private var isRequesting = false
    @State private var editor: Editor?
    @State private var showSchedules = false
    @ScaledMetric(relativeTo: .body) private var appSize = 18.0
    @ScaledMetric(relativeTo: .footnote) private var columnSize = 13.0

    init(onFavoritesChange: @escaping () -> Void) {
        self.onFavoritesChange = onFavoritesChange
    }

    private var canUseScreenTime: Bool {
        #if targetEnvironment(simulator)
        false
        #else
        authorization.authorizationStatus == .approved
        #endif
    }

    var body: some View {
        BWPage {
            if canUseScreenTime {
                UsageReports()
            } else {
                accessControls
            }
            if let message { BWCopy(message, size: 13) }

            BWRow("Schedules") { showSchedules.toggle() }
                .accessibilityValue(showSchedules ? "Expanded" : "Collapsed")
            if showSchedules { ScheduleSettingsRows() }

            BWField("Search apps or rules", text: $query, hint: "Search", showLabel: false, inset: 0)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()

            HStack(spacing: 8) {
                Spacer(minLength: 0)
                Text("Opening pause").frame(width: 80, alignment: .leading)
                Text("Daily limit").frame(width: 80, alignment: .leading)
            }
            .font(.system(size: columnSize))
            .foregroundStyle(BWPalette(scheme: scheme).muted)
            .padding(8)
            .accessibilityHidden(true)

            ForEach(favorites.filter { matches($0.name) || dailyRule(for: $0).map { matches($0.name) } == true }) { favorite in
                appRow(favorite)
            }

            ForEach(visibleRules) { rule in
                BWRow(rule.name, detail: status(for: rule)) { editor = .rule(rule) }
            }

            if canUseScreenTime {
                BWRow("Add daily limit") { editor = .rule(FocusRule(kind: .dailyLimit)) }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Detox")
        .navigationDestination(isPresented: Binding(
            get: { editor != nil },
            set: { if !$0 { editor = nil } }
        )) {
            if let editor {
                switch editor {
                case .rule(let rule):
                    FocusRuleEditor(rule: rule, existing: rules.contains { $0.id == rule.id }, onChange: refresh)
                case .pause(let favorite):
                    FavoritePauseEditor(favorite: favorite) { seconds in savePause(favorite, seconds: seconds) }
                }
            }
        }
        .onChange(of: authorization.authorizationStatus, initial: true) { old, new in
            if old == .approved && new == .notDetermined {
                refresh(access: .denied)
            } else {
                refresh()
            }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { refresh() }
        }
        .onAppear { refresh() }
    }

    // Schedules live under More. A limit for a favorite shows in its row above.
    private var visibleRules: [FocusRule] {
        rules.filter { rule in
            rule.kind == .dailyLimit && matches(rule.name) && !favorites.contains { $0.id == rule.favoriteID }
        }
    }

    private func matches(_ name: String) -> Bool {
        let search = query.trimmingCharacters(in: .whitespacesAndNewlines)
        return search.isEmpty || name.localizedStandardContains(search)
    }

    private func dailyRule(for favorite: Favorite) -> FocusRule? {
        rules.first { $0.kind == .dailyLimit && $0.favoriteID == favorite.id }
    }

    private func appRow(_ favorite: Favorite) -> some View {
        let rule = dailyRule(for: favorite)
        return HStack(spacing: 8) {
            Button { query = favorite.name } label: {
                Text(favorite.name)
                    .font(.system(size: appSize))
                    .lineSpacing(appSize * 0.2)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.vertical, 8)
                    .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityHint("Filters the app controls")

            Button(favorite.pauseSeconds == 0 ? "Off" : "\(favorite.pauseSeconds)s") { editor = .pause(favorite) }
                .buttonStyle(BWButtonStyle())
                .frame(width: 80)
                .accessibilityLabel("Opening pause for \(favorite.name)")
                .accessibilityValue(favorite.pauseSeconds == 0 ? "Off" : "\(favorite.pauseSeconds) seconds")

            Button(rule.map { "\($0.allowanceMinutes)m" } ?? "Off") { editLimit(for: favorite) }
                .buttonStyle(BWButtonStyle())
                .frame(width: 80)
                .opacity(canUseScreenTime ? 1 : 0.45)
                .accessibilityLabel("Daily limit for \(favorite.name)")
                .accessibilityValue(!canUseScreenTime ? "Access required" : rule.map { status(for: $0) } ?? "Off")
        }
        .padding(.horizontal, 8)
        .frame(minHeight: 48)
    }

    private func editLimit(for favorite: Favorite) {
        if let rule = dailyRule(for: favorite) {
            editor = .rule(rule)
        } else if canUseScreenTime {
            var rule = FocusRule(kind: .dailyLimit)
            rule.name = favorite.name
            rule.favoriteID = favorite.id
            editor = .rule(rule)
        } else {
            requestAccess()
        }
    }

    private func savePause(_ favorite: Favorite, seconds: Int) -> Bool {
        var updated = FavoriteStore.load()
        guard let index = updated.firstIndex(where: { $0.id == favorite.id }) else { return false }
        let current = updated[index]
        if current.pauseSeconds == seconds { return true }
        guard let replacement = Favorite(id: current.id, name: current.name, method: current.method,
                                         destination: current.destination, pauseSeconds: seconds,
                                         isOnHome: current.isOnHome) else { return false }
        updated[index] = replacement
        guard FavoriteStore.save(updated) else { return false }
        favorites = updated
        WidgetCenter.shared.reloadTimelines(ofKind: FavoriteStore.widgetKind)
        onFavoritesChange()
        return true
    }

    @ViewBuilder
    private var accessControls: some View {
        #if targetEnvironment(simulator)
        BWCopy("Screen Time controls require a physical iPhone.")
        #else
        BWCopy("Allow Screen Time access to set app limits, block apps on a schedule, and view usage. You choose which apps the rules apply to.")
        BWRow("Allow Screen Time access", action: requestAccess)
            .disabled(isRequesting)
        if authorization.authorizationStatus == .denied,
           let settings = URL(string: UIApplication.openSettingsURLString) {
            BWRow("Open Settings") { openURL(settings) }
        }
        #endif
    }

    private func status(for rule: FocusRule) -> String {
        if !canUseScreenTime { return "\(rule.kind.title) · Access required" }
        if rule.needsSelection { return "\(rule.kind.title) · Choose apps again" }
        if rule.active { return "\(rule.kind.title) · Blocking" }
        return "\(rule.kind.title) · \(rule.allowanceMinutes) min per day"
    }

    private func requestAccess() {
        guard !isRequesting else { return }
        isRequesting = true
        message = nil
        Task { @MainActor in
            defer { isRequesting = false }
            do {
                try await authorization.requestAuthorization(for: .individual)
                refresh()
            } catch {
                refresh()
                message = "Screen Time access is unavailable. Check this app’s Screen Time access in Settings."
            }
        }
    }

    private func refresh() { refresh(access: authorization.authorizationStatus) }

    private func refresh(access: AuthorizationStatus) {
        favorites = FavoriteStore.load()
        do {
            rules = try FocusRuleStore.refresh(access: access)
            if access == .approved { message = nil }
        } catch {
            message = error.localizedDescription
        }
    }
}

struct ScheduleSettingsRows: View {
    @Environment(\.scenePhase) private var scenePhase
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @State private var rules: [FocusRule] = []
    @State private var editor: FocusRule?
    @State private var message: String?

    private var allowed: Bool {
        #if targetEnvironment(simulator)
        false
        #else
        authorization.authorizationStatus == .approved
        #endif
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if !allowed {
                #if targetEnvironment(simulator)
                BWCopy("Screen Time controls require a physical iPhone.", size: 13)
                #else
                BWCopy("Allow Screen Time access to block apps on a schedule.", size: 13)
                #endif
            }
            TimelineView(.everyMinute) { _ in
                ForEach(rules) { rule in
                    BWRow(rule.name, detail: status(for: rule)) { editor = rule }
                    BWToggle("\(rule.name) enabled", isOn: Binding(
                        get: { rule.enabled },
                        set: { enabled in
                            do {
                                try FocusRuleStore.setEnabled(enabled, for: rule)
                                refresh()
                            } catch {
                                message = error.localizedDescription
                            }
                        }
                    ))
                }
            }
            BWRow("Create schedule") { editor = FocusRule(kind: .schedule) }
                .disabled(!allowed)
            if let message { BWCopy(message, size: 13) }
        }
        .navigationDestination(isPresented: Binding(
            get: { editor != nil },
            set: { if !$0 { editor = nil } }
        )) {
            if let editor {
                FocusRuleEditor(rule: editor, existing: rules.contains { $0.id == editor.id }, onChange: refresh)
            }
        }
        .onAppear { refresh() }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { refresh() }
        }
        .onChange(of: authorization.authorizationStatus) { old, new in
            refresh(access: old == .approved && new == .notDetermined ? .denied : new)
        }
    }

    private func status(for rule: FocusRule) -> String {
        if !rule.enabled { return "Off" }
        if !allowed { return "Paused · Screen Time access required" }
        if rule.needsSelection { return "Choose apps again" }
        if rule.active { return "Active" }
        let calendar = Calendar.current
        let start = calendar.date(bySettingHour: rule.startMinute / 60,
                                  minute: rule.startMinute % 60, second: 0, of: .now) ?? .now
        let end = calendar.date(bySettingHour: rule.endMinute / 60,
                                minute: rule.endMinute % 60, second: 0, of: .now) ?? .now
        return "\(start.formatted(date: .omitted, time: .shortened))–\(end.formatted(date: .omitted, time: .shortened))"
    }

    private func refresh() { refresh(access: authorization.authorizationStatus) }

    private func refresh(access: AuthorizationStatus) {
        do {
            rules = try FocusRuleStore.refresh(access: access).filter { $0.kind == .schedule }
            message = nil
        } catch {
            message = error.localizedDescription
        }
    }
}

private struct FavoritePauseEditor: View {
    @Environment(\.dismiss) private var dismiss
    @State private var message: String?
    let favorite: Favorite
    let save: (Int) -> Bool

    var body: some View {
        BWPage(title: "Opening pause") {
            BWCopy(favorite.name, size: 22)
            ForEach(Set([0, 5, 10, 15, 30, favorite.pauseSeconds]).sorted(), id: \.self) { seconds in
                BWAction(seconds == 0 ? "Off" : "\(seconds) seconds", primary: seconds == favorite.pauseSeconds) {
                    if save(seconds) {
                        dismiss()
                    } else {
                        message = "Couldn’t save the opening pause. Reopen Detox and try again."
                    }
                }
                .accessibilityValue(seconds == favorite.pauseSeconds ? "Selected" : "")
            }
            if let message { BWCopy(message, size: 13) }
        }
    }
}

private struct FocusRuleEditor: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @State private var draft: FocusRule
    @State private var isPicking = false
    @State private var isConfirmingDeletion = false
    @State private var message: String?
    @ScaledMetric(relativeTo: .body) private var rowSize = 18
    private let original: FocusRule
    private let existing: Bool
    private let onChange: () -> Void

    init(rule: FocusRule, existing: Bool, onChange: @escaping () -> Void) {
        _draft = State(initialValue: rule)
        original = rule
        self.existing = existing
        self.onChange = onChange
    }

    private var allowed: Bool { authorization.authorizationStatus == .approved }

    var body: some View {
        BWPage(title: draft.kind.title) {
            if draft.kind == .schedule {
                BWToggle("Schedule enabled", isOn: $draft.enabled)
            }
            if !allowed {
                BWCopy("Screen Time access is required to change this rule.")
            } else if draft.needsSelection {
                BWCopy("Choose your apps again to restore this rule.")
            }

            Group {
                BWField("Rule name", text: $draft.name)
                if draft.favoriteID != nil {
                    BWCopy("Choose this same app in Apple’s picker to set its daily limit.", size: 13)
                }
                BWRow(draft.kind == .dailyLimit ? "Choose app" : "Choose apps") { isPicking = true }
                ForEach(Array(draft.apps), id: \.self) { token in
                    Label(token)
                        .labelStyle(.titleOnly)
                        .font(.system(size: rowSize))
                        .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                        .padding(.horizontal, 8)
                }
                BWCopy(draft.kind == .dailyLimit
                     ? "Choose one app. Keep Phone, Settings, and Black&White Phone available."
                     : "Choose individual apps. Keep Phone, Settings, and Black&White Phone available.", size: 13)
            }
            .disabled(!allowed)

            if draft.kind == .dailyLimit {
                Picker("Time per day", selection: $draft.allowanceMinutes) {
                    ForEach(FocusRule.allowances, id: \.self) { minutes in
                        Text("\(minutes) min").tag(minutes)
                    }
                }
                .pickerStyle(.menu)
                .font(.system(size: rowSize))
                .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                .padding(.horizontal, 8)
                .disabled(!allowed)
                if allowed, existing, !original.needsSelection,
                   original.selection == draft.selection,
                   original.allowanceMinutes == draft.allowanceMinutes,
                   let token = original.apps.first {
                    DailyAllowanceReport(token: token, allowanceMinutes: original.allowanceMinutes)
                }
            } else {
                scheduleOptions.disabled(!allowed)
            }

            BWAction("Save rule", primary: true, action: save)
                .disabled(!allowed && (draft.kind != .schedule || draft.enabled))
            if existing {
                BWAction("Delete rule") { isConfirmingDeletion = true }
            }
            if let message { BWCopy(message, size: 13) }
        }
        .familyActivityPicker(isPresented: $isPicking, selection: $draft.selection)
        .onChange(of: authorization.authorizationStatus) { old, new in
            if old == .approved, new != .approved {
                isPicking = false
                draft.selection = FamilyActivitySelection(includeEntireCategory: false)
                if existing { draft.needsSelection = true }
            }
        }
        .confirmationDialog("Delete this rule?", isPresented: $isConfirmingDeletion, titleVisibility: .visible) {
            Button("Delete rule", role: .destructive, action: delete)
        }
    }

    private var scheduleOptions: some View {
        let calendar = Calendar.current
        let days = (0..<7).map { (calendar.firstWeekday - 1 + $0) % 7 + 1 }
        return Group {
            DatePicker("Starts", selection: time(\.startMinute), displayedComponents: .hourAndMinute)
                .datePickerStyle(.compact)
                .font(.system(size: rowSize))
                .padding(8)
                .frame(minHeight: 48)
            DatePicker("Ends", selection: time(\.endMinute), displayedComponents: .hourAndMinute)
                .datePickerStyle(.compact)
                .font(.system(size: rowSize))
                .padding(8)
                .frame(minHeight: 48)
            if draft.endMinute < draft.startMinute {
                BWCopy("Ends the following day.", size: 13)
            }

            BWCopy("Starts on", size: 13)
            ForEach(days, id: \.self) { day in
                BWToggle(calendar.weekdaySymbols[day - 1], isOn: Binding(
                    get: { draft.weekdays.contains(day) },
                    set: { selected in
                        if selected { draft.weekdays.insert(day) }
                        else { draft.weekdays.remove(day) }
                    }
                ))
            }
        }
    }

    private func time(_ key: WritableKeyPath<FocusRule, Int>) -> Binding<Date> {
        Binding {
            let minutes = draft[keyPath: key]
            // A stable reference day keeps time pickers independent of today's daylight-saving change.
            return Calendar.current.date(bySettingHour: minutes / 60, minute: minutes % 60,
                                         second: 0, of: Date(timeIntervalSinceReferenceDate: 0)) ?? .now
        } set: { date in
            let components = Calendar.current.dateComponents([.hour, .minute], from: date)
            draft[keyPath: key] = (components.hour ?? 0) * 60 + (components.minute ?? 0)
        }
    }

    private func save() {
        do {
            try FocusRuleStore.save(draft)
            onChange()
            dismiss()
        } catch {
            report(error)
        }
    }

    private func delete() {
        do {
            try FocusRuleStore.remove(original)
            onChange()
            dismiss()
        } catch {
            report(error)
        }
    }

    private func report(_ error: Error) {
        message = error.localizedDescription
        UIAccessibility.post(notification: .announcement, argument: message)
    }
}
