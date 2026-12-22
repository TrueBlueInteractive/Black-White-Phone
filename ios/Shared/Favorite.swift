/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

struct Favorite: Codable, Equatable, Identifiable {
    enum LaunchMethod: String, CaseIterable, Codable {
        case link
        case shortcut
    }

    static let maximumPauseSeconds = 300

    // Only an app's bare root may be handled as a native feed launch. Keep deep
    // links, web addresses and shortcut names intact, even if they look similar.
    var nativeFeedScheme: String? {
        guard method == .link, let scheme = launchURL.scheme?.lowercased(),
              ["instagram", "youtube", "snapchat", "snssdk1233", "tiktok"].contains(scheme) else { return nil }
        switch destination.dropFirst(scheme.count) {
        case ":", ":/", "://", ":///": return scheme
        default: return nil
        }
    }

    let id: UUID
    let name: String
    let method: LaunchMethod
    let destination: String
    let pauseSeconds: Int
    var isOnHome: Bool
    let launchURL: URL
    let widgetToken: UUID

    init?(id: UUID = UUID(), name: String, method: LaunchMethod, destination: String, pauseSeconds: Int = 0,
          isOnHome: Bool = true) {
        self.init(
            id: id, widgetToken: UUID(), name: name, method: method,
            destination: destination, pauseSeconds: pauseSeconds, isOnHome: isOnHome
        )
    }

    private init?(id: UUID, widgetToken: UUID, name: String, method: LaunchMethod, destination: String,
                  pauseSeconds: Int, isOnHome: Bool = true) {
        let name = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let destination = destination.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty, !destination.isEmpty,
              (0...Self.maximumPauseSeconds).contains(pauseSeconds) else { return nil }

        let launchURL: URL?
        switch method {
        case .link:
            // App links (whatsapp://, music://) open the app itself; web links need a host.
            guard let link = URLComponents(string: destination),
                  let scheme = link.scheme?.lowercased(), !["blackwhitephone", "file", "javascript", "data", "about", "blob", "prefs", "app-prefs"].contains(scheme),
                  destination.rangeOfCharacter(from: .controlCharacters) == nil,
                  link.user == nil, link.password == nil else { return nil }
            if ["https", "http"].contains(scheme), link.host?.isEmpty != false { return nil }
            launchURL = link.url
        case .shortcut:
            let queryCharacters = CharacterSet(
                charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~"
            )
            guard let encodedName = destination.addingPercentEncoding(withAllowedCharacters: queryCharacters) else {
                return nil
            }
            launchURL = URL(string: "shortcuts://run-shortcut?name=\(encodedName)")
        }
        guard let launchURL else { return nil }

        self.id = id
        self.name = name
        self.method = method
        self.destination = destination
        self.pauseSeconds = pauseSeconds
        self.isOnHome = isOnHome
        self.launchURL = launchURL
        self.widgetToken = widgetToken
    }

    private enum CodingKeys: String, CodingKey {
        case id, name, method, destination, pauseSeconds, isOnHome, widgetToken
    }

    // Keep retired tokens in the store's uniqueness check. A cached widget for
    // one of these routes must never resolve to another favorite.
    struct Stored: Decodable {
        let id: UUID
        let widgetToken: UUID
        let favorite: Favorite?

        init(from decoder: Decoder) throws {
            let values = try decoder.container(keyedBy: CodingKeys.self)
            let id = try values.decode(UUID.self, forKey: .id)
            self.id = id
            widgetToken = try values.decodeIfPresent(UUID.self, forKey: .widgetToken) ?? id
            let method = try values.decode(LaunchMethod.self, forKey: .method)
            let destination = try values.decode(String.self, forKey: .destination)
            if method == .link && ["blackwhitephone://feed/instagram", "blackwhitephone://feed/youtube"].contains(destination) {
                favorite = nil
                return
            }
            favorite = try Favorite(
                id: id, widgetToken: widgetToken, name: values.decode(String.self, forKey: .name),
                method: method, destination: destination,
                pauseSeconds: values.decodeIfPresent(Int.self, forKey: .pauseSeconds) ?? 0,
                isOnHome: values.decodeIfPresent(Bool.self, forKey: .isOnHome) ?? true
            )
            guard favorite != nil else {
                throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath, debugDescription: "Invalid favorite"))
            }
        }
    }

    init(from decoder: Decoder) throws {
        guard let favorite = try Stored(from: decoder).favorite else {
            throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath, debugDescription: "Retired favorite"))
        }
        self = favorite
    }

    var widgetURL: URL {
        // An old widget snapshot must not open the new destination after an edit.
        URL(string: "blackwhitephone://favorite/\(widgetToken.uuidString)")!
    }

    // A cached widget can outlive a pause change, edit or deletion. Resolve only the saved token.
    static func resolve(_ url: URL, in favorites: [Favorite]) -> Favorite? {
        favorites.first { $0.isOnHome && $0.widgetURL == url }
    }
}

struct FavoriteSearch {
    let query: String

    init(_ text: String) {
        query = text.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    func results(in favorites: [Favorite]) -> [Favorite] {
        favorites.filter { query.isEmpty || $0.name.localizedStandardContains(query) }
    }

    // Only the explicit web action uses this URL. A literal plus must survive form decoding.
    var webURL: URL? {
        guard !query.isEmpty else { return nil }
        var components = URLComponents()
        components.scheme = "https"
        components.host = "www.google.com"
        components.path = "/search"
        components.queryItems = [URLQueryItem(name: "q", value: query)]
        components.percentEncodedQuery = components.percentEncodedQuery?.replacingOccurrences(of: "+", with: "%2B")
        return components.url
    }
}
