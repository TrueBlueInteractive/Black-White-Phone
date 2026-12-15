/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import DeviceActivity
import FamilyControls
import SwiftUI
import UIKit
import WidgetKit

// What the person came for. The first one picked decides the first thing the app does and which rows
// lead the main list. The others wait on a list that shows when the person is back on the main screen.
enum OnboardingGoal: String, CaseIterable {
    case reels, blockApps, limits, home

    var title: String {
        switch self {
        case .reels: "Stop Reels and Shorts"
        case .blockApps: "Block distracting apps"
        case .limits: "Limit app time"
        case .home: "Black & white Home Screen"
        }
    }

    var action: String {
        switch self {
        case .reels: "Stop Reels and Shorts"
        case .blockApps: "Block my apps now"
        case .limits: "Set a daily limit"
        case .home: "Choose my favorites"
        }
    }
}

// First launch: how long, what for, and what it adds up to. The time is Screen Time's own figure once
// the person allows it, and their guess when they do not. The last button starts the first goal.
struct PhoneOnboarding: View {
    /// The saved progress value that means onboarding is over.
    static let done = 2

    private enum Step { case usage, goal, result }

    @Environment(\.colorScheme) private var scheme
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @ScaledMetric(relativeTo: .largeTitle) private var reportHeight = 220.0
    @State private var step = Step.usage
    @State private var guessing = false
    @State private var hours = 4
    @State private var goals: [OnboardingGoal] = []
    private let finish: ([OnboardingGoal], Bool) -> Void

    /// `finish` gets the chosen goals in the order picked, and whether to start on the first one now.
    init(finish: @escaping ([OnboardingGoal], Bool) -> Void) {
        self.finish = finish
    }

    /// With Screen Time allowed there is nothing to ask, so the goals are the first page.
    private var measured: Bool { authorization.authorizationStatus == .approved }
    private var asking: Bool { step == .usage && !measured && !guessing }
    private var canGoBack: Bool {
        switch step {
        case .usage: guessing
        case .goal: !measured
        case .result: true
        }
    }

    var body: some View {
        let palette = BWPalette(scheme: scheme)
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                if canGoBack {
                    Button(action: back) {
                        Image(systemName: "arrow.backward")
                            .font(.system(size: 20, weight: .regular))
                            .frame(width: 48, height: 48)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel("Back")
                }
                Spacer()
            }
            .frame(height: 48)
            .padding(.horizontal, 12)
            CenteredScroll {
                switch step {
                case .usage:
                    if !measured {
                        OnboardingHeading(title: "How long are you on your phone each day?")
                        if asking {
                            BWCopy("Reads Screen Time. It stays on this iPhone.", size: 14)
                        } else {
                            ForEach([2, 4, 6, 8], id: \.self) { choice in
                                BWRow(choice == 8 ? "8 or more" : "\(choice) hours") {
                                    hours = choice
                                    step = .goal
                                }
                            }
                        }
                    }
                case .goal:
                    OnboardingHeading(title: "What do you want?")
                    ForEach(OnboardingGoal.allCases, id: \.self) { choice in
                        FavoriteSelectionRow(choice.title, selected: goals.contains(choice),
                                             states: ("Not picked", "Picked"), hints: ("Pick", "Unpick")) {
                            if let index = goals.firstIndex(of: choice) {
                                goals.remove(at: index)
                            } else {
                                goals.append(choice)
                            }
                        }
                    }
                case .result:
                    if measured {
                        // Only the report extension may read Screen Time, so it draws the number.
                        DeviceActivityReport(.yearSum, filter: DeviceActivityFilter(
                            segment: .daily(during: UsageWindows().recent), users: .all, devices: .init([.iPhone])))
                            .frame(minHeight: reportHeight)
                    } else {
                        YearSum(secondsPerDay: TimeInterval(hours) * 3600)
                    }
                }
            }
            VStack(spacing: 0) {
                if asking {
                    BWAction("Show my real number", primary: true, action: allowScreenTime)
                    BWAction("Guess instead") { guessing = true }
                } else if step == .goal {
                    // Continue keeps its place and shows once a goal is ticked, so nothing has to explain a disabled button.
                    BWAction("Continue", primary: true) { step = .result }
                        .opacity(goals.isEmpty ? 0 : 1)
                        .disabled(goals.isEmpty)
                } else if step == .result, let first = goals.first {
                    BWAction(first.action, primary: true) { finish(goals, true) }
                    BWAction("Not now") { finish(goals, false) }
                }
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 12)
            .frame(maxWidth: 600)
            .frame(maxWidth: .infinity)
        }
        .foregroundStyle(palette.ink)
        .tint(palette.ink)
        .background(palette.paper.ignoresSafeArea())
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Setup screen")
        .onChange(of: measured, initial: true) { _, allowed in
            if allowed && step == .usage { step = .goal }
        }
    }

    private func back() {
        switch step {
        case .usage: guessing = false
        case .goal: step = .usage
        case .result: step = .goal
        }
    }

    private func allowScreenTime() {
        Task {
            // Declining falls back to a guess.
            try? await AuthorizationCenter.shared.requestAuthorization(for: .individual)
            if AuthorizationCenter.shared.authorizationStatus != .approved { guessing = true }
        }
    }
}

