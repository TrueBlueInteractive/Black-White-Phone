/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import SwiftUI

struct FittingFavorites: View {
    let favorites: [Favorite]
    private let minimumRowHeight: CGFloat = 48

    var body: some View {
        GeometryReader { geometry in
            // Even the shortest rows need this height. Measure only prefixes that could fit.
            let maximumCount = min(favorites.count, Int(max(0, geometry.size.height) / minimumRowHeight))
            ViewThatFits(in: .vertical) {
                ForEach((1..<(maximumCount + 1)).reversed(), id: \.self) { count in
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(favorites.prefix(count)) { favorite in
                            Link(destination: favorite.widgetURL) {
                                Text(verbatim: favorite.name)
                                    .fixedSize(horizontal: false, vertical: true)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(.vertical, 8)
                                    .frame(minHeight: minimumRowHeight)
                                    .contentShape(Rectangle())
                            }
                            .accessibilityLabel(Text(verbatim: favorite.name))
                            .accessibilityHint(favorite.pauseSeconds > 0 ? "Starts an opening pause" : "Opens this favorite")
                        }
                    }
                    .frame(width: geometry.size.width, alignment: .leading)
                    .fixedSize(horizontal: false, vertical: true)
                }
                Link(favorites.isEmpty ? "Add favorites" : "Open favorites",
                     destination: URL(string: "blackwhitephone://favorites")!)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        }
        .buttonStyle(.plain)
    }
}
