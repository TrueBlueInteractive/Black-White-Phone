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

    let id: UUID
    let name: String
    let method: LaunchMethod
    let destination: String
    let pauseSeconds: Int
    var isOnHome: Bool
    let launchURL: URL
    private let widgetToken: UUID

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
                  let scheme = link.scheme?.lowercased(), scheme != "file",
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

    init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        let id = try values.decode(UUID.self, forKey: .id)
        guard let favorite = try Favorite(
            id: id,
            widgetToken: values.decodeIfPresent(UUID.self, forKey: .widgetToken) ?? id,
            name: values.decode(String.self, forKey: .name),
            method: values.decode(LaunchMethod.self, forKey: .method),
            destination: values.decode(String.self, forKey: .destination),
            pauseSeconds: values.decodeIfPresent(Int.self, forKey: .pauseSeconds) ?? 0,
            isOnHome: values.decodeIfPresent(Bool.self, forKey: .isOnHome) ?? true
        ) else {
            throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath, debugDescription: "Invalid favorite"))
        }
        self = favorite
    }

    var widgetURL: URL {
        // An old widget snapshot must not open the new destination after an edit.
        URL(string: "blackwhitephone://favorite/\(widgetToken.uuidString)")!
    }

    // Widget rows open the app directly. Only an opening pause needs Black&White Phone in between.
    var widgetLink: URL { pauseSeconds > 0 ? widgetURL : launchURL }
}
