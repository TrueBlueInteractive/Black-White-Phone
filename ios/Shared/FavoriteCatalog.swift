/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

struct FavoriteCatalogEntry: Identifiable {
    let name: String
    var link: String? = nil
    var id: String { name }

    var linkFavorite: Favorite? {
        guard let link else { return nil }
        return Favorite(name: name, method: .link, destination: link)
    }

    // Apps open through their own link. Apps without a dependable public link (Camera, Phone, Safari…)
    // use an Open App shortcut, which briefly shows Shortcuts. Links are checked on a device in release.md.
    static let entries: [Self] = [
        .init(name: "App Store", link: "itms-apps://"),
        .init(name: "Apple Maps", link: "maps://"),
        .init(name: "Books", link: "ibooks://"),
        .init(name: "Calendar", link: "calshow://"),
        .init(name: "Camera"),
        .init(name: "Chrome", link: "googlechrome://"),
        .init(name: "Clock"),
        .init(name: "Discord", link: "discord://"),
        .init(name: "Facebook", link: "fb://"),
        .init(name: "Files", link: "shareddocuments://"),
        .init(name: "Firefox", link: "firefox://"),
        .init(name: "Gmail", link: "googlegmail://"),
        .init(name: "Google Drive", link: "googledrive://"),
        .init(name: "Google Maps", link: "comgooglemaps://"),
        .init(name: "Health", link: "x-apple-health://"),
        .init(name: "Instagram", link: "instagram://"),
        .init(name: "Instagram without Reels", link: "blackwhitephone://feed/instagram"),
        .init(name: "LinkedIn", link: "linkedin://"),
        .init(name: "Mail", link: "message://"),
        .init(name: "Messages", link: "sms:"),
        .init(name: "Messenger", link: "fb-messenger://"),
        .init(name: "Music", link: "music://"),
        .init(name: "Netflix", link: "nflx://"),
        .init(name: "Notes", link: "mobilenotes://"),
        .init(name: "Outlook", link: "ms-outlook://"),
        .init(name: "Phone"),
        .init(name: "Photos", link: "photos-redirect://"),
        .init(name: "Podcasts", link: "podcasts://"),
        .init(name: "Reminders", link: "x-apple-reminderkit://"),
        .init(name: "Safari"),
        .init(name: "Settings"),
        .init(name: "Signal", link: "sgnl://"),
        .init(name: "Slack", link: "slack://"),
        .init(name: "Snapchat", link: "snapchat://"),
        .init(name: "Spotify", link: "spotify://"),
        .init(name: "Teams", link: "msteams://"),
        .init(name: "Telegram", link: "tg://"),
        .init(name: "Uber", link: "uber://"),
        .init(name: "Waze", link: "waze://"),
        .init(name: "Weather"),
        .init(name: "WhatsApp", link: "whatsapp://"),
        .init(name: "X", link: "twitter://"),
        .init(name: "YouTube", link: "youtube://"),
        .init(name: "YouTube without Shorts", link: "blackwhitephone://feed/youtube"),
        .init(name: "Zoom", link: "zoomus://")
    ]

    static func matching(_ search: String) -> [Self] {
        let query = search.trimmingCharacters(in: .whitespacesAndNewlines)
        return entries.filter { query.isEmpty || $0.name.localizedStandardContains(query) }
    }
}
