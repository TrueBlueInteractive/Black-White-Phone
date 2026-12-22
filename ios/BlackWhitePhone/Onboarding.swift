/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import FamilyControls
import SwiftUI

enum SetupGoal: String {
    // Retain monochrome so previously queued setup steps still resolve.
    case reels, focus, limits, home, monochrome

    static var choices: [Self] {
        if #available(iOS 27.0, *) { return [.reels, .focus, .limits, .home] }
        return [.focus, .limits, .home]
    }

    var title: String {
        switch self {
        case .reels: "Stop Reels and Shorts"
        case .focus: "Block distracting apps"
        case .limits: "Limit app time"
        case .home: "Black & white Home screen"
        case .monochrome: "Make my iPhone black and white"
        }
    }
}

struct SetupIllustration: View {
    let name: String
    var body: some View {
        Image(decorative: name)
            .resizable()
            .scaledToFit()
            .saturation(0)
            .frame(maxWidth: .infinity)
            .frame(height: 180)
            .accessibilityHidden(true)
    }
}

struct PhoneOnboarding: View {
    private enum Step { case intro, choices, estimate, measured, goals, access }
    @ObservedObject private var authorization = AuthorizationCenter.shared
    @Environment(\.verticalSizeClass) private var verticalSizeClass
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @State private var step: Step = .intro
    @State private var hours = 4
    @State private var usedEstimate = false
    @State private var goals: [SetupGoal] = []
    @State private var requesting = false
    @State private var message: String?
    @ScaledMetric(relativeTo: .title) private var titleSize = 26.0
    @ScaledMetric(relativeTo: .body) private var goalSize = 18.0
    let finish: ([SetupGoal]) -> Void

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                if step != .intro && step != .measured {
                    Button(action: back) {
                        Image(systemName: "arrow.backward")
                            .font(.system(size: 20))
                            .frame(width: 48, height: 48)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel("Back")
                }
                Spacer()
                Button { finish([]) } label: {
                    Text("Skip setup")
                        .font(.subheadline)
                        .foregroundStyle(BWPalette.muted)
                        .frame(minHeight: 48)
                        .contentShape(Rectangle())
                }
            }
            .padding(.leading, 12)
            .padding(.trailing, 32)
            GeometryReader { proxy in
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        content
                        if scrollActions { footer }
                    }
                    .padding(.vertical, 12)
                    .padding(.horizontal, 24)
                    .frame(maxWidth: 600)
                    .frame(maxWidth: .infinity, minHeight: proxy.size.height)
                }
                .id(step)
            }
            if !scrollActions {
                footer
                    .padding(.horizontal, 24)
                    .padding(.bottom, 12)
                    .frame(maxWidth: 600)
            }
        }
        .disabled(requesting)
        .foregroundStyle(BWPalette.ink)
        .tint(BWPalette.ink)
        .background(BWPalette.paper.ignoresSafeArea())
        .bwBackSwipe(perform: back)
        .onChange(of: authorization.authorizationStatus, initial: true) { _, status in
            #if !targetEnvironment(simulator)
            if status.canManageScreenTime {
                if step == .intro { step = .measured }
            } else if step == .measured {
                step = .choices
            }
            #endif
        }
    }

    private var scrollActions: Bool {
        verticalSizeClass == .compact || dynamicTypeSize.isAccessibilitySize
    }

    @ViewBuilder private var content: some View {
        switch step {
        case .intro, .choices:
            heading("How long are you on your phone each day?")
            if step == .intro {
                BWCopy("Uses your last seven days of Screen Time. Your usage stays on this iPhone.", size: 14)
            } else {
                if let message { BWCopy(message, size: 14) }
                ForEach([2, 4, 6, 8], id: \.self) { choice in
                    BWRow(choice == 8 ? "8 or more" : "\(choice) hours", chevron: nil) {
                        hours = choice
                        message = nil
                        step = .estimate
                    }
                }
            }
        case .estimate:
            YearSum(secondsPerDay: TimeInterval(hours * 3_600))
                .accessibilityIdentifier("setupYearSum")
        case .measured:
            WakingDaysReport()
        case .goals:
            heading("What do you want?")
            ForEach(SetupGoal.choices, id: \.self) { goal in
                let selected = goals.contains(goal)
                Button {
                    if selected { goals.removeAll { $0 == goal } }
                    else { goals.append(goal) }
                } label: {
                    HStack(spacing: 14) {
                        BWCheckbox(checked: selected)
                        Text(goal.title)
                            .font(.system(size: goalSize))
                            .multilineTextAlignment(.leading)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .padding(.horizontal, 8)
                    .padding(.vertical, 12)
                    .frame(minHeight: 48)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(goal.title)
                .accessibilityValue(selected ? "Checked" : "Unchecked")
                .accessibilityAddTraits(selected ? .isSelected : [])
                .sensoryFeedback(.selection, trigger: selected)
            }
        case .access:
            SetupIllustration(name: "onboarding_limits")
            heading("Time for other things")
            BWCopy("Stop distracting apps when your time is up.")
            BWCopy("Screen Time tracks how long you use the apps you choose and pauses them at your limit. Your usage stays on this iPhone.", size: 14)
            if let message { BWCopy(message, size: 14) }
        }
    }

    private var footer: some View {
        VStack(spacing: 0) {
            switch step {
            case .intro:
                #if targetEnvironment(simulator)
                BWAction("Guess instead", primary: true) { step = .choices }
                #else
                BWAction(requesting ? "Checking…" : "Show my real number", primary: true, action: requestAccess)
                BWAction("Guess instead") { step = .choices }
                #endif
            case .choices:
                // Reserve the action's height so the question stays centered.
                Color.clear.frame(height: 56).accessibilityHidden(true)
            case .estimate, .measured:
                BWAction("Continue", primary: true) {
                    usedEstimate = step == .estimate
                    step = .goals
                }
                if step == .measured {
                    // Only the report extension knows if a full week's data exists.
                    BWAction("Guess instead") { step = .choices }
                }
            case .goals:
                BWAction("Continue", primary: true, action: continueWithGoals)
                    .disabled(goals.isEmpty)
                    .opacity(goals.isEmpty ? 0 : 1)
                    .accessibilityHidden(goals.isEmpty)
            case .access:
                BWAction(requesting ? "Checking…" : "Allow Screen Time access", primary: true, action: requestAccess)
                BWAction("Not now", action: complete)
            }
        }
    }

    private func continueWithGoals() {
        guard !goals.isEmpty else { return }
        #if !targetEnvironment(simulator)
        if goals.contains(.limits), !authorization.authorizationStatus.canManageScreenTime {
            step = .access
            return
        }
        #endif
        complete()
    }

    private func complete() {
        // Like Android, keep the order of selection and finish in the limits editor.
        let ordered = goals.filter { $0 != .limits } + goals.filter { $0 == .limits }
        finish(ordered)
    }

    private func back() {
        guard !requesting else { return }
        message = nil
        switch step {
        case .intro, .measured: break
        case .choices:
            step = authorization.authorizationStatus.canManageScreenTime ? .measured : .intro
        case .estimate: step = .choices
        case .goals:
            if usedEstimate { step = .estimate }
            else { step = authorization.authorizationStatus.canManageScreenTime ? .measured : .choices }
        case .access: step = .goals
        }
    }

    private func heading(_ title: String) -> some View {
        Text(title)
            .font(.system(size: titleSize, weight: .medium))
            .tracking(-titleSize * 0.015)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(8)
            .accessibilityAddTraits(.isHeader)
    }

    private func requestAccess() {
        guard !requesting else { return }
        requesting = true
        message = nil
        let forLimits = step == .access
        Task { @MainActor in
            defer { requesting = false }
            do {
                try await authorization.requestAuthorization(for: .individual)
                if authorization.authorizationStatus.canManageScreenTime {
                    if forLimits { complete() }
                    else { step = .measured }
                    return
                }
            } catch {
                // Both a declined request and an unavailable report have a manual path.
            }
            if forLimits {
                message = "Access wasn’t granted. You can set it up later in Detox."
            } else {
                message = "Screen Time is unavailable. Choose your best estimate."
                step = .choices
            }
        }
    }
}
