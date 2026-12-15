/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

enum FavoriteStore {
    enum Appearance: String {
        case light
        case dark
    }

    static let widgetKind = "FavoritesWidget"

    private static var sharedDirectory: URL? {
        #if os(iOS)
        let files = FileManager.default
        let shared = files.containerURL(forSecurityApplicationGroupIdentifier: "group.dev.blackwhite.phone")
        #if targetEnvironment(simulator)
        // Unsigned simulator tests can exercise the app without its device provisioning profile.
        if let shared { return shared }
        guard let directory = files.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else { return nil }
        try? files.createDirectory(at: directory, withIntermediateDirectories: true)
        return directory
        #else
        return shared
        #endif
        #else
        return nil
        #endif
    }

    static func load(in directory: URL? = sharedDirectory) -> [Favorite] {
        guard let file = directory?.appendingPathComponent("favorite.json"),
              let data = try? Data(contentsOf: file) else { return [] }
        return (try? JSONDecoder().decode([Favorite].self, from: data)) ?? []
    }

    static func save(_ favorites: [Favorite], in directory: URL? = sharedDirectory) -> Bool {
        guard let file = directory?.appendingPathComponent("favorite.json"),
              Set(favorites.map(\.id)).count == favorites.count else { return false }

        do {
            try JSONEncoder().encode(favorites).write(to: file, options: .atomic)
            return true
        } catch {
            return false
        }
    }

    static func visibleFavorites(in directory: URL? = sharedDirectory) -> [Favorite] {
        load(in: directory).filter(\.isOnHome)
    }

    static func loadAppearance(in directory: URL? = sharedDirectory) -> Appearance {
        guard let file = directory?.appendingPathComponent("appearance.txt"),
              let rawValue = try? String(contentsOf: file, encoding: .utf8) else { return .dark }
        return Appearance(rawValue: rawValue) ?? .dark
    }

    static func saveAppearance(_ appearance: Appearance, in directory: URL? = sharedDirectory) -> Bool {
        guard let file = directory?.appendingPathComponent("appearance.txt") else { return false }

        do {
            try appearance.rawValue.write(to: file, atomically: true, encoding: .utf8)
            return true
        } catch {
            return false
        }
    }
}
