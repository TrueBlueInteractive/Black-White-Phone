/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import FamilyControls
import StoreKit
import SwiftUI
import UIKit
import WidgetKit

@main
struct BlackWhitePhoneApp: App {
    var body: some Scene {
        WindowGroup { PhoneScreen() }
    }
}

// iOS has no default Home app slot. This app sets up the real Home Screen (widget, wallpaper, grayscale)
// and Screen Time; it is not a launcher itself.
private struct PhoneScreen: View {
    private enum Route: Hashable {
        case homeScreen, blackAndWhite, favorites, privacy, detox, permissions, feeds, support
        case add(String?), edit(UUID), feed(FeedSite), focusSwitch(quickStart: Bool)
    }

    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage("onboardingProgress") private var onboardingProgress = 0
    @AppStorage("onboardingGoal") private var goalName = ""
    @AppStorage("onboardingNextGoals") private var nextGoalNames = ""
    @State private var favorites = FavoriteStore.load()
    @State private var favoriteDraft: [Favorite]?
    @State private var appearance = FavoriteStore.loadAppearance()
    @State private var path: [Route] = []
    @State private var pause: OpeningPause?
    @State private var widgetRequest: URL?
    @State private var message: String?
    @State private var showMore = false
    @State private var showSchedules = false

    private var isOnboarding: Bool { onboardingProgress < PhoneOnboarding.done }
    /// The other goals chosen at first launch that are still on the list to set up, in the order picked.
    private var nextGoals: [OnboardingGoal] {
        nextGoalNames.split(separator: ",").compactMap { OnboardingGoal(rawValue: String($0)) }
    }
    /// The list shows each time the person is back on the main screen.
    private var goalsLeft: [OnboardingGoal] { isOnboarding || !path.isEmpty ? [] : nextGoals }
    private var homeFavorites: [Favorite] { favorites.filter(\.isOnHome) }

