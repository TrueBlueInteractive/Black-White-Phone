/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

enum FavoriteStore {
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

    enum Failure: Error { case unavailable, damaged }

    static func load(in directory: URL? = sharedDirectory) throws -> [Favorite] {
        guard let directory else { throw Failure.unavailable }
        do {
            let data = try Data(contentsOf: directory.appendingPathComponent("favorite.json"))
            let records = try JSONDecoder().decode([Favorite.Stored].self, from: data)
            try validate(ids: records.map(\.id), tokens: records.map(\.widgetToken))
            return records.compactMap(\.favorite)
        } catch CocoaError.fileReadNoSuchFile {
            return []
        } catch is DecodingError {
            throw Failure.damaged
        }
    }

    // Only the app writes favorites. Recheck after confirmation, so a good
    // list or a temporarily inaccessible file can never be reset here.
    static func resetDamagedList(in directory: URL? = sharedDirectory) throws {
        do {
            _ = try load(in: directory)
        } catch Failure.damaged {
            try save([], in: directory)
        }
    }

    private static func validate(ids: [UUID], tokens: [UUID]) throws {
        guard Set(ids).count == ids.count, Set(tokens).count == tokens.count else { throw Failure.damaged }
    }

    static func save(_ favorites: [Favorite], in directory: URL? = sharedDirectory) throws {
        guard let directory else { throw Failure.unavailable }
        try validate(ids: favorites.map(\.id), tokens: favorites.map(\.widgetToken))
        let data = try JSONEncoder().encode(favorites)
        try data.write(to: directory.appendingPathComponent("favorite.json"), options: .atomic)
    }
}
