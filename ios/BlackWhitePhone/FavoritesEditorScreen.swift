/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import SwiftUI
import UIKit

struct FavoritesEditorScreen: View {
    @Environment(\.dismiss) private var dismiss
    @State private var draft: [Favorite]
    @State private var search = ""
    @State private var editor: Editor?
    @State private var showError = false
    @ScaledMetric(relativeTo: .body) private var nameSize = 18.0
    private let fromSetup: Bool
    private let save: ([Favorite]) -> Bool

    private struct Editor: Identifiable {
        let id = UUID()
        var favorite: Favorite?
        var entry: FavoriteCatalogEntry?
    }

    init(favorites: [Favorite], fromSetup: Bool = false, save: @escaping ([Favorite]) -> Bool) {
        self.fromSetup = fromSetup
        _draft = State(initialValue: favorites)
        self.save = save
    }

    private var query: String { search.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var matches: [Favorite] {
        query.isEmpty ? draft : draft.filter { $0.name.localizedStandardContains(query) }
    }
    private var selected: [Favorite] { matches.filter(\.isOnHome) }
    private var hidden: [Favorite] { matches.filter { !$0.isOnHome } }
    private var available: [FavoriteCatalogEntry] {
        FavoriteCatalogEntry.matching(query).filter { entry in
            !draft.contains { $0.name.localizedCaseInsensitiveCompare(entry.name) == .orderedSame }
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            editorPage
            BWAction("Save favorites", primary: true) {
                if save(draft) { dismiss() } else { showError = true }
            }
            .disabled(fromSetup && !draft.contains(where: \.isOnHome))
            .padding(.horizontal, 24)
            .padding(.vertical, 8)
            .frame(maxWidth: 600)
            .frame(maxWidth: .infinity)
        }
        .background(BWPalette.paper.ignoresSafeArea())
        .sheet(item: $editor) { item in
            VStack(spacing: 0) {
                FavoriteSheetHeader(title: item.favorite == nil ? "New favorite" : "Edit favorite", closeLabel: "Cancel")
                    .padding(.horizontal, 24)
                    .padding(.top, 12)
                    .frame(maxWidth: 600)
                FavoriteEditor(favorite: item.favorite, entry: item.entry) { updated in
                    if let index = draft.firstIndex(where: { $0.id == updated.id }) {
                        draft[index] = updated
                    } else {
                        draft.append(updated)
                    }
                    search = ""
                    editor = nil
                }
            }
            .foregroundStyle(BWPalette.ink)
            .tint(BWPalette.ink)
            .presentationBackground(BWPalette.paper)
            .presentationCornerRadius(24)
            .presentationDragIndicator(.hidden)
            .bwBackSwipe { editor = nil }
        }
        .alert("Couldn’t save favorites", isPresented: $showError) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Your changes are still here. Try again after checking your device storage.")
        }
    }

    // A separate footer keeps the last visible row out of the Save button’s
    // touch area, including at the largest text sizes.
    private var editorPage: some View {
        BWPage(title: fromSetup ? "A simpler Home" : "Favorites") {
            if fromSetup && query.isEmpty && selected.isEmpty {
                SetupIllustration(name: "onboarding_home")
                BWCopy("Your everyday apps, without the clutter.")
                BWCopy("1. Pick your apps below.\n2. Save your favorites.\n3. Add the Favorites widget to your iPhone Home Screen.", size: 14)
            }
            BWField("Search apps", text: $search, hint: "Search apps", showLabel: false)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            if !selected.isEmpty {
                BWSection("On Home Screen")
                if query.isEmpty {
                    BWCopy("Drag to reorder. Tap the pencil to set an opening pause or change a link.", size: 14)
                }
                ForEach(selected) { favorite in
                    if query.isEmpty {
                        savedRow(favorite)
                            .draggable(favorite.id.uuidString)
                            .dropDestination(for: String.self) { items, _ in
                                guard let value = items.first, let id = UUID(uuidString: value) else { return false }
                                return move(id, to: favorite.id)
                            }
                    } else {
                        savedRow(favorite)
                    }
                }
            }
            BWSection("Add to Home Screen")
            BWCopy("Choose a link or use a shortcut. This list doesn’t check which apps you have installed.", size: 14)
            BWRow("Add custom favorite", chevron: "plus") { editor = Editor() }
            ForEach(hidden) { favorite in savedRow(favorite) }
            ForEach(available) { entry in
                BWRow(entry.name, detail: entry.link == nil ? "Uses Shortcuts" : nil, chevron: "plus") {
                    if let favorite = entry.linkFavorite {
                        draft.append(favorite)
                        search = ""
                    } else {
                        editor = Editor(entry: entry)
                    }
                }
            }
            if !query.isEmpty && matches.isEmpty && available.isEmpty {
                BWCopy("No apps match “\(query)”.", size: 14)
            }
        }
    }