    var body: some View {
        NavigationStack(path: $path) {
            settingsScreen
                .navigationDestination(for: Route.self, destination: destination)
        }
        .accessibilityHidden(isOnboarding || !goalsLeft.isEmpty)
        .overlay {
            if isOnboarding {
                PhoneOnboarding(finish: finishOnboarding)
            } else if !goalsLeft.isEmpty {
                GoalList(goals: goalsLeft, start: { takeNextGoal($0) }, skip: { takeNextGoal(nil) })
            }
        }
        .tint(.primary)
        .preferredColorScheme(appearance == .light ? .light : .dark)
        .sheet(item: $pause) { opening in
            OpeningPauseScreen(pause: opening) {
                guard pause?.id == opening.id, scenePhase == .active,
                      UIApplication.shared.applicationState == .active,
                      let current = favorites.first(where: { $0.widgetURL == opening.favorite.widgetURL }) else { return }
                pause = nil
                launch(current)
            }
        }
        .alert("Black&White Phone", isPresented: Binding(
            get: { message != nil }, set: { if !$0 { message = nil } }
        )) {
            Button("OK", role: .cancel) { message = nil }
        } message: { Text(message ?? "") }
        .onOpenURL { url in
            if url.scheme == "blackwhitephone" {
                switch url.host {
                case "favorites": guard url.path.isEmpty else { return }
                case "favorite": guard UUID(uuidString: String(url.path.dropFirst())) != nil else { return }
                case "feed":
                    if let site = FeedSite(rawValue: String(url.path.dropFirst())) {
                        pause = nil
                        path = [.feeds, .feed(site)]
                    }
                    return
                default: return
                }
            } else {
                // A widget row links straight to its app. If iOS hands that link to this app instead,
                // pass it on, but only for a saved favorite.
                guard homeFavorites.contains(where: { $0.launchURL == url }) else { return }
            }
            widgetRequest = url
            openWidgetRequest()
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active {
                openWidgetRequest()
            } else {
                pause = nil
                if phase == .background { widgetRequest = nil }
            }
        }
        .onChange(of: path) { _, path in
            if !path.contains(.favorites) { favoriteDraft = nil }
        }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in
            openWidgetRequest()
        }
        .onAppear { refreshWidget() }
        // A tip approved outside the app, such as by Ask to Buy, is finished when it arrives.
        .task {
            for await update in StoreKit.Transaction.updates {
                if case .verified(let transaction) = update { await transaction.finish() }
            }
        }
    }

    @ViewBuilder
    private func destination(_ route: Route) -> some View {
        switch route {
        case .homeScreen:
            HomeScreenSetup(hasFavorites: !homeFavorites.isEmpty, chooseFavorites: showFavoritesEditor)
        case .blackAndWhite:
            BlackAndWhiteSetup()
        case .permissions:
            PermissionsScreen { path.append(.detox) }
        case .favorites:
            FavoritesEditorScreen(favorites: favoriteDraft ?? favorites,
                move: moveFavorite, toggle: toggleHome, edit: { path.append(.edit($0.id)) },
                add: addFavorite, done: commitFavorites)
        case .privacy:
            privacyScreen
        case .support:
            SupportScreen()
        case .detox:
            FocusScreen(onFavoritesChange: { favorites = FavoriteStore.load() })
        case .focusSwitch(let quickStart):
            FocusSwitchScreen(quickStart: quickStart)
        case .feeds:
            FeedsScreen { path.append(.feed($0)) }
        case .feed(let site):
            FeedBrowser(site: site)
        case .add(let name):
            FavoriteEditor(entry: FavoriteCatalogEntry.entries.first { $0.name == name }, save: saveFavorite)
        case .edit(let id):
            if let favorite = (favoriteDraft ?? favorites).first(where: { $0.id == id }) {
                FavoriteEditor(favorite: favorite, save: saveFavorite)
            }
        }
    }

    private var settingsScreen: some View {
        BWPage(title: "Black&White Phone") {
            // The rows for what the person came for lead the list.
            if goalName.isEmpty || goalName == OnboardingGoal.home.rawValue {
                homeRows
                blockingRows
            } else {
                blockingRows
                homeRows
            }
            BWToggle("Dark mode", isOn: Binding(
                get: { appearance != .light },
                set: { setAppearance($0 ? .dark : .light) }
            ))
            BWRow("More") { showMore.toggle() }
                .accessibilityValue(showMore ? "Expanded" : "Collapsed")
            if showMore {
                BWRow("Permissions") { path.append(.permissions) }
                BWRow("Schedules") { showSchedules.toggle() }
                    .accessibilityValue(showSchedules ? "Expanded" : "Collapsed")
                if showSchedules { ScheduleSettingsRows() }
                BWRow("Support this project") { path.append(.support) }
                BWRow("Request a feature / report a bug") {
                    openSupportURL("mailto:contact@trueblueinteractive.com")
                }
                RecommendRow()
                BWRow("Privacy and help") { path.append(.privacy) }
                BWCopy("Version \(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0.0")", size: 12)
            }
        }
    }

    @ViewBuilder
    private var homeRows: some View {
        BWRow("Set up Home Screen") { path.append(.homeScreen) }
        BWRow("Favorites", detail: "\(homeFavorites.count) on Home Screen", action: showFavoritesEditor)
        BWRow("Black & white everything") { path.append(.blackAndWhite) }
    }

    @ViewBuilder
    private var blockingRows: some View {
        BWRow("Block Reels & Shorts") { path.append(.feeds) }
        BWRow("Focus switch") { path.append(.focusSwitch(quickStart: false)) }
        BWRow("Detox") { path.append(.detox) }
    }

    private var privacyScreen: some View {
        BWPage(title: "Privacy and help") {
            BWCopy("Favorite names, links, appearance, and optional focus rules and app selections stay on this iPhone. Usage reports are processed inside the Screen Time report extension.")
            BWCopy("Opening a favorite hands its app link or shortcut name to iOS. A missing or renamed shortcut may show an error in Shortcuts.")
            BWCopy("Block Reels & Shorts opens Instagram and YouTube in this app’s own browser. Those sites see your activity as they would in Safari. Black&White Phone only checks the page address to keep Reels and Shorts out. It doesn’t read or keep what you see or type.")
            BWCopy("The app is open source. Tips are paid through Apple’s In-App Purchase, and the app receives no payment details.")
            BWRow("Privacy policy") {
                openSupportURL("https://trueblueinteractive.com/black-white-phone/privacy.html")
            }
            BWRow("Source code") { openSupportURL("https://github.com/AbrahamWisman/Black-White-Phone") }
            BWRow("Contact support") { openSupportURL("mailto:contact@trueblueinteractive.com") }
        }
    }

    // Onboarding ends inside the feature the person asked for, so it works within their first minute.
    private func finishOnboarding(_ goals: [OnboardingGoal], start: Bool) {
        guard let goal = goals.first else { return }
        goalName = goal.rawValue
        // Not now leaves the other goals out too. Every feature stays on the main list.
        nextGoalNames = start ? goals.dropFirst().map(\.rawValue).joined(separator: ",") : ""
        onboardingProgress = PhoneOnboarding.done
        if start { open(goal) }
    }

    /// Starts one of the goals left from first launch, or with no goal drops them all.
    private func takeNextGoal(_ goal: OnboardingGoal?) {
        guard let goal else {
            nextGoalNames = ""
            return
        }
        nextGoalNames = nextGoals.filter { $0 != goal }.map(\.rawValue).joined(separator: ",")
        open(goal)
    }

    private func open(_ goal: OnboardingGoal) {
        switch goal {
        case .reels:
            path = [.feeds]
        case .blockApps:
            path = [.focusSwitch(quickStart: true)]
        case .limits:
            path = [.detox]
        case .home:
            path = [.homeScreen]
            showFavoritesEditor()
        }
    }

    private func openWidgetRequest() {
        guard scenePhase == .active, UIApplication.shared.applicationState == .active,
              let url = widgetRequest else { return }
        widgetRequest = nil
        pause = nil
        if url.scheme == "blackwhitephone", url.host == "favorites" {
            path.removeAll()
            showFavoritesEditor()
            return
        }
        guard let favorite = homeFavorites.first(where: { $0.widgetURL == url || $0.launchURL == url }) else {
            refreshWidget()
            message = "This widget entry is out of date. Try again after the widget refreshes."
            return
        }
        requestLaunch(favorite)
    }

    private func requestLaunch(_ favorite: Favorite) {
        guard scenePhase == .active, UIApplication.shared.applicationState == .active else { return }
        message = nil
        if favorite.pauseSeconds > 0 {
            pause = OpeningPause(favorite: favorite)
        } else {
            pause = nil
            launch(favorite)
        }
    }

    private func launch(_ favorite: Favorite) {
        openURL(favorite.launchURL) { accepted in
            if !accepted { message = favorite.launchFailure }
        }
    }

    private func openSupportURL(_ address: String) {
        guard let url = URL(string: address) else { return }
        openURL(url) { accepted in
            if !accepted { message = "Couldn’t open this link. Try again or email contact@trueblueinteractive.com." }
        }
    }

    private func setAppearance(_ newAppearance: FavoriteStore.Appearance) {
        guard FavoriteStore.saveAppearance(newAppearance) else {
            message = "Couldn’t save the appearance. Try reopening the app."
            return
        }
        appearance = newAppearance
        refreshWidget()
    }

    private func showFavoritesEditor() {
        favoriteDraft = favorites
        path.append(.favorites)
    }

    private func saveFavorite(_ favorite: Favorite) -> Bool {
        var updated = favoriteDraft ?? favorites
        if let index = updated.firstIndex(where: { $0.id == favorite.id }) {
            updated[index] = favorite
        } else {
            updated.append(favorite)
        }
        if favoriteDraft != nil {
            favoriteDraft = updated
            _ = path.popLast()
            return true
        }
        guard persist(updated) else { return false }
        finishFavoriteEditing()
        return true
    }

    private func addFavorite(_ entry: FavoriteCatalogEntry?) {
        if let favorite = entry?.linkFavorite {
            let current = favoriteDraft ?? favorites
            if let existing = current.first(where: { $0.name.localizedCaseInsensitiveCompare(favorite.name) == .orderedSame }) {
                if !existing.isOnHome { toggleHome(existing) }
            } else if favoriteDraft != nil {
                favoriteDraft = current + [favorite]
            } else if !persist(current + [favorite]) {
                message = "Couldn’t add this favorite. Try again."
            }
        } else {
            path.append(.add(entry?.name))
        }
    }

    private func commitFavorites() {
        guard let draft = favoriteDraft, persist(draft) else {
            message = "Couldn’t save favorites. Try again."
            return
        }
        favoriteDraft = nil
        finishFavoriteEditing()
    }

    private func finishFavoriteEditing() {
        if let setup = path.firstIndex(of: .homeScreen) {
            path = Array(path[...setup])
        } else {
            path.removeAll()
        }
    }

    private func toggleHome(_ favorite: Favorite) {
        var updated = favoriteDraft ?? favorites
        guard let index = updated.firstIndex(where: { $0.id == favorite.id }) else { return }
        if updated[index].isOnHome {
            updated[index].isOnHome = false
        } else {
            var newMember = updated.remove(at: index)
            newMember.isOnHome = true
            updated.append(newMember)
        }
        if favoriteDraft != nil {
            favoriteDraft = updated
        } else if !persist(updated) {
            message = "Couldn’t update Home favorites. Try again."
        }
    }

    private func moveFavorite(_ id: UUID, _ target: UUID) {
        guard var updated = favoriteDraft,
              let sourceIndex = updated.firstIndex(where: { $0.id == id && $0.isOnHome }),
              let targetIndex = updated.firstIndex(where: { $0.id == target && $0.isOnHome }),
              sourceIndex != targetIndex else { return }
        let moving = updated.remove(at: sourceIndex)
        updated.insert(moving, at: targetIndex)
        favoriteDraft = updated
    }

    private func persist(_ updated: [Favorite]) -> Bool {
        guard FavoriteStore.save(updated) else { return false }
        favorites = updated
        refreshWidget()
        return true
    }

    private func refreshWidget() {
        WidgetCenter.shared.reloadTimelines(ofKind: FavoriteStore.widgetKind)
    }
}