// The goals left from first launch, shown when the person is back on the main screen. Picking one starts it.
struct GoalList: View {
    @Environment(\.colorScheme) private var scheme
    let goals: [OnboardingGoal]
    let start: (OnboardingGoal) -> Void
    let skip: () -> Void

    var body: some View {
        let palette = BWPalette(scheme: scheme)
        VStack(spacing: 0) {
            CenteredScroll {
                OnboardingHeading(title: "Next on your list")
                ForEach(goals, id: \.self) { goal in
                    BWRow(goal.title) { start(goal) }
                }
            }
            BWAction("Not now", action: skip)
                .padding(.horizontal, 24)
                .padding(.bottom, 12)
                .frame(maxWidth: 600)
                .frame(maxWidth: .infinity)
        }
        .foregroundStyle(palette.ink)
        .tint(palette.ink)
        .background(palette.paper.ignoresSafeArea())
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Setup screen")
    }
}

// A scrolling page body that centers short content in the space it has, the way the widget centers favorites.
private struct CenteredScroll<Content: View>: View {
    private let content: Content

    init(@ViewBuilder content: () -> Content) {
        self.content = content()
    }

    var body: some View {
        GeometryReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 0) { content }
                    .padding(.horizontal, 24)
                    .padding(.vertical, 12)
                    .frame(maxWidth: 600, alignment: .leading)
                    .frame(maxWidth: .infinity, minHeight: proxy.size.height)
            }
        }
    }
}

// Apps can't change the Home Screen, wallpaper or color filters, so these pages show the iPhone steps
// as a checklist. Steps are grouped by where they happen, so each place is visited once.
enum SetupStep: Int {
    // The raw values are saved. Add new steps at the end.
    case favorites, widget, pages, dock, largeIcons, wallpaper, newApps, grayscale, quickSwitch, darkMode

    static let storageKey = "setupSteps"
    private static let confirmedKey = "setupStepsConfirmed"
    var bit: Int { 1 << rawValue }

    /// Ticks a step the first time iOS confirms it. After that the person's own tick or untick wins,
    /// because WidgetKit also counts Today View widgets and can report stale results.
    static func confirm(_ step: SetupStep, in done: inout Int) {
        let confirmed = UserDefaults.standard.integer(forKey: confirmedKey)
        guard (confirmed & step.bit) == 0 else { return }
        UserDefaults.standard.set(confirmed | step.bit, forKey: confirmedKey)
        done |= step.bit
    }

    /// The steps that make the Home Screen. The gray ones are optional.
    static var core: [SetupStep] {
        // The large icon size, which hides the widget's name, arrived in iOS 18.
        if #available(iOS 18, *) { return [.favorites, .widget, .pages, .dock, .largeIcons, .wallpaper, .newApps] }
        return [.favorites, .widget, .pages, .dock, .wallpaper, .newApps]
    }

    static func progress(_ done: Int) -> String {
        let count = core.filter { (done & $0.bit) != 0 }.count
        return count == core.count ? "All done" : "\(count) of \(core.count) done"
    }
}

struct HomeScreenSetup: View {
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage(SetupStep.storageKey) private var done = 0
    let hasFavorites: Bool
    let chooseFavorites: () -> Void

    var body: some View {
        BWPage(title: "Set up Home Screen") {
            BWCopy("Your iPhone keeps its own Home Screen. These steps turn it into a calm, text-only one.")
            BWCopy(SetupStep.progress(done), size: 14)

            GuideSection("In this app")
            SetupCheck(.favorites, "Choose your favorites",
                       "Pick the apps you want close by and put them in order. Leave out Phone and Camera: they stay in the Dock.")
            BWAction("Choose favorites", primary: true, action: chooseFavorites)

            GuideSection("On your Home Screen")
            BWCopy("Hold an empty area until the apps jiggle. Do these while they jiggle, then tap \(Labels.done).", size: 14)
            SetupCheck(.widget, "Add the widget on its own page",
                       "Swipe to your last page. \(Labels.addWidget), search for Black&White Phone, swipe to the largest Favorites widget and tap Add Widget. Drag the widget to the right edge of the screen until a new, empty page opens, then let go.")
            SetupCheck(.pages, "Hide your other pages",
                       "Tap the page dots above the Dock. Untick every page except the widget’s, then tap \(Labels.done). Their apps stay in App Library.")
            SetupCheck(.dock, "Keep Phone and Camera in the Dock",
                       "Tap – on each Dock icon you don’t need, then Remove from Home Screen. Phone and Camera have no app link, so they open faster from the Dock than from the widget. If Camera isn’t there, drag it in from App Library.")
            if #available(iOS 18, *) {
                SetupCheck(.largeIcons, "Hide the widget’s name",
                           "Tap \(Labels.edit) → Customize and choose the large icon size. The name under the widget disappears, and so do app names.")
            }

            GuideSection("In Settings")
            SetupCheck(.wallpaper, "Use a black wallpaper",
                       "Open Settings → Wallpaper → Add New Wallpaper → Color. Choose black, swipe to the Solid style, then tap Add and Set as Wallpaper Pair.")
            SetupCheck(.newApps, "Keep new apps off the Home Screen",
                       "Open Settings → Home Screen & App Library and set Newly Downloaded Apps to App Library Only.")

            GuideSection("Optional: make everything gray")
            BWCopy("Your Home Screen is already black and white. These steps make apps gray too.", size: 14)
            GraySteps()

            GuideSection("Finding other apps")
            BWCopy("Swipe down on the Home Screen to search, or swipe left past your last page for App Library.", size: 14)
        }
        .task(id: scenePhase) { await notice() }
        .onChange(of: hasFavorites) { _, _ in Task { await notice() } }
    }

    private func notice() async {
        if hasFavorites { SetupStep.confirm(.favorites, in: &done) }
        let placed: Bool = await withCheckedContinuation { continuation in
            WidgetCenter.shared.getCurrentConfigurations { result in
                let widgets = (try? result.get()) ?? []
                continuation.resume(returning: widgets.contains { $0.kind == FavoriteStore.widgetKind })
            }
        }
        if placed { SetupStep.confirm(.widget, in: &done) }
    }
}