    private func savedRow(_ favorite: Favorite) -> some View {
        HStack(spacing: 0) {
            Button {
                guard let index = draft.firstIndex(where: { $0.id == favorite.id }) else { return }
                var item = draft.remove(at: index)
                item.isOnHome.toggle()
                draft.append(item)
                search = ""
            } label: {
                HStack(spacing: 14) {
                    BWCheckbox(checked: favorite.isOnHome)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(verbatim: favorite.name).font(.system(size: nameSize))
                        if favorite.pauseSeconds > 0 {
                            Text("\(favorite.pauseSeconds)s pause").font(.footnote).foregroundStyle(BWPalette.muted)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(8)
                .frame(minHeight: 48)
                .contentShape(Rectangle())
            }
            .accessibilityValue(favorite.isOnHome ? "On Home Screen" : "Off Home Screen")
            .accessibilityAddTraits(favorite.isOnHome ? .isSelected : [])
            .accessibilityActions {
                if query.isEmpty && favorite.isOnHome && favorite.id != selected.first?.id {
                    Button("Move up") { moveBy(favorite, offset: -1) }
                }
                if query.isEmpty && favorite.isOnHome && favorite.id != selected.last?.id {
                    Button("Move down") { moveBy(favorite, offset: 1) }
                }
            }
            Button { editor = Editor(favorite: favorite) } label: {
                Image(systemName: "pencil")
                    .frame(width: 48, height: 48)
                    .contentShape(Rectangle())
            }
            .accessibilityLabel("Edit \(favorite.name)")
        }
        .buttonStyle(.plain)
        .contextMenu {
            if query.isEmpty && favorite.isOnHome && favorite.id != selected.first?.id {
                Button("Move up") { moveBy(favorite, offset: -1) }
            }
            if query.isEmpty && favorite.isOnHome && favorite.id != selected.last?.id {
                Button("Move down") { moveBy(favorite, offset: 1) }
            }
            Button("Delete favorite", role: .destructive) { draft.removeAll { $0.id == favorite.id } }
        }
    }

    private func moveBy(_ favorite: Favorite, offset: Int) {
        let visible = selected
        guard let index = visible.firstIndex(of: favorite), visible.indices.contains(index + offset) else { return }
        _ = move(favorite.id, to: visible[index + offset].id)
    }

    private func move(_ source: UUID, to target: UUID) -> Bool {
        guard source != target, let from = draft.firstIndex(where: { $0.id == source && $0.isOnHome }),
              let to = draft.firstIndex(where: { $0.id == target && $0.isOnHome }) else { return false }
        let item = draft.remove(at: from)
        draft.insert(item, at: to)
        return true
    }
}

private struct FavoriteSheetHeader: View {
    let title: String
    let closeLabel: String
    @Environment(\.dismiss) private var dismiss
    @ScaledMetric(relativeTo: .title3) private var titleSize = 22.0

    var body: some View {
        HStack(spacing: 8) {
            Text(title)
                .font(.system(size: titleSize, weight: .medium))
                .accessibilityAddTraits(.isHeader)
                .padding(.leading, 8)
                .frame(maxWidth: .infinity, alignment: .leading)
            Button { dismiss() } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 20))
                    .frame(width: 48, height: 48)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(closeLabel)
        }
    }
}

