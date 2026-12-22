/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import FamilyControls
import SwiftUI
import UIKit

struct FocusScreen: View {
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @State private var rules: [FocusRule] = []
    @State private var loadError: String?
    @State private var damaged = false
    @State private var confirmingReset = false
    @State private var alertMessage: String?
    @State private var updating = false
    @State private var editorRule: FocusRule?

    private var allowed: Bool {
        #if targetEnvironment(simulator)
        false
        #else
        authorization.authorizationStatus.canManageScreenTime
        #endif
    }

    var body: some View {
        BWPage(title: "Detox", hideTitle: true) {
            if allowed {
                UsageReports { selection in
                    var limit = FocusRule(kind: .dailyLimit)
                    limit.selection = selection
                    editorRule = limit
                }
                .disabled(updating || damaged)
            } else {
                accessControls
            }

            if let loadError {
                BWCopy(loadError, size: 14)
                BWRow("Try again", chevron: "arrow.clockwise") { refresh() }
                if damaged {
                    BWRow("Reset limits and schedules") { confirmingReset = true }
                        .disabled(updating)
                }
            }

            if !damaged {
                ruleSection(.dailyLimit)
                ruleSection(.schedule)
            }
        }
        .navigationDestination(isPresented: Binding(
            get: { editorRule != nil },
            set: { if !$0 { editorRule = nil } }
        )) {
            if let rule = editorRule {
                FocusRuleEditor(
                    rule: rule,
                    existing: rules.contains { $0.id == rule.id }
                )
                .id(rule.id)
            }
        }
        .onChange(of: authorization.authorizationStatus) { old, new in
            let revoked = old.canManageScreenTime && !new.canManageScreenTime
            refresh(access: revoked ? .denied : new)
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { refresh() }
        }
        .onAppear { refresh() }
        .confirmationDialog("Reset all limits and schedules?", isPresented: $confirmingReset, titleVisibility: .visible) {
            Button("Reset limits and schedules", role: .destructive) {
                update { try await FocusRuleStore.resetDamagedRules() }
            }
        } message: {
            Text("This removes all saved daily limits and schedules, including any blocks they apply. Your Focus switch stays as it is.")
        }
        .alert("Detox", isPresented: Binding(
            get: { alertMessage != nil },
            set: { if !$0 { alertMessage = nil } }
        )) {
            Button("OK", role: .cancel) { alertMessage = nil }
        } message: {
            Text(alertMessage ?? "")
        }
    }

    @ViewBuilder
    private var accessControls: some View {
        #if targetEnvironment(simulator)
        BWCopy("You can explore the editors here. Selecting apps, saving rules and viewing usage require a physical iPhone.", size: 14)
        #else
        BWCopy("Use Screen Time to see your usage and block apps, categories or websites. Your activity stays on this iPhone.", size: 14)
        BWAction("Allow Screen Time access", primary: true) { requestAccess() }
            .disabled(updating)
        if authorization.authorizationStatus == .denied,
           let settings = URL(string: UIApplication.openSettingsURLString) {
            BWRow("Open iPhone Settings") { openURL(settings) }
        }
        #endif
    }

    @ViewBuilder
    private func ruleSection(_ kind: FocusRule.Kind) -> some View {
        let limits = kind == .dailyLimit
        let matching = rules.filter { $0.kind == kind }
        BWDivider()
        BWSection(limits ? "Daily limits" : "Schedules")
        if matching.isEmpty {
            BWCopy(limits ? "Set a daily time allowance for an app, category or website."
                          : "Block apps during work hours or overnight.", size: 14)
        } else {
            TimelineView(.everyMinute) { _ in
                VStack(spacing: 0) {
                    ForEach(matching) { rule in
                        RuleRow(
                            rule: rule,
                            allowed: allowed,
                            open: { editorRule = rule },
                            toggle: { toggleSchedule(rule) }
                        )
                    }
                }
            }
            .disabled(updating)
        }
        BWRow(limits ? "Add daily limit" : "Add schedule", chevron: "plus") {
            #if targetEnvironment(simulator)
            editorRule = FocusRule(kind: kind)
            #else
            if allowed {
                editorRule = FocusRule(kind: kind)
            } else {
                requestAccess { editorRule = FocusRule(kind: kind) }
            }
            #endif
        }
        .disabled(updating)
    }

