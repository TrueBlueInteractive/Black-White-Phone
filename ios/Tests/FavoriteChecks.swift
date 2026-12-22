/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

@main
struct FavoriteChecks {
    static func main() throws {
        let favorite = Favorite(name: " Maps ", method: .link, destination: "https://maps.apple.com/search?query=park")!
        precondition(favorite.name == "Maps" && favorite.launchURL.host == "maps.apple.com")
        precondition(favorite.isOnHome)
        precondition(Favorite(name: "Invalid", method: .link, destination: "file:///private") == nil)
        precondition(Favorite(name: "Invalid", method: .link, destination: "https://user@example.com") == nil)
        precondition(Favorite(name: "Invalid", method: .link, destination: "https://") == nil)
        precondition(Favorite(name: "Invalid", method: .link, destination: "WhatsApp") == nil)
        let app = Favorite(name: "WhatsApp", method: .link, destination: "whatsapp://")!
        precondition(app.launchURL.absoluteString == "whatsapp://")
        let paused = Favorite(name: "WhatsApp", method: .link, destination: "whatsapp://", pauseSeconds: 10)!
        precondition(Favorite.resolve(paused.widgetURL, in: [app, paused]) == paused)
        precondition(Favorite.resolve(app.launchURL, in: [app]) == nil)
        precondition(Favorite.resolve(URL(string: paused.widgetURL.absoluteString + "?url=example")!, in: [paused]) == nil)
        precondition(Favorite(name: " ", method: .shortcut, destination: "Open Maps") == nil)
        precondition(Favorite(name: "Invalid", method: .link, destination: "https://example.com", pauseSeconds: -1) == nil)
        precondition(Favorite(name: "Invalid", method: .link, destination: "https://example.com", pauseSeconds: Favorite.maximumPauseSeconds + 1) == nil)

        let shortcut = Favorite(name: "Notes", method: .shortcut, destination: "A+B & café", pauseSeconds: 10)!
        let components = URLComponents(url: shortcut.launchURL, resolvingAgainstBaseURL: false)
        precondition(components?.queryItems == [URLQueryItem(name: "name", value: "A+B & café")])
        precondition(components?.percentEncodedQuery?.contains("%2B") == true)

        let restored = try JSONDecoder().decode(Favorite.self, from: JSONEncoder().encode(shortcut))
        precondition(restored == shortcut && restored.widgetURL == shortcut.widgetURL)
        precondition(favorite.widgetURL != shortcut.widgetURL)
        precondition(!shortcut.widgetURL.absoluteString.contains("Notes"))

        let staged = Favorite(name: "Staged", method: .shortcut, destination: "Open Notes", isOnHome: false)!
        precondition(!staged.isOnHome)
        var removedFromHome = shortcut
        removedFromHome.isOnHome = false
        let restoredOffHome = try JSONDecoder().decode(Favorite.self, from: JSONEncoder().encode(removedFromHome))
        precondition(restoredOffHome == removedFromHome && !restoredOffHome.isOnHome)
        precondition(restoredOffHome.id == shortcut.id && restoredOffHome.widgetURL == shortcut.widgetURL)
        removedFromHome.isOnHome = true
        precondition(removedFromHome == shortcut)

        let edited = Favorite(id: shortcut.id, name: shortcut.name, method: shortcut.method, destination: "New shortcut")!
        precondition(edited.id == shortcut.id && edited.widgetURL != shortcut.widgetURL)
        try checkStore(favorite: favorite, shortcut: shortcut, edited: edited)
        precondition(FavoriteCatalogEntry.matching("  mApS  ").map(\.name) == ["Apple Maps", "Google Maps"])
        precondition(FavoriteCatalogEntry.matching("unknown destination").isEmpty)
        precondition(FavoriteCatalogEntry.matching(" ").count == FavoriteCatalogEntry.entries.count)
        for entry in FavoriteCatalogEntry.entries where entry.link != nil {
            precondition(entry.linkFavorite != nil, "Invalid catalog link for \(entry.name)")
        }
        precondition(Set(FavoriteCatalogEntry.entries.map(\.name)).count == FavoriteCatalogEntry.entries.count)
        for link in ["file:///tmp/x", "javascript:alert(1)", "data:text/html,test", "blackwhitephone://focus", "App-Prefs:root"] {
            precondition(Favorite(name: "Invalid", method: .link, destination: link) == nil)
        }
        checkNativeFeeds()
        let items = [app, staged, favorite]
        precondition(FavoriteSearch(" ").results(in: items) == items)
        precondition(FavoriteSearch(" STAGED ").results(in: items) == [staged])
        precondition(FavoriteSearch("whats").results(in: items) == [app])
        precondition(FavoriteSearch("Missing").results(in: items).isEmpty)
        precondition(FavoriteSearch(" ").webURL == nil)
        let query = "C++ & tea #1? 🫖"
        let url = FavoriteSearch(query).webURL!
        precondition(url.scheme == "https" && url.host == "www.google.com" && url.path == "/search")
        precondition(url.absoluteString.contains("C%2B%2B"))
        precondition(URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems == [URLQueryItem(name: "q", value: query)])
        print("Favorite and search checks passed")
    }

