/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import SwiftUI

struct FavoritesEditorScreen: View {
    let favorites: [Favorite]
    let move: (UUID, UUID) -> Void
    let toggle: (Favorite) -> Void
    let edit: (Favorite) -> Void
    let add: (FavoriteCatalogEntry?) -> Void
    let done: () -> Void
    @State private var search = ""
    @Environment(\.colorScheme) private var scheme

    private var selected: [Favorite] { favorites.filter(\.isOnHome) }
    private var query: String { search.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var unselected: [Favorite] {
        favorites.filter {
            !$0.isOnHome && (query.isEmpty || $0.name.localizedStandardContains(query))
        }
    }
    private var available: [FavoriteCatalogEntry] {
        FavoriteCatalogEntry.matching(query).filter { entry in
            !favorites.contains { $0.name.localizedCaseInsensitiveCompare(entry.name) == .orderedSame }
        }
    }

    var body: some View {
        BWPage(title: "Favorites") {
            BWField("Search", text: $search, hint: "Search", showLabel: false, inset: 0)
                .padding(.bottom, 12)
            BWCopy("On Home · \(selected.count)", size: 18)
            if selected.isEmpty { BWCopy("No favorites", size: 14) }
            ForEach(selected) { favorite in
                savedRow(favorite)
                    .draggable(favorite.id.uuidString)
                    .dropDestination(for: String.self) { items, _ in
                        guard let value = items.first, let id = UUID(uuidString: value),
                              id != favorite.id, selected.contains(where: { $0.id == id }) else { return false }
                        move(id, favorite.id)
                        return true
                    }
                    .accessibilityActions {
                        if selected.first?.id != favorite.id {
                            Button("Move up") { moveBy(favorite, offset: -1) }
                        }
                        if selected.last?.id != favorite.id {
                            Button("Move down") { moveBy(favorite, offset: 1) }
                        }
                    }
            }
            BWCopy("Add to Home", size: 18)
            ForEach(unselected) { favorite in savedRow(favorite) }
            ForEach(available) { entry in
                FavoriteSelectionRow(entry.name, selected: false) { add(entry) }
            }
            if !query.isEmpty && unselected.isEmpty && available.isEmpty {
                BWCopy("No apps match “\(query)”.", size: 14)
            }
            BWAction("Add custom favorite") { add(nil) }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            BWAction("Done", primary: true, action: done)
                .padding(.horizontal, 24)
                .frame(maxWidth: 600)
                .frame(maxWidth: .infinity)
                .background(BWPalette(scheme: scheme).paper)
        }
    }

    private func savedRow(_ favorite: Favorite) -> some View {
        FavoriteSelectionRow(favorite.name, selected: favorite.isOnHome) {
            toggle(favorite)
        }
        .contextMenu { Button("Edit launch") { edit(favorite) } }
        .accessibilityAction(named: "Edit launch") { edit(favorite) }
    }

    private func moveBy(_ favorite: Favorite, offset: Int) {
        guard let index = selected.firstIndex(where: { $0.id == favorite.id }),
              selected.indices.contains(index + offset) else { return }
        move(favorite.id, selected[index + offset].id)
    }
}

// A row with a tick box. `states` are what VoiceOver reads for unticked and ticked.
struct FavoriteSelectionRow: View {
    let name: String
    let selected: Bool
    let detail: String?
    let states: (String, String)
    let hints: (String, String)
    let action: () -> Void
    @Environment(\.colorScheme) private var scheme
    @ScaledMetric(relativeTo: .body) private var fontSize: CGFloat = 18
    @ScaledMetric(relativeTo: .footnote) private var detailSize: CGFloat = 13

    init(_ name: String, selected: Bool, detail: String? = nil, states: (String, String) = ("Not on Home", "On Home"),
         hints: (String, String) = ("Add to Home", "Remove from Home"), action: @escaping () -> Void) {
        self.name = name
        self.selected = selected
        self.detail = detail
        self.states = states
        self.hints = hints
        self.action = action
    }

    var body: some View {
        let palette = BWPalette(scheme: scheme)
        Button(action: action) {
            HStack(spacing: 14) {
                RoundedRectangle(cornerRadius: 6)
                    .fill(selected ? palette.ink : .clear)
                    .overlay { RoundedRectangle(cornerRadius: 6).strokeBorder(palette.ink, lineWidth: 1.5) }
                    .overlay {
                        if selected {
                            Image(systemName: "checkmark").font(.system(size: 14, weight: .medium))
                                .foregroundStyle(palette.paper)
                        }
                    }
                    .frame(width: 24, height: 24)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 4) {
                    Text(name).font(.system(size: fontSize)).lineSpacing(fontSize * 0.2)
                    if let detail { Text(detail).font(.system(size: detailSize)).foregroundStyle(palette.muted) }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .multilineTextAlignment(.leading)
            }
            .padding(8)
            .frame(minHeight: 48)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(detail.map { "\(name), \($0)" } ?? name)
        .accessibilityValue(selected ? states.1 : states.0)
        .accessibilityHint(selected ? hints.1 : hints.0)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