    private func toggleSchedule(_ rule: FocusRule) {
        if !rule.enabled && (!allowed || rule.needsSelection || !rule.hasSelection) {
            var draft = rule
            draft.enabled = true
            if allowed {
                editorRule = draft
            } else {
                draft.selection = FamilyActivitySelection()
                draft.needsSelection = true
                requestAccess { editorRule = draft }
            }
            return
        }
        update { try await FocusRuleStore.setEnabled(!rule.enabled, for: rule) }
    }

    private func requestAccess(onSuccess: (() -> Void)? = nil) {
        update {
            do {
                try await authorization.requestAuthorization(for: .individual)
                if allowed { onSuccess?() }
            } catch {
                alertMessage = "Screen Time access is unavailable. Check this app’s Screen Time access in Settings."
            }
        }
    }

    private func update(_ work: @escaping @MainActor () async throws -> Void) {
        guard !updating else { return }
        updating = true
        Task { @MainActor in
            defer { updating = false }
            do {
                try await work()
            } catch {
                alertMessage = error.localizedDescription
            }
            await load(access: authorization.authorizationStatus)
        }
    }

    private func refresh(access: AuthorizationStatus? = nil) {
        Task { await load(access: access ?? authorization.authorizationStatus) }
    }

    private func load(access: AuthorizationStatus) async {
        #if !targetEnvironment(simulator)
        do {
            rules = try await FocusRuleStore.refresh(access: access)
            loadError = nil
            damaged = false
        } catch {
            if case FocusRuleError.damaged = error {
                damaged = true
                rules = []
            } else if let saved = try? await FocusRuleStore.rules() {
                rules = saved
            }
            loadError = error.localizedDescription
        }
        #endif
    }
}

private struct RuleRow: View {
    let rule: FocusRule
    let allowed: Bool
    let open: () -> Void
    let toggle: () -> Void
    @ScaledMetric(relativeTo: .body) private var titleSize = 18.0
    @ScaledMetric(relativeTo: .footnote) private var detailSize = 13.0

    private var detail: String {
        let schedule = rule.kind == .schedule
        let boundary = schedule
            ? "\(rule.timeWindowLabel) · \(weekdaySummary(rule.weekdays))"
            : "\(formattedDuration(TimeInterval(rule.allowanceMinutes) * 60)) a day"
        if !rule.enabled { return "Off · \(boundary)" }
        if !allowed { return "Paused · Screen Time access required · \(boundary)" }
        if rule.needsSelection { return "Choose apps again · \(boundary)" }
        if rule.active { return (schedule ? "Blocking · " : "Limit reached · ") + boundary }
        return boundary
    }

    var body: some View {
        HStack(spacing: 8) {
            Button(action: open) {
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 3) {
                        Group {
                            if !rule.trimmedName.isEmpty {
                                Text(rule.trimmedName)
                            } else if allowed, rule.hasSelection, !rule.needsSelection {
                                ActivityTitle(selection: rule.selection, fallback: rule.selectionSummary)
                            } else {
                                Text(rule.kind.title)
                            }
                        }
                        .font(.system(size: titleSize))
                        Text(detail)
                            .font(.system(size: detailSize))
                            .foregroundStyle(BWPalette.muted)
                    }
                    .fixedSize(horizontal: false, vertical: true)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    if rule.kind == .dailyLimit {
                        Image(systemName: "chevron.right")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(BWPalette.muted)
                    }
                }
                .padding(.vertical, 8)
                .frame(minHeight: 48)
                .contentShape(Rectangle())
            }
            .accessibilityElement(children: .combine)
            .accessibilityHint("Edit \(rule.kind.title.lowercased())")

            if rule.kind == .schedule {
                Button(action: toggle) {
                    BWSwitchCapsule(isOn: rule.enabled)
                        .padding(.vertical, 10)
                        .padding(.leading, 8)
                        .contentShape(Rectangle())
                }
                .sensoryFeedback(.impact(weight: .light), trigger: rule.enabled)
                .accessibilityLabel("\(rule.displayTitle) enabled")
                .accessibilityValue(rule.enabled ? "On" : "Off")
            }
        }
        .buttonStyle(.plain)
        .padding(.horizontal, 8)
    }
}

