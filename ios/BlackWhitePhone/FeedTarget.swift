/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

enum FeedTarget: String, CaseIterable, Identifiable, Codable {
    case instagram = "Instagram"
    case youtube = "YouTube"
    case snapchat = "Snapchat"
    case tiktok = "TikTok"

    var id: String { rawValue }
    var feed: String {
        switch self {
        case .instagram: return "Reels"
        case .youtube: return "Shorts"
        case .snapchat: return "Spotlight"
        case .tiktok: return "Home"
        }
    }

    var schemes: [String] {
        switch self {
        case .instagram: return ["instagram://"]
        case .youtube: return ["youtube://"]
        case .snapchat: return ["snapchat://"]
        case .tiktok: return ["snssdk1233://", "tiktok://"]
        }
    }
    var templateKey: String { "feed.icons.v2." + rawValue }
}
