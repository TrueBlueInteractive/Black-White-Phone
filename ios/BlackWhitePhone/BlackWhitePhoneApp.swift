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
    init() {
        let defaults = UserDefaults.standard
        SupportHistory.removeLegacyReminders(from: defaults)
        // Only people who previously finished setup could have used the
        // retired sign-in. Never load a website data store on a normal launch.
        if defaults.object(forKey: "bw.offerSignInCleanup") == nil {
            let upgrading = defaults.integer(forKey: "onboardingProgress") >= 2
            defaults.set(upgrading, forKey: "bw.offerSignInCleanup")
            if upgrading { WidgetCenter.shared.reloadTimelines(ofKind: FavoriteStore.widgetKind) }
        }
    }

    var body: some Scene {
        WindowGroup { PhoneScreen() }
    }
}

private struct PhoneScreen: View {
    private enum Route: Hashable {
        case settings, search, favorites, homeSetup, focusSwitch, detox, monochrome, permissions, support, privacy, policy
        case reels, reelBlocker(FeedTarget)
    }

    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage("onboardingProgress") private var progress = 0
    @AppStorage("setupGoals") private var setupGoals = ""
    @ObservedObject private var focus = FocusModeStore.shared
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @ObservedObject private var prompts = ReelBreak.shared
    @AppStorage("bw.darkMode") private var darkMode = true
    @AppStorage("bw.showHomeFocus") private var showHomeFocus = false
    @AppStorage("bw.focusRight") private var focusRight = false
    @AppStorage("bw.focusHeight") private var focusHeight = 0.22
    @ScaledMetric(relativeTo: .body) private var dateSize = 15.0
    @State private var headerHeight: CGFloat = 110
    @State private var path: [Route] = []
    @State private var activeGoal: SetupGoal?
    @State private var handoff: FeedHandoff?
    @State private var favorites: [Favorite] = []
    @State private var favoritesFailure: FavoriteStore.Failure?
    @State private var confirmFavoritesReset = false
    @State private var pause: OpeningPause?
    @State private var pendingLink: URL?
    @State private var rules: [FocusRule] = []
    @State private var rulesError: String?
    @State private var grayscaleEnabled = UIAccessibility.isGrayscaleEnabled
    @State private var alertMessage: String?
    @ScaledMetric(relativeTo: .largeTitle) private var clockSize = 48.0

    private var visibleFavorites: [Favorite] { favorites.filter(\.isOnHome) }
    private var focusReady: Bool {
        authorization.authorizationStatus.canManageScreenTime && !focus.mode.needsSelection && focus.mode.hasSelection
    }

