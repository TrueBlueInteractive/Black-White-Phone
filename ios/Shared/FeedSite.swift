/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

// iPhone apps can't change Instagram or YouTube, so Block Reels & Shorts opens their websites in this
// app instead. CSS hides the Reels and Shorts entry points, and any Reels or Shorts address is sent
// elsewhere, so the endless viewers stay out of reach even after a site change breaks the CSS.
enum FeedSite: String, CaseIterable, Hashable {
    case instagram, youtube

    var name: String {
        switch self {
        case .instagram: "Instagram"
        case .youtube: "YouTube"
        }
    }

    var home: URL {
        switch self {
        case .instagram: URL(string: "https://www.instagram.com/")!
        case .youtube: URL(string: "https://m.youtube.com/")!
        }
    }

    /// Opens this site in Black&White Phone, for example from a Home Screen favorite.
    var link: URL { URL(string: "blackwhitephone://feed/\(rawValue)")! }

    /// Where to go instead of a Reels or Shorts page, or nil when the page can stay.
    static func redirect(for url: URL) -> URL? {
        guard let host = url.host?.lowercased() else { return nil }
        let parts = url.path.split(separator: "/").map(String.init)
        func on(_ domain: String) -> Bool { host == domain || host.hasSuffix("." + domain) }

        // /reels/ is Instagram's endless viewer. A single reel someone sends (/reel/<id>/) stays open.
        if on("instagram.com"), parts.first == "reels" { return FeedSite.instagram.home }

        if on("youtube.com"), parts.first == "shorts" {
            // A Short plays as an ordinary video, so there's no swiping on to the next one.
            guard parts.count > 1, var watch = URLComponents(string: "https://m.youtube.com/watch") else {
                return FeedSite.youtube.home
            }
            watch.queryItems = [URLQueryItem(name: "v", value: parts[1])]
            return watch.url
        }
        return nil
    }

    // ponytail: selectors match the sites as of Nov 2026 and need updating when they change.
    // The address redirect above still keeps the viewers closed when these stop matching.
    // One rule per selector, so a selector the browser rejects doesn't drop the others.
    static let hidingCSS = [
        #"a[href^="/reels/"]"#, #"a[href^="/shorts/"]"#,
        "ytm-reel-shelf-renderer", "ytm-shorts-lockup-view-model", "ytm-shorts-lockup-view-model-v2",
        "ytm-rich-section-renderer:has(ytm-shorts-lockup-view-model, ytm-shorts-lockup-view-model-v2)",
        "grid-shelf-view-model:has(ytm-shorts-lockup-view-model, ytm-shorts-lockup-view-model-v2)",
        "ytm-pivot-bar-item-renderer:has(.pivot-shorts)",
        #"ytm-video-with-context-renderer:has(a[href^="/shorts/"])"#,
        #"ytm-compact-video-renderer:has(a[href^="/shorts/"])"#,
    ].map { "\($0) { display: none !important; }" }.joined(separator: "\n")

    /// Adds `hidingCSS` to every page as it starts loading.
    static var hidingScript: String {
        let css = (try? JSONEncoder().encode(hidingCSS)).flatMap { String(data: $0, encoding: .utf8) } ?? "''"
        return "(function(){var s=document.createElement('style');s.textContent=\(css);"
            + "document.documentElement.appendChild(s);})();"
    }
}