private struct FavoriteEditor: View {
    @Environment(\.openURL) private var openURL
    @Environment(\.colorScheme) private var colorScheme
    @State private var name: String
    @State private var method: Favorite.LaunchMethod
    @State private var link: String
    @State private var shortcutName: String
    @State private var pauseSeconds: Int
    @State private var message: String?
    private let originalID: UUID?
    private let isOnHome: Bool
    let save: (Favorite) -> Bool

    init(favorite: Favorite? = nil, entry: FavoriteCatalogEntry? = nil, save: @escaping (Favorite) -> Bool) {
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
        BWPage(title: originalID == nil ? "New favorite" : "Edit favorite") {
            BWField("Name", text: $name, hint: "Favorite name")
            BWCopy("Open with", size: 13)
            HStack(spacing: 8) {
                BWAction("App link", primary: method == .link) { method = .link }
                BWAction("Shortcut", primary: method == .shortcut) { method = .shortcut }
            }
            if method == .link {
                BWField("App link", text: $link, hint: "whatsapp://")
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                BWCopy("Use the app’s own link, such as whatsapp://, or a web address.", size: 14)
            } else {
                BWField("Shortcut name", text: $shortcutName, hint: "Exact name in Shortcuts")
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                BWCopy("Create an Open App shortcut in Shortcuts, then enter its exact name here. A missing or renamed shortcut may show an error in Shortcuts. Phone and Camera open faster from the Dock.", size: 14)
            }
            BWCopy("Opening pause", size: 13)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 72))], spacing: 8) {
                ForEach(Set([0, 5, 10, 15, 30, pauseSeconds]).sorted(), id: \.self) { seconds in
                    BWAction(seconds == 0 ? "Off" : "\(seconds)s", primary: pauseSeconds == seconds) { pauseSeconds = seconds }
                }
            }
            BWCopy("With a pause, the widget opens Black&White Phone first and counts down before the app.", size: 14)
            if let message { BWCopy(message, size: 14) }
            BWAction("Test launch", action: testLaunch).disabled(draft == nil)
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            BWAction("Save favorite", primary: true, action: saveDraft)
                .disabled(draft == nil)
                .padding(.horizontal, 24)
                .frame(maxWidth: 600)
                .frame(maxWidth: .infinity)
                .background(colorScheme == .dark ? Color.black : Color.white)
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
        if !save(draft) { report("Couldn’t save the favorite. Try reopening the app.") }
    }

    private func report(_ text: String) {
        message = text
        UIAccessibility.post(notification: .announcement, argument: text)
    }
}

