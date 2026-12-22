/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import AppIntents
import FamilyControls
import ManagedSettings
import SwiftUI
import UIKit

struct FocusSwitchScreen: View {
    var fromSetup = false
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    @ObservedObject private var focus = FocusModeStore.shared
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @State private var selection = FamilyActivitySelection(includeEntireCategory: false)
    @State private var isPicking = false
    @State private var isRequesting = false
    @State private var enablesOnSave = false
    @State private var message: String?
    @AppStorage("bw.showHomeFocus") private var showHomeFocus = false
    @AppStorage("bw.focusRight") private var focusRight = false
    @AppStorage("bw.focusHeight") private var focusHeight = 0.22
    @State private var positionExpanded = false

    private var allowed: Bool {
        #if targetEnvironment(simulator)
        false
        #else
        authorization.authorizationStatus.canManageScreenTime
        #endif
    }

    var body: some View {
        BWPage(title: "Focus switch") {
            if fromSetup && !allowed {
                SetupIllustration(name: "onboarding_quiet")
                BWCopy("A little quiet", size: 26)
                BWCopy("Choose which apps to pause when you need to focus.")
            }
            BWRow("Switch position", trailing: focusRight ? "Right" : "Left",
                  chevron: positionExpanded ? "chevron.up" : "chevron.down") {
                positionExpanded.toggle()
            }
            if positionExpanded {
                HStack {
                    BWChip(title: "Left", selected: !focusRight) { focusRight = false }
                    BWChip(title: "Right", selected: focusRight) { focusRight = true }
                }
                .padding(.horizontal, 8)
                HStack {
                    Text("Higher")
                    Slider(value: $focusHeight, in: 0...1, step: 0.01)
                        .accessibilityLabel("Vertical position")
                    Text("Lower")
                }
                .font(.footnote)
                .padding(8)
            }
            BWToggle("Show on Home screen", isOn: $showHomeFocus)
            if !allowed {
                accessControls
            } else if !focus.mode.hasSelection {
                if focus.mode.needsSelection {
                    BWCopy("Choose your apps again to restore Focus blocking.", size: 14)
                } else {
                    BWCopy("Pick the apps, categories, or websites to block when Focus is switched on.", size: 14)
                }
                BWAction("Choose apps to block", primary: true) {
                    selection = focus.mode.selection
                    enablesOnSave = true
                    isPicking = true
                }
            } else {
                BWToggle("Enabled", detail: focus.mode.selectionSummary, isOn: Binding(
                    get: { focus.mode.enabled },
                    set: { enabled in update { try focus.setEnabled(enabled) } }
                ))

                BWRow("Blocked apps", detail: focus.mode.selectionSummary) {
                    selection = focus.mode.selection
                    enablesOnSave = false
                    isPicking = true
                }

                SelectedTokensList(selection: focus.mode.selection)
            }

            #if !targetEnvironment(simulator)
            if let text = message ?? focus.message {
                BWCopy(text, size: 13)
            }

            #endif
            BWDivider()
            BWSection("Switch from anywhere")
            if #available(iOS 18, *) {
                BWCopy("In Control Center, tap +, choose Add a Control and pick Black&White Phone.", size: 14)
            }
            BWCopy("On your Home Screen, hold an empty spot, open the widget gallery and add Focus Switch.", size: 14)
            if #unavailable(iOS 27) {
                BWCopy("Using the switch opens Black&White Phone on this iOS version.", size: 14)
            }
            BWCopy("To follow Do Not Disturb, open Settings → Focus → Do Not Disturb → Add Filter → Black&White Phone. Turn on Block selected apps.", size: 14)
            BWCopy("Assign Toggle Focus Switch in Shortcuts or Settings → Action Button.", size: 14)
        }
        .sheet(isPresented: $isPicking) {
            FocusSelectionSheet(
                title: "Focus apps",
                selection: $selection,
                allowed: allowed,
                enablingFocus: enablesOnSave,
                onSave: { chosen in
                    try focus.setSelection(chosen, enableOnSave: enablesOnSave)
                    message = nil
                    enablesOnSave = false
                    isPicking = false
                },
                onCancel: {
                    isPicking = false
                    enablesOnSave = false
                }
            )
        }
        .onChange(of: authorization.authorizationStatus) { old, new in
            if old.canManageScreenTime && !new.canManageScreenTime {
                isPicking = false
                selection = FamilyActivitySelection(includeEntireCategory: false)
            }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { refresh() }
        }
        .onAppear { refresh() }
    }

    @ViewBuilder
    private var accessControls: some View {
        #if targetEnvironment(simulator)
        BWCopy("Screen Time controls require a physical iPhone.", size: 14)
        #else
        BWCopy("Allow Screen Time access to block chosen apps when Focus is switched on.", size: 14)
        BWAction("Allow Screen Time access", primary: true) {
            Task { @MainActor in
                if await authorize() {
                    selection = focus.mode.selection
                    enablesOnSave = true
                    isPicking = true
                }
            }
        }
        .disabled(isRequesting)

        if authorization.authorizationStatus == .denied,
           let settings = URL(string: UIApplication.openSettingsURLString) {
            BWRow("Open iPhone Settings") { openURL(settings) }
        }
        #endif
    }

    @MainActor
    private func authorize() async -> Bool {
        guard !isRequesting else { return false }
        isRequesting = true
        message = nil
        defer { isRequesting = false }
        do {
            try await authorization.requestAuthorization(for: .individual)
            refresh()
            return allowed
        } catch {
            report("Screen Time access is unavailable. Check this app’s Screen Time access in Settings.")
            return false
        }
    }

    private func refresh() {
        update { try focus.refresh(access: authorization.authorizationStatus) }
    }

    private func update(_ action: () throws -> Void) {
        do {
            try action()
            message = nil
        } catch {
            report(error.localizedDescription)
        }
    }

    private func report(_ text: String) {
        message = text
        UIAccessibility.post(notification: .announcement, argument: text)
    }
}