    var body: some View {
        Group {
            if progress < 2 {
                PhoneOnboarding { goals in
                    setupGoals = goals.map(\.rawValue).joined(separator: ",")
                    progress = 2
                }
            } else {
                navigation
            }
        }
        .tint(BWPalette.ink)
        .preferredColorScheme(darkMode ? .dark : .light)
        .alert("Black&White Phone", isPresented: Binding(
            get: { alertMessage != nil },
            set: { if !$0 { alertMessage = nil } }
        )) {
            Button("OK", role: .cancel) { alertMessage = nil }
        } message: {
            Text(alertMessage ?? "")
        }
        .onOpenURL { url in
            guard url.scheme == "blackwhitephone", ["favorite", "favorites", "focus", "detox"].contains(url.host ?? "") else { return }
            pendingLink = url
            handlePendingLink()
        }
        .onChange(of: scenePhase, initial: true) { _, phase in
            if #available(iOS 27.0, *) { ReelSession.shared.sceneChanged(phase) }
            if phase == .active {
                loadFavorites()
                handlePendingLink()
                syncState()
            } else {
                pause = nil
            }
        }
        .onChange(of: authorization.authorizationStatus) { old, new in
            if #available(iOS 27.0, *), old.canManageScreenTime && !new.canManageScreenTime {
                ReelSession.shared.reset()
            }
            prompts.sync()
            syncState(observedLoss: old.canManageScreenTime && !new.canManageScreenTime)
        }
        .onReceive(NotificationCenter.default.publisher(for: UIAccessibility.grayscaleStatusDidChangeNotification)) { _ in
            grayscaleEnabled = UIAccessibility.isGrayscaleEnabled
        }
        .task { await focus.restorePreviousAuthorization() }
        .task {
            for await update in StoreKit.Transaction.updates {
                if case .verified(let transaction) = update, SupportScreen.productIDs.contains(transaction.productID) {
                    await transaction.finish()
                }
            }
        }
    }

    private var navigation: some View {
        NavigationStack(path: $path) {
            home
                .navigationDestination(for: Route.self, destination: destination)
                .toolbar(.hidden, for: .navigationBar)
                .onAppear {
                    handlePendingLink()
                    showNextGoal()
                }
        }
        .allowsHitTesting(handoff == nil)
        .accessibilityHidden(handoff != nil)
        .overlay {
            if #available(iOS 27.0, *), let handoff {
                FeedHandoffView(handoff: handoff)
            }
        }
        .sheet(item: $pause) { opening in
            OpeningPauseScreen(pause: opening) {
                guard scenePhase == .active, pause?.id == opening.id,
                      ContinuousClock.now >= opening.deadline else { return }
                pause = nil
                guard favorites.contains(opening.favorite) else { return }
                launch(opening.favorite)
            }
        }
        .onChange(of: path) { old, new in
            if old.last == .detox { refreshRules(access: authorization.authorizationStatus) }
            if new.isEmpty { showNextGoal() }
        }
        .onReceive(NotificationCenter.default.publisher(for: .feedHandoffChanged)) { event in
            handoff = event.object as? FeedHandoff
            guard handoff != nil else { return }
            pause = nil
        }
    }

    @ViewBuilder
    private func destination(_ route: Route) -> some View {
        switch route {
        case .settings: settings
        case .reels:
            FeedSettingsScreen { path.append(.reelBlocker($0)) }
        case .reelBlocker(let target):
            if #available(iOS 27.0, *) {
                ReelBlockerScreen(app: target, isFavorite: visibleFavorites.contains { feed(for: $0) == target }) {
                    pin(target)
                }
            }
        case .search:
            FavoriteSearchScreen(favorites: favorites, open: requestLaunch) { path.append(.favorites) }
        case .favorites:
            if let favoritesFailure {
                BWPage(title: "Favorites") {
                    BWCopy("Couldn’t read your favorites. Your saved list hasn’t been changed.")
                    BWAction("Try again", primary: true, action: loadFavorites)
                    if favoritesFailure == .damaged {
                        BWAction("Reset favorites") { confirmFavoritesReset = true }
                    }
                }
                .confirmationDialog("Reset favorites?", isPresented: $confirmFavoritesReset, titleVisibility: .visible) {
                    Button("Reset favorites", role: .destructive) {
                        do {
                            try FavoriteStore.resetDamagedList()
                            loadFavorites()
                            WidgetCenter.shared.reloadTimelines(ofKind: FavoriteStore.widgetKind)
                        } catch {
                            alertMessage = "Couldn’t reset favorites. Try again after checking your storage."
                        }
                    }
                } message: {
                    Text("This removes the unreadable list and its opening pauses. Focus and Detox rules stay unchanged.")
                }
            } else {
                FavoritesEditorScreen(favorites: favorites, fromSetup: activeGoal == .home, save: saveFavorites)
            }
        case .homeSetup:
            BWPage(title: "Home screen", hideTitle: true) {
                BWRow("Favorites", detail: favoritesDescription) { path.append(.favorites) }
                BWRow("Focus switch") { path.append(.focusSwitch) }
                BWToggle("Dark mode", isOn: $darkMode)
                BWCopy("Swipe up on Home to search. Swipe down to open Settings.", size: 14)
                BWSection("Add the Favorites widget")
                BWCopy("1. Touch and hold an empty spot on your iPhone Home Screen.")
                BWCopy("2. Tap Edit, then Add Widget.")
                BWCopy("3. Find Black&White Phone and add Favorites.")
                BWCopy("Choose the large widget for more names. It shows as many as fit, in your order. Tap a name to open it through Black&White Phone.", size: 14)
                BWSection("Keep one page")
                BWCopy("While editing the Home Screen, tap the page dots and hide pages you don’t use. Keep Phone and Camera in the Dock for quick access.", size: 14)
                BWRow("Black & white iPhone", detail: "Wallpaper, icons and grayscale") { path.append(.monochrome) }
            }
        case .focusSwitch: FocusSwitchScreen(fromSetup: activeGoal == .focus)
        case .detox: FocusScreen()
        case .monochrome: MonochromeSetupScreen()
        case .permissions: PermissionsScreen { path.append(.detox) }
        case .support: SupportScreen()
        case .privacy: privacyScreen
        case .policy: PrivacyPolicyScreen()
        }
    }

    private var home: some View {
        GeometryReader { proxy in
            ZStack(alignment: .top) {
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        if visibleFavorites.isEmpty {
                            BWRow("Choose favorites", chevron: nil) { path.append(.favorites) }
                        } else {
                            ForEach(visibleFavorites) { favorite in
                                BWRow(favorite.name, chevron: nil) { requestLaunch(favorite) }
                                    .accessibilityHint(favorite.pauseSeconds > 0 ? "Starts an opening pause" : "Opens this favorite")
                            }
                        }
                    }
                    .padding(.horizontal, 24)
                    .frame(maxWidth: 600, minHeight: max(0, proxy.size.height - 2 * headerHeight))
                    .frame(maxWidth: .infinity)
                    .padding(.bottom, max(0, headerHeight - 48))
                }
                .padding(.top, headerHeight)
                .padding(.bottom, 48)
                .scrollBounceBehavior(.basedOnSize)
                TimelineView(.everyMinute) { time in
                    VStack(spacing: 4) {
                        Text(time.date, format: .dateTime.hour().minute())
                            .font(.system(size: clockSize))
                            .monospacedDigit()
                            .tracking(-1)
                            .minimumScaleFactor(0.55)
                            .lineLimit(1)
                        Text(time.date.formatted(.dateTime.weekday(.wide).day().month(.wide)))
                            .font(.system(size: dateSize))
                            .multilineTextAlignment(.center)
                            .foregroundStyle(BWPalette.muted)
                            .lineLimit(2)
                            .minimumScaleFactor(0.7)
                    }
                    .padding(.horizontal, 48)
                    .padding(.top, 24)
                    .padding(.bottom, 32)
                    .frame(maxWidth: .infinity)
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: {
                        headerHeight = min($0, max(70, proxy.size.height - 144))
                    }
                }
                VStack(spacing: 0) {
                    Spacer()
                    HStack {
                        Button { path.append(.search) } label: {
                            Image(systemName: "magnifyingglass").frame(width: 48, height: 48).contentShape(Rectangle())
                        }
                        .accessibilityLabel("Search")
                        Spacer()
                        Button { path.append(.settings) } label: {
                            Image(systemName: "gearshape").frame(width: 48, height: 48).contentShape(Rectangle())
                        }
                        .accessibilityLabel("Settings")
                    }
                    .padding(.horizontal, 16)
                    .foregroundStyle(BWPalette.muted)
                }
                if showHomeFocus {
                    Button {
                        guard focusReady else { path.append(.focusSwitch); return }
                        do { try focus.setEnabled(!focus.mode.enabled) }
                        catch { alertMessage = error.localizedDescription }
                    } label: {
                        BWSwitchCapsule(isOn: focus.mode.enabled, width: 44, height: 26)
                            .rotationEffect(.degrees(-90))
                            .frame(width: 48, height: 56)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel("Focus switch")
                    .accessibilityValue(focus.mode.enabled ? "On" : "Off")
                    .contextMenu { Button("Edit Focus switch") { path.append(.focusSwitch) } }
                    .position(x: focusRight ? proxy.size.width - 24 : 24,
                              y: 28 + max(0, proxy.size.height - 56) * focusHeight)
                }
            }
            .contentShape(Rectangle())
            .simultaneousGesture(DragGesture(minimumDistance: 36).onEnded { value in
                guard path.isEmpty, abs(value.translation.height) > abs(value.translation.width) * 1.5,
                      CGFloat(max(1, visibleFavorites.count)) * 52 < proxy.size.height - headerHeight * 2 else { return }
                if value.translation.height < -65 { path.append(.search) }
                if value.translation.height > 65 { path.append(.settings) }
            })
        }
        .foregroundStyle(BWPalette.ink)
        .background(BWPalette.paper.ignoresSafeArea())
    }

    private var settings: some View {
        BWPage(title: "Settings", hideTitle: true) {
            BWRow("Detox") { path.append(.detox) }
                .accessibilityHint(detoxDetail)
            BWRow("Home screen") { path.append(.homeSetup) }
            if #available(iOS 27.0, *) {
                HStack(spacing: 0) {
                    BWRow("Block infinite feeds", detail: prompts.configured || authorization.authorizationStatus.canManageScreenTime ? nil : "Screen Time access required", chevron: nil) { path.append(.reels) }
                    Button {
                        if prompts.configured { prompts.setEnabled(!prompts.enabled) }
                        else { path.append(.reels) }
                    } label: {
                        BWSwitchCapsule(isOn: prompts.enabled)
                            .padding(.horizontal, 8)
                            .frame(minHeight: 48)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel("Feed blocking switch")
                    .accessibilityValue(prompts.enabled ? "On" : "Off")
                }
            }
            BWRow("Black & white everything") { path.append(.monochrome) }
            BWRow("Permissions") { path.append(.permissions) }
            BWRow("Support this project") { path.append(.support) }
            BWRow("Privacy and help") { path.append(.privacy) }
            BWCopy("Version \(appVersion)", size: 12)
        }
    }

    private var favoritesDescription: String {
        if favoritesFailure != nil { return "Couldn’t read favorites" }
        let count = visibleFavorites.count
        return count == 0 ? "App names without icons" : "\(count) on Home Screen"
    }

    private var detoxDetail: String {
        if let rulesError { return rulesError }
        if rules.isEmpty { return "Daily limits, schedules and usage" }
        if !authorization.authorizationStatus.canManageScreenTime { return "Paused · Check Screen Time access" }
        if rules.contains(where: \.needsSelection) { return "Choose apps again" }
        let limits = rules.filter { $0.kind == .dailyLimit }.count
        let schedules = rules.filter { $0.kind == .schedule && $0.enabled }.count
        return [
            limits == 1 ? "1 limit" : "\(limits) limits",
            schedules == 1 ? "1 schedule on" : "\(schedules) schedules on",
        ].joined(separator: " · ")
    }

    private var appVersion: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
    }

    private var privacyScreen: some View {
        BWPage(title: "Privacy and help") {
            BWRow("Repeat setup") {
                activeGoal = nil
                setupGoals = ""
                progress = 0
                path = []
            }
            BWRow("Privacy policy") { path.append(.policy) }
            BWRow("Source code") { openSupportURL("https://github.com/TrueBlueInteractive/Black-White-Phone") }
            BWRow("Contact support") { openSupportURL("mailto:contact@trueblueinteractive.com") }
            LegacySignInCleanup()
            BWDivider()
            BWCopy("Favorites, Focus choices and rules stay on this iPhone. Screen Time reports run in a private extension. The app doesn’t receive your usage totals.")
            if #available(iOS 27.0, *) {
                BWCopy("Block infinite feeds asks for screen access each time. This iPhone checks the title, navigation and video controls. No screen content is saved or sent.")
            }
            BWCopy("Opening a favorite hands its link or shortcut name to iOS. The destination app or website may receive the link. Add-only Photos access lets you save a black wallpaper.")
            BWCopy("No account, subscription, ads or analytics. Optional tips go through Apple and unlock nothing.")
        }
    }

    private func showNextGoal() {
        guard path.isEmpty, progress >= 2 else { return }
        var goals = setupGoals.split(separator: ",").compactMap { SetupGoal(rawValue: String($0)) }
        activeGoal = goals.first
        guard !goals.isEmpty else { return }
        switch goals.removeFirst() {
        case .home: path = [.favorites]
        case .focus: path = [.focusSwitch]
        case .limits: path = [.detox]
        case .reels: path = [.reels]
        case .monochrome: path = [.monochrome]
        }
        setupGoals = goals.map(\.rawValue).joined(separator: ",")
    }

    private func handlePendingLink() {
        guard scenePhase == .active, progress >= 2, let url = pendingLink else { return }
        pendingLink = nil
        pause = nil
        switch url.host {
        case "focus": path = [.focusSwitch]
        case "detox": path = [.detox]
        case "favorites": path = [.favorites]
        case "favorite":
            guard let item = Favorite.resolve(url, in: favorites) else {
                alertMessage = "This favorite changed. Open Settings → Home screen → Favorites to check your saved list."
                WidgetCenter.shared.reloadTimelines(ofKind: FavoriteStore.widgetKind)
                return
            }
            requestLaunch(item)
        default: break
        }
    }

    private func requestLaunch(_ item: Favorite) {
        guard scenePhase == .active, favorites.contains(item) else { return }
        if item.pauseSeconds > 0 { pause = OpeningPause(favorite: item) }
        else { launch(item) }
    }

    private func launch(_ item: Favorite) {
        if #available(iOS 27.0, *), let app = feed(for: item),
           ReelSession.shared.startFromFavorite(app) { return }
        openURL(item.launchURL) { accepted in
            if !accepted { alertMessage = item.launchFailure }
        }
    }

    private func feed(for item: Favorite) -> FeedTarget? {
        guard let scheme = item.nativeFeedScheme else { return nil }
        return FeedTarget.allCases.first { $0.schemes.contains(scheme + "://") }
    }

    private func pin(_ app: FeedTarget) {
        guard favoritesFailure == nil else {
            alertMessage = "Open Settings → Home screen → Favorites to recover your list first."
            return
        }
        var updated = favorites
        if let index = updated.firstIndex(where: { feed(for: $0) == app }) {
            updated[index].isOnHome = true
        } else if let url = app.schemes.first,
                  let item = Favorite(name: app.rawValue, method: .link, destination: url) {
            updated.append(item)
        }
        if !saveFavorites(updated) { alertMessage = "Couldn’t save favorites. Try again." }
    }

    private func loadFavorites() {
        do {
            favorites = try FavoriteStore.load()
            favoritesFailure = nil
        } catch {
            favorites = []
            favoritesFailure = (error as? FavoriteStore.Failure) ?? .unavailable
        }
    }

    private func saveFavorites(_ updated: [Favorite]) -> Bool {
        do {
            try FavoriteStore.save(updated)
            favorites = updated
            WidgetCenter.shared.reloadTimelines(ofKind: FavoriteStore.widgetKind)
            return true
        } catch {
            return false
        }
    }

    private func syncState(observedLoss: Bool = false) {
        grayscaleEnabled = UIAccessibility.isGrayscaleEnabled
        #if !targetEnvironment(simulator)
        FeedAppLockStore.shared.refresh(access: authorization.authorizationStatus, observedLoss: observedLoss)
        do {
            try focus.refresh(access: authorization.authorizationStatus, observedLoss: observedLoss)
        } catch {
            alertMessage = error.localizedDescription
        }
        refreshRules(access: observedLoss ? .denied : authorization.authorizationStatus)
        #endif
    }

    private func refreshRules(access: AuthorizationStatus) {
        #if !targetEnvironment(simulator)
        Task { @MainActor in
            do {
                rules = try await FocusRuleStore.refresh(access: access)
                rulesError = nil
            } catch {
                rulesError = "Check your rules"
            }
        }
        #endif
    }

    private func openSupportURL(_ address: String) {
        guard let url = URL(string: address) else { return }
        openURL(url) { accepted in
            if !accepted { alertMessage = "Couldn’t open this link. Try again or email contact@trueblueinteractive.com." }
        }
    }
}
