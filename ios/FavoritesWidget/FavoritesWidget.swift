/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation
import SwiftUI
import WidgetKit

@main
struct FavoritesWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: FavoriteStore.widgetKind, provider: FavoriteProvider()) { entry in
            FavoriteRows(entry: entry)
        }
        .configurationDisplayName("Favorites")
        .description("Your favorite apps as plain names. Tap one to open it.")
        .supportedFamilies(Self.families)
    }

    // iOS 27's full-page size gives the favorites a page of their own, with room for more rows.
    private static var families: [WidgetFamily] {
        if #available(iOS 27, *) { return [.systemMedium, .systemLarge, .systemExtraLargePortrait] }
        return [.systemMedium, .systemLarge]
    }
}

private struct FavoriteRows: View {
    @ScaledMetric(relativeTo: .body) private var nameSize = 18.0

    let entry: FavoriteEntry

    private var isDark: Bool { entry.appearance == .dark }

    var body: some View {
        FittingFavorites(favorites: entry.favorites)
            .font(.system(size: nameSize, weight: .regular))
            .lineSpacing(nameSize * 0.2)
            .foregroundStyle(isDark ? Color.white : Color.black)
            .tint(isDark ? Color.white : Color.black)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .containerBackground(for: .widget) {
                isDark ? Color.black : Color.white
            }
    }
}

private struct FavoriteEntry: TimelineEntry {
    let date = Date()
    let favorites: [Favorite]
    let appearance: FavoriteStore.Appearance
}

private struct FavoriteProvider: TimelineProvider {
    func placeholder(in context: Context) -> FavoriteEntry {
        FavoriteEntry(
            favorites: ["Maps", "Music", "Notes"].compactMap { Favorite(name: $0, method: .shortcut, destination: $0) },
            appearance: .dark
        )
    }

    func getSnapshot(in context: Context, completion: @escaping (FavoriteEntry) -> Void) {
        completion(context.isPreview ? placeholder(in: context) : savedEntry())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<FavoriteEntry>) -> Void) {
        completion(Timeline(entries: [savedEntry()], policy: .never))
    }

    private func savedEntry() -> FavoriteEntry {
        FavoriteEntry(favorites: FavoriteStore.visibleFavorites(), appearance: FavoriteStore.loadAppearance())
    }
}
