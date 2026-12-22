/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import AppIntents
import Foundation

// Only the app has Family Controls access. Never return success if a system
// surface incorrectly dispatches a toggle to the widget process.
@MainActor
private func performFocusChange(_ enabled: Bool?) async throws {
    #if WIDGET_EXTENSION
    struct RequiresApp: LocalizedError {
        var errorDescription: String? { "Open Black&White Phone to change Focus." }
    }
    throw RequiresApp()
    #else
    try await FocusModeStore.shared.setEnabledFromIntent(enabled)
    #endif
}

// Shortcuts and Siri, plus widgets where the system supports explicit routing.
struct ToggleFocusSwitchIntent: AppIntent {
    static let title: LocalizedStringResource = "Toggle Focus Switch"
    static let description: IntentDescription? = IntentDescription("Turns Black&White Phone’s Focus switch on or off.")

    #if compiler(>=6.4)
    @available(iOS 27.0, *)
    static var allowedExecutionTargets: IntentExecutionTargets { .main }
    #endif

    func perform() async throws -> some IntentResult {
        try await performFocusChange(nil)
        return .result()
    }
}

// Older widgets need to open the app to run with the app's entitlements.
struct OpenAndToggleFocusIntent: AppIntent {
    static let title: LocalizedStringResource = "Open and toggle Focus"
    static let isDiscoverable = false
    static let openAppWhenRun = true

    #if compiler(>=6.2)
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .foreground(.immediate) }
    #endif

    func perform() async throws -> some IntentResult {
        try await performFocusChange(nil)
        return .result()
    }
}

@available(iOS 18.0, *)
struct SetFocusSwitchIntent: SetValueIntent {
    static let title: LocalizedStringResource = "Set Focus Switch"
    static let description: IntentDescription? = IntentDescription("Turns Black&White Phone’s Focus switch on or off.")
    static let openAppWhenRun = true

    #if compiler(>=6.2)
    @available(iOS 26.0, *)
    static var supportedModes: IntentModes { .foreground(.immediate) }
    #endif
    #if compiler(>=6.4)
    @available(iOS 27.0, *)
    static var allowedExecutionTargets: IntentExecutionTargets { .main }
    #endif

    @Parameter(title: "Focus")
    var value: Bool

    func perform() async throws -> some IntentResult {
        try await performFocusChange(value)
        return .result()
    }
}
