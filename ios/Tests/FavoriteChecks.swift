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
        precondition(app.launchURL.absoluteString == "whatsapp://" && app.widgetLink == app.launchURL)
        let paused = Favorite(name: "WhatsApp", method: .link, destination: "whatsapp://", pauseSeconds: 10)!
        precondition(paused.widgetLink == paused.widgetURL)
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
        for site in FeedSite.allCases {
            precondition(FavoriteCatalogEntry.entries.contains { $0.link == site.link.absoluteString })
        }
        checkFeeds()
        print("Favorite checks passed")
    }

    private static func checkFeeds() {
        func redirect(_ address: String) -> String? { FeedSite.redirect(for: URL(string: address)!)?.absoluteString }
        precondition(redirect("https://www.instagram.com/reels/") == "https://www.instagram.com/")
        precondition(redirect("https://www.instagram.com/reels/C1a2b3/") == "https://www.instagram.com/")
        precondition(redirect("https://instagram.com/reels") == "https://www.instagram.com/")
        precondition(redirect("https://www.instagram.com/reel/C1a2b3/") == nil)
        precondition(redirect("https://www.instagram.com/reelsfan/") == nil)
        precondition(redirect("https://www.instagram.com/direct/inbox/") == nil)
        precondition(redirect("https://www.instagram.com.example.com/reels/") == nil)
        precondition(redirect("https://m.youtube.com/shorts/abc123") == "https://m.youtube.com/watch?v=abc123")
        precondition(redirect("https://www.youtube.com/shorts/abc123?feature=share") == "https://m.youtube.com/watch?v=abc123")
        precondition(redirect("https://youtube.com/shorts/") == "https://m.youtube.com/")
        precondition(redirect("https://m.youtube.com/watch?v=abc123") == nil)
        precondition(redirect("https://notyoutube.com/shorts/abc123") == nil)
        precondition(FeedSite.hidingScript.contains("ytm-reel-shelf-renderer") && FeedSite.hidingScript.hasSuffix("})();"))
    }

    private static func checkStore(favorite: Favorite, shortcut: Favorite, edited: Favorite) throws {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: false)
        defer { try? FileManager.default.removeItem(at: directory) }

        precondition(FavoriteStore.load(in: directory).isEmpty)
        precondition(FavoriteStore.loadAppearance(in: directory) == .dark)

        let ordered = [shortcut, favorite]
        precondition(FavoriteStore.save(ordered, in: directory))
        precondition(FavoriteStore.saveAppearance(.dark, in: directory))
        precondition(FavoriteStore.load(in: directory) == ordered)
        precondition(FavoriteStore.visibleFavorites(in: directory) == ordered)

        var staged = shortcut
        staged.isOnHome = false
        precondition(FavoriteStore.save([staged, favorite], in: directory))
        precondition(FavoriteStore.load(in: directory) == [staged, favorite])
        precondition(FavoriteStore.visibleFavorites(in: directory) == [favorite])
        var restored = FavoriteStore.load(in: directory)
        restored[0].isOnHome = true
        precondition(restored[0].id == shortcut.id && restored[0].widgetURL == shortcut.widgetURL)
        precondition(FavoriteStore.save(restored, in: directory))
        precondition(FavoriteStore.visibleFavorites(in: directory) == ordered)
        precondition(!FavoriteStore.save([shortcut, edited], in: directory))
        precondition(FavoriteStore.load(in: directory) == ordered)
        precondition(FavoriteStore.save([favorite, edited], in: directory))
        precondition(FavoriteStore.load(in: directory) == [favorite, edited])
        precondition(FavoriteStore.save([], in: directory) && FavoriteStore.load(in: directory).isEmpty)
        precondition(FavoriteStore.loadAppearance(in: directory) == .dark)
    }
}