struct FocusSelectionSheet: View {
    let title: String
    @Binding var selection: FamilyActivitySelection
    let allowed: Bool
    var enablingFocus = false
    let onSave: (FamilyActivitySelection) throws -> Void
    let onCancel: () -> Void
    @State private var saveError: String?

    private var empty: Bool {
        selection.applicationTokens.isEmpty && selection.categoryTokens.isEmpty && selection.webDomainTokens.isEmpty
    }

    var body: some View {
        NavigationStack {
            FamilyActivityPicker(selection: $selection)
                .onChange(of: selection) { _, _ in saveError = nil }
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .topBarLeading) {
                        Button("Cancel", action: onCancel)
                    }
                    ToolbarItem(placement: .topBarTrailing) {
                        Button(enablingFocus ? "Start Focus" : "Save") {
                            do { try onSave(selection) }
                            catch { saveError = error.localizedDescription }
                        }
                            .fontWeight(.semibold)
                            .disabled(!allowed || (enablingFocus && empty) || selection.shieldLimitMessage != nil)
                    }
                }
                .safeAreaInset(edge: .bottom) {
                    Text(selection.shieldLimitMessage ?? saveError ??
                         (enablingFocus ? "Start Focus blocks your selection immediately. Keep Phone, Settings and Black&White Phone available."
                                        : "Keep Phone, Settings and Black&White Phone available."))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .padding()
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(.background)
                }
        }
        .tint(BWPalette.ink)
    }
}

struct SelectedTokensList: View {
    let selection: FamilyActivitySelection
    @ScaledMetric(relativeTo: .body) private var fontSize = 16.0

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(selection.applicationTokens), id: \.self) { token in
                Label(token)
                    .labelStyle(.titleOnly)
                    .font(.system(size: fontSize))
                    .foregroundStyle(BWPalette.muted)
                    .frame(maxWidth: .infinity, minHeight: 36, alignment: .leading)
                    .padding(.horizontal, 8)
            }
            ForEach(Array(selection.categoryTokens), id: \.self) { token in
                Label(token)
                    .labelStyle(.titleOnly)
                    .font(.system(size: fontSize))
                    .foregroundStyle(BWPalette.muted)
                    .frame(maxWidth: .infinity, minHeight: 36, alignment: .leading)
                    .padding(.horizontal, 8)
            }
            ForEach(Array(selection.webDomainTokens), id: \.self) { token in
                Label(token)
                    .labelStyle(.titleOnly)
                    .font(.system(size: fontSize))
                    .foregroundStyle(BWPalette.muted)
                    .frame(maxWidth: .infinity, minHeight: 36, alignment: .leading)
                    .padding(.horizontal, 8)
            }
        }
    }
}

// Links an iPhone Focus (Do Not Disturb, Work, Sleep…) to Black&White Phone's Focus switch.
struct FocusSwitchFilter: SetFocusFilterIntent {
    static var title: LocalizedStringResource = "Black&White Phone"
    static var description: IntentDescription? = IntentDescription("Block your Focus switch apps while this Focus is on.")

    @Parameter(title: "Block selected apps", default: false)
    var blocksApps: Bool

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: blocksApps ? "Block selected apps" : "Don’t block apps")
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        try await FocusModeStore.shared.setEnabledFromIntent(blocksApps)
        return .result()
    }
}

struct BlackWhiteShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: ToggleFocusSwitchIntent(),
            phrases: [
                "Toggle Focus in \(.applicationName)",
                "Switch Focus in \(.applicationName)",
            ],
            shortTitle: "Toggle Focus",
            systemImageName: "moon.circle"
        )
    }
}