private struct FavoriteEditor: View {
    @Environment(\.openURL) private var openURL
    @State private var name: String
    @State private var method: Favorite.LaunchMethod
    @State private var link: String
    @State private var shortcutName: String
    @State private var pauseSeconds: Int
    @State private var message: String?
    private let originalID: UUID?
    private let isOnHome: Bool
    let save: (Favorite) -> Void

    init(favorite: Favorite? = nil, entry: FavoriteCatalogEntry? = nil, save: @escaping (Favorite) -> Void) {
        originalID = favorite?.id
        isOnHome = favorite?.isOnHome ?? true
        _name = State(initialValue: favorite?.name ?? entry?.name ?? "")
        _method = State(initialValue: favorite?.method ?? (entry?.link == nil && entry != nil ? .shortcut : .link))
        _link = State(initialValue: favorite?.method == .link ? favorite?.destination ?? "" : entry?.link ?? "")
        _shortcutName = State(initialValue: favorite?.method == .shortcut ? favorite?.destination ?? "" : "")
        _pauseSeconds = State(initialValue: favorite?.pauseSeconds ?? 0)
        self.save = save
    }

    private var draft: Favorite? {
        Favorite(id: originalID ?? UUID(), name: name, method: method,
                 destination: method == .link ? link : shortcutName, pauseSeconds: pauseSeconds, isOnHome: isOnHome)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                BWField("Name", text: $name, hint: "Favorite name")
                    .autocorrectionDisabled()
                BWCopy("Open with", size: 13)
                HStack(spacing: 8) {
                    BWChip(title: "App link", selected: method == .link) { method = .link }
                    BWChip(title: "Shortcut", selected: method == .shortcut) { method = .shortcut }
                }
                if method == .link {
                    BWField("App link", text: $link, hint: "whatsapp://")
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    BWCopy("Use an app link or a full web address.", size: 14)
                } else if method == .shortcut {
                    BWField("Shortcut name", text: $shortcutName, hint: "Exact name in Shortcuts")
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    BWCopy("In Shortcuts, create a shortcut with the Open App action. Enter its exact name here.", size: 14)
                }
                BWSection("Opening pause")
                BWChipRow {
                    ForEach(Set([0, 5, 10, 15, 30, pauseSeconds]).sorted(), id: \.self) { seconds in
                        BWChip(title: seconds == 0 ? "Off" : "\(seconds)s", selected: pauseSeconds == seconds) {
                            pauseSeconds = seconds
                        }
                    }
                }
                BWCopy("Pauses only apply when you open this favorite here or from the widget.", size: 14)
                if method == .link && !link.isEmpty && draft == nil && !name.isEmpty {
                    BWCopy("Enter an app link or a full web address without a username or password.", size: 14)
                }
                if let message { BWCopy(message, size: 14) }
                BWAction("Test launch", action: testLaunch).disabled(draft == nil)
            }
            .padding(.horizontal, 24)
            .padding(.top, 12)
            .frame(maxWidth: 600)
        }
        .scrollDismissesKeyboard(.immediately)
        .submitLabel(.done)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            BWAction("Done", primary: true, action: saveDraft)
                .accessibilityIdentifier("saveFavoriteDraft")
                .disabled(draft == nil)
                .padding(.horizontal, 24)
                .frame(maxWidth: 600)
                .frame(maxWidth: .infinity)
                .background(BWPalette.paper)
        }
        .onChange(of: name) { _, _ in message = nil }
        .onChange(of: link) { _, _ in message = nil }
        .onChange(of: shortcutName) { _, _ in message = nil }
        .onChange(of: method) { _, _ in message = nil }
    }

    private func testLaunch() {
        guard let draft else { return }
        message = nil
        openURL(draft.launchURL) { accepted in
            if !accepted { report(draft.launchFailure) }
        }
    }

    private func saveDraft() {
        guard let draft else { return }
        save(draft)
    }

    private func report(_ text: String) {
        message = text
        UIAccessibility.post(notification: .announcement, argument: text)
    }
}