private struct OpeningPause: Identifiable {
    let id = UUID()
    let favorite: Favorite
    let deadline: ContinuousClock.Instant

    init(favorite: Favorite) {
        self.favorite = favorite
        deadline = .now.advanced(by: .seconds(favorite.pauseSeconds))
    }
}

private struct OpeningPauseScreen: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var ready = false
    let pause: OpeningPause
    let open: () -> Void

    var body: some View {
        TimelineView(.animation(minimumInterval: reduceMotion ? 1 : 0.05, paused: ready)) { _ in
            let remaining = ContinuousClock.now.duration(to: pause.deadline).components
            let seconds = max(0, Double(remaining.seconds) + Double(remaining.attoseconds) / 1e18)
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack {
                        BWCopy("Opening pause", size: 22)
                        Spacer()
                        Button { dismiss() } label: {
                            Image(systemName: "xmark").font(.system(size: 20))
                                .frame(width: 48, height: 48)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Close")
                    }
                    BWCopy("Open \(pause.favorite.name)?", size: 24)
                    VStack(alignment: .leading, spacing: 8) {
                        BWCopy(seconds > 0 ? "\(Int(ceil(seconds))) sec left" : "Ready", size: 15)
                        GeometryReader { proxy in
                            Capsule().fill(Color.primary.opacity(0.18))
                            Capsule().fill(Color.primary)
                                .frame(width: proxy.size.width * min(1, seconds / Double(pause.favorite.pauseSeconds)))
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
        .foregroundStyle(.primary)
        .bwBackSwipe { dismiss() }
        .presentationDetents([.height(360), .large])
        .presentationCornerRadius(24)
        .presentationDragIndicator(.hidden)
        .presentationBackground(colorScheme == .dark ? Color.black : Color.white)
        .task(id: pause.id) {
            do {
                try await ContinuousClock().sleep(until: pause.deadline)
                ready = true
            } catch { return }
        }
    }
}

private extension Favorite {
    var launchFailure: String {
        method == .link
            ? "Couldn’t open the link. Check that the app is installed and the link is right."
            : "Couldn’t open Shortcuts. Check that it’s installed and try again."
    }
}