private struct FocusRuleEditor: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @State private var draft: FocusRule
    @State private var minutes: String
    @State private var pickerSelection = FamilyActivitySelection(includeEntireCategory: false)
    @State private var isPicking = false
    @State private var isConfirmingDeletion = false
    @State private var saving = false
    @State private var message: String?
    @ScaledMetric(relativeTo: .body) private var rowSize = 18.0
    @ScaledMetric(relativeTo: .callout) private var chipWidth = 80.0
    private let original: FocusRule
    private let existing: Bool

    init(rule: FocusRule, existing: Bool) {
        _draft = State(initialValue: rule)
        _minutes = State(initialValue: String(rule.allowanceMinutes))
        original = rule
        self.existing = existing
    }

    private var allowed: Bool {
        #if targetEnvironment(simulator)
        false
        #else
        authorization.authorizationStatus.canManageScreenTime
        #endif
    }

    private var validMinutes: Int? {
        guard minutes.allSatisfy(\.isNumber), let value = Int(minutes),
              FocusRule.allowanceRange.contains(value) else { return nil }
        return value
    }

    private var editable: Bool {
        #if targetEnvironment(simulator)
        true
        #else
        allowed || (existing && draft.kind == .schedule && !draft.enabled)
        #endif
    }

    private var canSave: Bool {
        guard !saving else { return false }
        let pausing = existing && draft.kind == .schedule && !draft.enabled
        if !pausing {
            guard allowed, draft.hasSelection, !draft.needsSelection,
                  draft.selection.shieldLimitMessage == nil else { return false }
        }
        switch draft.kind {
        case .dailyLimit: return validMinutes != nil
        case .schedule: return draft.duration >= 15 && !draft.weekdays.isEmpty
        }
    }

    var body: some View {
        BWPage(title: draft.kind.title) {
            if !allowed {
                #if targetEnvironment(simulator)
                BWCopy("Choose apps and save on a physical iPhone.", size: 14)
                #else
                BWCopy("Allow Screen Time access to use this rule.", size: 14)
                if let settings = URL(string: UIApplication.openSettingsURLString) {
                    BWRow("Open iPhone Settings") { openURL(settings) }
                }
                #endif
            } else if draft.needsSelection {
                BWCopy("Choose your apps again to restore this rule.", size: 14)
            }

            if draft.kind == .schedule {
                BWToggle("Enabled", isOn: $draft.enabled)
            }

            BWRow("Apps & websites", detail: draft.hasSelection ? draft.selectionSummary : "Choose apps, categories or websites") {
                pickerSelection = draft.selection
                isPicking = true
            }
            .disabled(!allowed)

            if allowed, draft.hasSelection {
                if let warning = draft.selection.shieldLimitMessage {
                    BWCopy(warning, size: 14)
                } else {
                    SelectedTokensList(selection: draft.selection)
                }
            }

            Group {
                if draft.kind == .dailyLimit {
                    allowanceOptions
                } else {
                    scheduleOptions
                }
                BWField(
                    "Name (optional)",
                    text: $draft.name,
                    hint: draft.kind == .dailyLimit ? "e.g. Social media" : "e.g. Workday, Sleep"
                )
                .padding(.top, 12)
            }
            .disabled(!editable)

            if existing {
                BWAction("Delete rule") { isConfirmingDeletion = true }
                    .padding(.top, 8)
            }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            BWAction(saving ? "Saving…" : "Save", primary: true) { commit() }
                .disabled(!canSave)
                .padding(.horizontal, 24)
                .padding(.vertical, 8)
                .frame(maxWidth: 600)
                .frame(maxWidth: .infinity)
                .background(BWPalette.paper)
        }
        .disabled(saving)
        .allowsHitTesting(!saving)
        .sheet(isPresented: $isPicking) {
            FocusSelectionSheet(
                title: draft.kind == .dailyLimit ? "Apps to limit" : "Apps to block",
                selection: $pickerSelection,
                allowed: allowed,
                onSave: { chosen in
                    guard allowed else { return }
                    draft.selection = chosen
                    draft.needsSelection = !draft.hasSelection
                    isPicking = false
                },
                onCancel: { isPicking = false }
            )
        }
        .onAppear {
            if !existing && !draft.hasSelection && allowed {
                pickerSelection = draft.selection
                isPicking = true
            }
        }
        .onChange(of: authorization.authorizationStatus) { old, new in
            if old.canManageScreenTime && !new.canManageScreenTime {
                isPicking = false
                pickerSelection = FamilyActivitySelection()
                draft.selection = FamilyActivitySelection()
                draft.needsSelection = existing
            }
        }
        .confirmationDialog("Delete this rule?", isPresented: $isConfirmingDeletion, titleVisibility: .visible) {
            Button("Delete rule", role: .destructive) { commit(deleting: true) }
        }
        .alert("Couldn’t update rule", isPresented: Binding(
            get: { message != nil },
            set: { if !$0 { message = nil } }
        )) {
            Button("OK", role: .cancel) { message = nil }
        } message: {
            Text(message ?? "")
        }
    }

    @ViewBuilder
    private var allowanceOptions: some View {
        BWSection("Daily allowance")
        BWCopy("Your selection shares one limit. Time already used today counts. The limit resets at midnight.", size: 14)
        BWField("Minutes", text: $minutes, hint: "30")
            .keyboardType(.numberPad)
        if validMinutes == nil {
            BWCopy("Enter a whole number from \(FocusRule.allowanceRange.lowerBound) to \(FocusRule.allowanceRange.upperBound) minutes.", size: 14)
        }
        LazyVGrid(columns: [GridItem(.adaptive(minimum: chipWidth), spacing: 8)], spacing: 8) {
            ForEach(FocusRule.allowances, id: \.self) { value in
                BWChip(title: shortAllowance(value), selected: validMinutes == value) {
                    minutes = String(value)
                }
                .frame(minHeight: 48)
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 4)

        if allowed, existing, !original.needsSelection,
           original.selection == draft.selection,
           original.allowanceMinutes == validMinutes,
           original.hasSelection {
            DailyAllowanceReport(selection: original.selection, allowanceMinutes: original.allowanceMinutes)
                .padding(.top, 8)
        }
    }

    private var scheduleOptions: some View {
        let calendar = Calendar.current
        let days = (0..<7).map { (calendar.firstWeekday - 1 + $0) % 7 + 1 }
        return Group {
            BWSection("Time")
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
            if draft.duration < 15 {
                BWCopy("Choose a window of at least 15 minutes.", size: 14)
            } else if draft.endMinute < draft.startMinute {
                BWCopy("Ends the following day.", size: 14)
            }

            BWSection("Starts on")
            LazyVGrid(columns: [GridItem(.adaptive(minimum: max(48, chipWidth * 0.62)), spacing: 6)], spacing: 6) {
                ForEach(days, id: \.self) { day in
                    let selected = draft.weekdays.contains(day)
                    let short = calendar.shortWeekdaySymbols[day - 1]
                    let full = calendar.weekdaySymbols[day - 1]
                    Button {
                        if selected { draft.weekdays.remove(day) }
                        else { draft.weekdays.insert(day) }
                    } label: {
                        Text(short)
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(selected ? BWPalette.paper : BWPalette.ink)
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .background(selected ? BWPalette.ink : BWPalette.surface, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(full)
                    .accessibilityValue(selected ? "Selected" : "Not selected")
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            if draft.weekdays.isEmpty {
                BWCopy("Choose at least one start day.", size: 14)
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

    private func commit(deleting: Bool = false) {
        guard !saving, deleting || canSave else { return }
        if draft.kind == .dailyLimit, let validMinutes { draft.allowanceMinutes = validMinutes }
        saving = true
        Task { @MainActor in
            defer { saving = false }
            do {
                if deleting {
                    try await FocusRuleStore.remove(original)
                } else {
                    try await FocusRuleStore.save(draft)
                }
                dismiss()
            } catch {
                message = error.localizedDescription
            }
        }
    }
}

private func shortAllowance(_ minutes: Int) -> String {
    if minutes >= 60 {
        let hours = minutes / 60
        let rem = minutes % 60
        return rem == 0 ? "\(hours)h" : "\(hours)h \(rem)m"
    }
    return "\(minutes)m"
}

private func weekdaySummary(_ weekdays: Set<Int>) -> String {
    if weekdays.count == 7 { return "Every day" }
    if weekdays == [2, 3, 4, 5, 6] { return "Weekdays" }
    if weekdays == [1, 7] { return "Weekends" }
    let calendar = Calendar.current
    let ordered = (0..<7).map { (calendar.firstWeekday - 1 + $0) % 7 + 1 }.filter { weekdays.contains($0) }
    return ordered.map { calendar.shortWeekdaySymbols[$0 - 1] }.joined(separator: ", ")
}
