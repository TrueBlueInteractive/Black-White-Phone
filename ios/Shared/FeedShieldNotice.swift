/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation
#if !os(Linux)
import ManagedSettings
#endif

// The shield is drawn by another process, sometimes before the host can
// run again. Publish the outcome before restoring the Screen Time gate.
struct FeedShieldNotice: Codable {
    enum Reason: String, Codable {
        case detected, lostControls, sharingEnded, stalled, sessionLimit

        func explanation(app: String, feed: String) -> String {
            switch self {
            case .detected: return "\(feed) detected. Screen sharing stopped."
            case .lostControls: return "Couldn’t recognize \(app)’s controls. Sharing stopped without detecting \(feed)."
            case .sharingEnded: return "Screen sharing ended without detecting \(feed)."
            case .stalled: return "Screen updates stopped. Sharing ended without detecting \(feed)."
            case .sessionLimit: return "The 10-minute session ended without detecting \(feed)."
            }
        }
    }

    private let token: ApplicationToken
    private let reason: Reason
    private let date: Date

    // One replaceable notice. Never write frame data, OCR output or a log.
    private static var url: URL? {
        #if os(Linux)
        guard let root = ProcessInfo.processInfo.environment["XDG_CONFIG_HOME"] else { return nil }
        return URL(fileURLWithPath: root).appendingPathComponent("feed-notice.json")
        #else
        return FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: "group.dev.blackwhite.phone")?
            .appendingPathComponent("Library/Caches/feed-notice.json")
        #endif
    }

    static func publish(_ reason: Reason, for token: ApplicationToken, now: Date = Date()) {
        guard let url else { return }
        do {
            let notice = Self(token: token, reason: reason, date: now)
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try JSONEncoder().encode(notice).write(to: url, options: .atomic)
        } catch {
            clear()
        }
    }

    static func recent(for token: ApplicationToken, now: Date = Date()) -> Reason? {
        guard let url, let data = try? Data(contentsOf: url),
              let notice = try? JSONDecoder().decode(Self.self, from: data),
              notice.token == token, (0..<45).contains(now.timeIntervalSince(notice.date)) else { return nil }
        return notice.reason
    }

    static func clear() {
        if let url { try? FileManager.default.removeItem(at: url) }
    }
}