// Some buttons changed between iOS versions, so the steps name the ones on this iPhone.
private enum Labels {
    static var edit: String {
        if #available(iOS 27, *) { return "the brush at the top left" }
        return "Edit"
    }

    static var done: String {
        if #available(iOS 27, *) { return "✓" }
        return "Done"
    }

    static var addWidget: String {
        if #available(iOS 18, *) { return "Tap \(edit) → Add Widget" }
        return "Tap + at the top left"
    }

    static var appearance: String {
        if #available(iOS 27, *) { return "Appearance" }
        return "Display & Brightness"
    }
}

struct BlackAndWhiteSetup: View {
    var body: some View {
        BWPage(title: "Black & white everything") {
            BWCopy("iPhone can show everything in gray. Apps can’t switch this for you, so set it once in Settings.")
            GraySteps()
        }
    }
}

// Shown on both setup pages, which share their ticks.
private struct GraySteps: View {
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage(SetupStep.storageKey) private var done = 0

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            SetupCheck(.grayscale, "Turn on grayscale",
                       "Open Settings → Accessibility → Display & Text Size → Color Filters. Turn on Color Filters and choose Grayscale.")
            SetupCheck(.quickSwitch, "Switch it with a triple-click",
                       "Open Settings → Accessibility → Accessibility Shortcut and choose Color Filters. Triple-click the side button (the Home button on iPhone SE) to switch grayscale on or off.")
            SetupCheck(.darkMode, "Use Dark mode",
                       "Open Settings → \(Labels.appearance) and choose Dark so apps match the black Home Screen.")
        }
        .onChange(of: scenePhase, initial: true) { _, _ in noticeGrayscale() }
        .onReceive(NotificationCenter.default.publisher(for: UIAccessibility.grayscaleStatusDidChangeNotification)) { _ in
            noticeGrayscale()
        }
    }

    private func noticeGrayscale() {
        if UIAccessibility.isGrayscaleEnabled { SetupStep.confirm(.grayscale, in: &done) }
    }
}

private struct SetupCheck: View {
    @AppStorage(SetupStep.storageKey) private var done = 0
    @ScaledMetric(relativeTo: .body) private var titleSize = 17.0
    @ScaledMetric(relativeTo: .body) private var markSize = 22.0
    private let step: SetupStep
    private let title: String
    private let text: String

    init(_ step: SetupStep, _ title: String, _ text: String) {
        self.step = step
        self.title = title
        self.text = text
    }

    var body: some View {
        let isDone = (done & step.bit) != 0
        VStack(alignment: .leading, spacing: 0) {
            Button { done ^= step.bit } label: {
                HStack(spacing: 12) {
                    Image(systemName: isDone ? "checkmark.circle.fill" : "circle")
                        .font(.system(size: markSize))
                        .accessibilityHidden(true)
                    Text(title)
                        .font(.system(size: titleSize, weight: .medium))
                        .fixedSize(horizontal: false, vertical: true)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(8)
                .frame(minHeight: 48)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityValue(isDone ? "Done" : "Not done")
            .accessibilityHint(isDone ? "Marks this step as not done" : "Marks this step as done")
            BWCopy(text, size: 14)
        }
        .padding(.top, 8)
    }
}

struct GuideSection: View {
    let title: String

    init(_ title: String) {
        self.title = title
    }

    var body: some View {
        BWCopy(title, size: 18)
            .padding(.top, 16)
            .accessibilityAddTraits(.isHeader)
    }
}

private struct OnboardingHeading: View {
    @ScaledMetric(relativeTo: .title) private var size = 26.0
    let title: String

    var body: some View {
        Text(title)
            .font(.system(size: size, weight: .medium))
            .tracking(-size * 0.015)
            .fixedSize(horizontal: false, vertical: true)
            .padding(8)
            .accessibilityAddTraits(.isHeader)
    }
}