struct OpeningPause: Identifiable {
    let id = UUID()
    let favorite: Favorite
    let deadline: ContinuousClock.Instant

    init(favorite: Favorite) {
        self.favorite = favorite
        deadline = .now.advanced(by: .seconds(favorite.pauseSeconds))
    }
}

struct OpeningPauseScreen: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var ready = false
    let pause: OpeningPause
    let open: () -> Void

    var body: some View {
        TimelineView(.animation(minimumInterval: reduceMotion ? 1 : 0.05, paused: ready)) { _ in
            let remaining = ContinuousClock.now.duration(to: pause.deadline).components
            let seconds = max(0, Double(remaining.seconds) + Double(remaining.attoseconds) / 1e18)
            ScrollView {
                VStack(alignment: .leading, spacing: 8) {
                    FavoriteSheetHeader(title: "Opening pause", closeLabel: "Close")
                    BWCopy("Open \(pause.favorite.name)?", size: 24)
                    VStack(alignment: .leading, spacing: 8) {
                        BWCopy(seconds > 0 ? "\(Int(ceil(seconds))) sec left" : "Ready", size: 15)
                        GeometryReader { proxy in
                            Capsule().fill(BWPalette.stroke)
                            Capsule().fill(BWPalette.ink)
                                .frame(width: proxy.size.width * min(1, seconds / Double(max(1, pause.favorite.pauseSeconds))))
                        }
                        .frame(height: 4)
                    }
                    .accessibilityElement(children: .combine)
                    BWAction("Open app", primary: seconds == 0) {
                        guard ContinuousClock.now >= pause.deadline else { return }
                        open()
                    }
                    .disabled(seconds > 0)
                    BWAction("Cancel opening") { dismiss() }
                }
                .padding(24)
                .frame(maxWidth: 600)
                .frame(maxWidth: .infinity)
            }
        }
        .foregroundStyle(BWPalette.ink)
        .bwBackSwipe { dismiss() }
        .presentationDetents([.height(360), .large])
        .presentationCornerRadius(24)
        .presentationDragIndicator(.hidden)
        .presentationBackground(BWPalette.paper)
        .task(id: pause.id) {
            do {
                try await ContinuousClock().sleep(until: pause.deadline)
                ready = true
            } catch { return }
        }
    }
}

extension Favorite {
    var launchFailure: String {
        method == .link
            ? "Couldn’t open the link. Check that the app is installed and the link is right."
            : "Couldn’t open Shortcuts. Check that it’s installed and try again."
    }
}

struct FavoriteSearchScreen: View {
    let favorites: [Favorite]
    let open: (Favorite) -> Void
    let editFavorites: () -> Void
    @Environment(\.openURL) private var openURL
    @State private var text = ""
    @State private var failed = false

    var body: some View {
        let search = FavoriteSearch(text)
        let matches = search.results(in: favorites)
        BWPage(title: "Search") {
            BWField("Search", text: $text, hint: "Search", showLabel: false, autofocus: true)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            if matches.isEmpty {
                BWCopy(search.query.isEmpty ? "Add favorites to find them here." : "No matching favorites.", size: 14)
            }
            ForEach(matches) { favorite in
                BWRow(favorite.name, detail: favorite.isOnHome ? nil : "Off Home Screen", chevron: nil) {
                    open(favorite)
                }
            }
            if let url = search.webURL {
                BWRow("Search web", detail: "Send “\(search.query)” to Google", chevron: "arrow.up.right") {
                    openURL(url) { accepted in failed = !accepted }
                }
                if failed { BWCopy("Couldn’t open the search. Check your browser settings.", size: 14) }
            }
            BWDivider()
            BWRow("Manage favorites", action: editFavorites)
            BWCopy("For other installed apps, swipe down on your iPhone Home Screen to use Spotlight.", size: 14)
        }
        .onChange(of: text) { _, _ in failed = false }
    }
}
