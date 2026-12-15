/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import AppIntents
import FamilyControls
import SwiftUI
import UIKit

struct FocusSwitchScreen: View {
    let quickStart: Bool

    var body: some View {
        BWPage(title: "Focus switch") {
            AppBlockControls(focus: .shared, enabledLabel: "Enabled", pickerTitle: "Focus apps", quickStart: quickStart)
            BWCopy("Once your apps are chosen, an iPhone Focus can switch this for you. Open Settings → Focus, choose a Focus, tap Add Filter → Black&White Phone and turn on Block selected apps. Turning that Focus on or off in Control Center then switches this too.", size: 14)
        }
    }
}

// Choose apps and switch their block on and off. With quickStart (from onboarding) it asks for
// Screen Time access, opens the app picker and blocks the chosen apps without further taps.
struct AppBlockControls: View {
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    @ObservedObject private var focus: FocusModeStore
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @State private var selection = FamilyActivitySelection(includeEntireCategory: false)
    @State private var isPicking = false
    @State private var isRequesting = false
    @State private var message: String?
    @State private var enablesOnSave = false
    private let enabledLabel: String
    private let pickerTitle: String
    private let quickStart: Bool

    init(focus: FocusModeStore, enabledLabel: String, pickerTitle: String, quickStart: Bool = false) {
        _focus = ObservedObject(wrappedValue: focus)
        self.enabledLabel = enabledLabel
        self.pickerTitle = pickerTitle
        self.quickStart = quickStart
    }

    private var allowed: Bool {
        #if targetEnvironment(simulator)
        false
        #else
        authorization.authorizationStatus == .approved
        #endif
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            BWToggle(enabledLabel, isOn: Binding(
                get: { focus.mode.enabled },
                set: { enabled in update { try focus.setEnabled(enabled) } }
            ))
            .disabled(!focus.mode.enabled && focus.mode.selection.applicationTokens.isEmpty)

            if quickStart, focus.mode.enabled {
                BWCopy("These apps are blocked now. Turn \(enabledLabel) off to use them again.", size: 15)
            }

            BWRow("Choose apps", detail: selectionDetail) {
                selection = focus.mode.selection
                isPicking = true
            }
            .disabled(!allowed || focus.mode.enabled)

            ForEach(Array(focus.mode.selection.applicationTokens), id: \.self) { token in
                Label(token)
                    .labelStyle(.titleOnly)
                    .padding(.horizontal, 8)
                    .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
            }

            if focus.mode.needsSelection {
                BWCopy("Choose your apps again to restore app blocking.", size: 15)
            }

            if !allowed { accessControls }
            if let message = message ?? focus.message {
                BWCopy(message, size: 15)
            }
        }
        .sheet(isPresented: $isPicking) { selectionSheet }
        .onChange(of: authorization.authorizationStatus) { old, new in
            if old == .approved && new != .approved {
                isPicking = false
                selection = FamilyActivitySelection(includeEntireCategory: false)
            }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { refresh() }
        }
        .onAppear { refresh() }
        .task { await startQuickly() }
    }

    @MainActor
    private func startQuickly() async {
        #if !targetEnvironment(simulator)
        guard quickStart, !focus.mode.enabled, focus.mode.selection.applicationTokens.isEmpty else { return }
        var ready = allowed
        if !ready { ready = await authorize() }
        guard ready else { return }
        selection = focus.mode.selection
        enablesOnSave = true
        isPicking = true
        #endif
    }

    private var selectionDetail: String {
        let count = focus.mode.selection.applicationTokens.count
        return count == 0 ? "Choose apps" : "\(count) selected"
    }

    @ViewBuilder
    private var accessControls: some View {
        #if targetEnvironment(simulator)
        BWCopy("Screen Time controls require a physical iPhone.", size: 15)
        #else
        BWCopy("Allow Screen Time access to block the apps you choose.", size: 15)
        BWAction("Allow Screen Time access", primary: true, action: requestAccess)
            .disabled(isRequesting)
        if authorization.authorizationStatus == .denied,
           let settings = URL(string: UIApplication.openSettingsURLString) {
            BWRow("Open Settings") { openURL(settings) }
        }
        #endif
    }

    private var selectionSheet: some View {
        NavigationStack {
            FamilyActivityPicker(selection: $selection)
                .navigationTitle(pickerTitle)
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .topBarLeading) {
                        Button("Cancel") {
                            isPicking = false
                            enablesOnSave = false
                        }
                    }
                    ToolbarItem(placement: .topBarTrailing) {
                        Button("Save") {
                            update {
                                try focus.setSelection(selection)
                                if enablesOnSave {
                                    enablesOnSave = false
                                    try focus.setEnabled(true)
                                }
                                isPicking = false
                            }
                        }
                        .disabled(!allowed)
                    }
                }
                .safeAreaInset(edge: .bottom) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Choose individual apps. Keep Phone, Settings, and Black&White Phone available.")
                        if let message { Text(message).foregroundStyle(.secondary) }
                    }
                    .font(.subheadline)
                    .padding()
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(.background)
                }
        }
        .tint(.primary)
    }

    private func requestAccess() {
        Task { @MainActor in _ = await authorize() }
    }

    /// Asks for Screen Time access. True once it is granted.
    @MainActor
    private func authorize() async -> Bool {
        guard !isRequesting else { return false }
        isRequesting = true
        message = nil
        defer { isRequesting = false }
        do {
            try await authorization.requestAuthorization(for: .individual)
            refresh()
            return true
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

// An iPhone Focus filter: the user's own Focus (from Control Center, a schedule or the Lock Screen)
// switches the Focus switch. iOS runs perform() when that Focus turns on, and again with the
// default value (false) when it turns off.
struct FocusSwitchFilter: SetFocusFilterIntent {
    static let title: LocalizedStringResource = "Black&White Phone"
    static let description: IntentDescription? = IntentDescription("Block your Focus switch apps while this Focus is on.")

    @Parameter(title: "Block selected apps", default: false)
    var blocksApps: Bool

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: blocksApps ? "Block selected apps" : "Don’t block apps")
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        try FocusModeStore.shared.setEnabled(blocksApps)
        return .result()
    }
}
