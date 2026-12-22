/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

enum FocusSwitchKind {
    static let appGroup = "group.dev.blackwhite.phone"
    static let widget = "FocusSwitchWidget"
    static let control = "FocusControlWidget"
}

struct FocusSwitchSnapshot: Codable, Equatable {
    let enabled: Bool
    let itemCount: Int
    let summary: String
    let needsSelection: Bool
    let authorized: Bool

    static let empty = FocusSwitchSnapshot(
        enabled: false,
        itemCount: 0,
        summary: "",
        needsSelection: false,
        authorized: false
    )

    var isReady: Bool { authorized && !needsSelection && itemCount > 0 }
}

enum FocusSwitchStatusStore {
    private static var url: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: FocusSwitchKind.appGroup)?
            .appendingPathComponent("focus-widget-status.json")
    }

    static func load() -> FocusSwitchSnapshot {
        guard let url, let data = try? Data(contentsOf: url),
              let snapshot = try? JSONDecoder().decode(FocusSwitchSnapshot.self, from: data) else {
            return .empty
        }
        return snapshot
    }

    // The app is the only writer. Atomic replacement lets readers in the
    // widget process see a complete value without waiting on the app.
    @MainActor
    static func save(_ snapshot: FocusSwitchSnapshot) throws {
        guard let url else { throw CocoaError(.fileWriteUnknown) }
        try JSONEncoder().encode(snapshot).write(to: url, options: .atomic)
    }
}