    private static func checkNativeFeeds() {
        let roots = ["Instagram": "instagram", "YouTube": "youtube", "Snapchat": "snapchat", "TikTok": "snssdk1233"]
        for (name, scheme) in roots {
            let entries = FavoriteCatalogEntry.matching(name)
            precondition(entries.count == 1 && entries[0].link == "\(scheme)://")
            precondition(entries[0].linkFavorite?.nativeFeedScheme == scheme)
        }
        for scheme in Array(roots.values) + ["tiktok"] {
            for suffix in [":", ":/", "://", ":///"] {
                let link = " \(scheme.uppercased())\(suffix) "
                precondition(Favorite(name: "Renamed", method: .link, destination: link)?.nativeFeedScheme == scheme)
            }
            for suffix in [":profile", "://profile", ":///reels", ":////", "://?q=1", "://#tab", "://?", "://#", "://:123"] {
                precondition(Favorite(name: "Custom", method: .link, destination: scheme + suffix)?.nativeFeedScheme == nil)
            }
        }
        precondition(Favorite(name: "Instagram", method: .shortcut, destination: "instagram://")?.nativeFeedScheme == nil)
        precondition(Favorite(name: "Instagram", method: .link, destination: "https://instagram.com/")?.nativeFeedScheme == nil)
        precondition(Favorite(name: "TikTok", method: .link, destination: "tiktok-example://")?.nativeFeedScheme == nil)
        for path in ["instagram", "youtube", "instagram?url=x"] {
            precondition(Favorite(name: "Retired", method: .link, destination: "blackwhitephone://feed/" + path) == nil)
        }
    }

    private static func checkStore(favorite: Favorite, shortcut: Favorite, edited: Favorite) throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: false)
        defer { try? FileManager.default.removeItem(at: directory) }

        func check(_ expected: [Favorite]) throws {
            let loaded = try FavoriteStore.load(in: directory)
            precondition(loaded == expected)
        }

        try check([])
        let file = directory.appendingPathComponent("favorite.json")
        let native = Favorite(name: "My photos", method: .link, destination: "instagram://", pauseSeconds: 30)!
        let namedShortcut = Favorite(name: "Saved shortcut", method: .shortcut, destination: "blackwhitephone://feed/youtube", isOnHome: false)!
        let kept = [native, namedShortcut, favorite]
        let encoded = try JSONSerialization.jsonObject(with: JSONEncoder().encode(kept)) as! [[String: Any]]
        let instagramToken = UUID()
        let youtubeID = UUID()
        var instagram: [String: Any] = [
            "id": UUID().uuidString, "name": "Custom name", "widgetToken": instagramToken.uuidString,
            "method": "link", "destination": "blackwhitephone://feed/instagram"
        ]
        let youtube: [String: Any] = [
            "id": youtubeID.uuidString, "name": "YouTube without Shorts", "method": "link",
            "destination": "blackwhitephone://feed/youtube"
        ]
        try JSONSerialization.data(withJSONObject: [instagram, encoded[0], youtube, encoded[1], encoded[2]]).write(to: file)
        let migrated = try FavoriteStore.load(in: directory)
        precondition(migrated == kept)
        precondition(Favorite.resolve(native.widgetURL, in: migrated) == native)
        for token in [instagramToken, youtubeID] {
            precondition(Favorite.resolve(URL(string: "blackwhitephone://favorite/\(token.uuidString)")!, in: migrated) == nil)
        }
        try FavoriteStore.save(migrated, in: directory)
        try check(kept)
        instagram["widgetToken"] = native.widgetToken.uuidString
        try JSONSerialization.data(withJSONObject: [instagram, encoded[0]]).write(to: file)
        do {
            _ = try FavoriteStore.load(in: directory)
            preconditionFailure("Reused the retired favorite’s widget token")
        } catch FavoriteStore.Failure.damaged {}

        let ordered = [shortcut, favorite]
        try FavoriteStore.save(ordered, in: directory)
        try FavoriteStore.resetDamagedList(in: directory)
        try check(ordered)
        var hidden = shortcut
        hidden.isOnHome = false
        precondition(Favorite.resolve(shortcut.widgetURL, in: [hidden]) == nil)
        precondition(Favorite.resolve(shortcut.widgetURL, in: [edited]) == nil)
        try FavoriteStore.save([hidden, favorite], in: directory)
        try check([hidden, favorite])
        do {
            try FavoriteStore.save([shortcut, edited], in: directory)
            preconditionFailure("Accepted two records with the same id")
        } catch FavoriteStore.Failure.damaged {}
        try check([hidden, favorite])
        try FavoriteStore.save([], in: directory)
        try check([])
        try Data("corrupt".utf8).write(to: directory.appendingPathComponent("favorite.json"))
        do {
            _ = try FavoriteStore.load(in: directory)
            preconditionFailure("Treated corrupt data as an empty collection")
        } catch FavoriteStore.Failure.damaged {}
        try FavoriteStore.resetDamagedList(in: directory)
        try check([])
        do {
            try FavoriteStore.resetDamagedList(in: nil)
            preconditionFailure("Missing App Group must fail safely")
        } catch FavoriteStore.Failure.unavailable {}
    }
}
