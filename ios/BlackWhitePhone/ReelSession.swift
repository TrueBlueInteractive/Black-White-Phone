/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

#if os(Linux)
import Foundation
#else
import SwiftUI
import UIKit
#endif

extension Notification.Name {
    static let pausedFeed = Notification.Name("bw.pausedFeed")
    static let feedHandoffChanged = Notification.Name("bw.feedHandoffChanged")
}

struct FeedHandoff: Equatable {
    enum Step: Equatable { case guide, permission, approved, opening, failed(String) }
    let app: FeedTarget
    let step: Step
}

@available(iOS 27.0, *)
@MainActor
final class ReelSession: ObservableObject {
    static let shared = ReelSession()
    private enum Stage { case idle, explaining, asking, approved, opening, scanning }
    private var stage = Stage.idle
    private(set) var handoff: FeedHandoff? {
        didSet {
            guard handoff != oldValue else { return }
            NotificationCenter.default.post(name: .feedHandoffChanged, object: handoff)
        }
    }
    @Published private(set) var current: FeedTarget?
    @Published private(set) var status = [FeedTarget: String]()

    private let capture = BarCapture()
    private let prompts = ReelBreak.shared
    private var watch: BarWatch?
    private var timeout: Task<Void, Never>?
    private var lastFrame: ContinuousClock.Instant?
    private var unmatched: ContinuousClock.Instant?
    private var requestID = UUID()
    private var pendingLaunchGeneration: UUID?
    private var wentToBackground = false
    private var hasActivated = false

    private init() {
        let defaults = UserDefaults.standard
        // No saved image data is required. Preserve Screen Time selections
        // and the on/off choice, even when upgrading without any templates.
        for app in FeedTarget.allCases { defaults.removeObject(forKey: app.templateKey) }
        defaults.removeObject(forKey: "reelBlocker.icons.v1")
        defaults.removeObject(forKey: "bw.feedSharingExplained")
    }

    func reset() {
        stop()
        prompts.resetAccess()
        status.removeAll()
    }

    func sceneChanged(_ phase: ScenePhase) {
        switch phase {
        case .background:
            wentToBackground = true
            // A cold launch can initially report background. Only abandon a
            // handoff if the user left an already active foreground scene.
            if hasActivated && stage == .idle {
                prompts.discardRequest()
                pendingLaunchGeneration = nil
                handoff = nil
            }
            hasActivated = false
            if stage == .explaining || stage == .asking || stage == .approved {
                stop("Left before the app opened. Sharing stopped.")
            }
        case .active:
            hasActivated = true
            if wentToBackground && (stage == .scanning || stage == .opening) {
                stop("Stopped when you returned to Black&White Phone.")
            }
            wentToBackground = false
            guard stage == .idle else { return }
            prompts.rearm()
            checkForShieldRequest()
        default: break
        }
    }

    // A favorite can arrive from a widget before SwiftUI reports the active
    // scene. An enabled favorite must never fall through to a direct URL.
    func startFromFavorite(_ app: FeedTarget) -> Bool {
        #if targetEnvironment(simulator)
        if ProcessInfo.processInfo.environment["BW_BAR_TEST"] == "1" {
            stage = .explaining
            pendingLaunchGeneration = prompts.requestGeneration
            handoff = FeedHandoff(app: app, step: .guide)
            return true
        }
        #endif
        guard prompts.enabled(app) else { return false }
        if wentToBackground && (stage == .scanning || stage == .opening) {
            stop("Stopped when you returned to Black&White Phone.")
        }
        prepareLaunch(app)
        return true
    }

    // Only Continue on the shield writes a Screen Time request. A favorite
    // uses the same approval flow without writing to the shield store.
    private func checkForShieldRequest() {
        let id = requestID
        Task { @MainActor in
            for _ in 0..<4 {
                try? await Task.sleep(for: .milliseconds(150))
                guard self.requestID == id, self.stage == .idle,
                      UIApplication.shared.applicationState == .active else { return }
                guard let app = self.prompts.consumeRequest() else { continue }
                self.prepareLaunch(app)
                return
            }
        }
    }

    private func prepareLaunch(_ app: FeedTarget) {
        let generation = prompts.requestGeneration
        guard stage == .idle, pendingLaunchGeneration != generation else { return }
        pendingLaunchGeneration = generation
        let id = requestID
        Task { @MainActor in
            defer {
                if self.requestID == id && self.pendingLaunchGeneration == generation && self.stage == .idle {
                    self.pendingLaunchGeneration = nil
                    if self.handoff?.step == .permission { self.handoff = nil }
                }
            }
            // A widget can launch before the app has an active window.
            for _ in 0..<25 where UIApplication.shared.applicationState != .active {
                guard self.requestID == id, generation == self.prompts.requestGeneration else { return }
                try? await Task.sleep(for: .milliseconds(100))
            }
            guard self.requestID == id, generation == self.prompts.requestGeneration,
                  UIApplication.shared.applicationState == .active else { return }
            if !UserDefaults.standard.bool(forKey: "bw.skipFeedGuide") {
                self.stage = .explaining
                self.handoff = FeedHandoff(app: app, step: .guide)
                return
            }
            // In the opt-in shortcut, let the host finish dismissing any
            // opening pause or widget transition before presenting iOS.
            self.handoff = FeedHandoff(app: app, step: .permission)
            try? await Task.sleep(for: .milliseconds(450))
            // Screen Time access can still be resolving at cold launch.
            // A brief inactive transition is not the same as leaving.
            for _ in 0..<20 {
                guard self.requestID == id, generation == self.prompts.requestGeneration else { return }
                if !self.prompts.awaitingAccess && UIApplication.shared.applicationState == .active { break }
                try? await Task.sleep(for: .milliseconds(100))
            }
            guard self.requestID == id, generation == self.prompts.requestGeneration,
                  UIApplication.shared.applicationState == .active else { return }
            self.start(app)
        }
    }

    func acceptGuide() {
        guard stage == .explaining, let handoff, handoff.step == .guide else { return }
        guard pendingLaunchGeneration == prompts.requestGeneration, hasActiveWindow else {
            stop("App protection changed. Open the app again.")
            return
        }
        #if targetEnvironment(simulator)
        if ProcessInfo.processInfo.environment["BW_BAR_TEST"] == "1" {
            stage = .asking
            self.handoff = FeedHandoff(app: handoff.app, step: .permission)
            return
        }
        #endif
        if prompts.awaitingAccess {
            // Screen Time can still be restoring access during a cold launch.
            // Keep the accepted request cancellable and never start it twice.
            self.handoff = FeedHandoff(app: handoff.app, step: .permission)
            let id = requestID
            Task { @MainActor in
                for _ in 0..<20 where self.prompts.awaitingAccess {
                    guard self.requestID == id else { return }
                    try? await Task.sleep(for: .milliseconds(100))
                }
                guard self.requestID == id else { return }
                guard self.pendingLaunchGeneration == self.prompts.requestGeneration else {
                    self.stop("App protection changed. Open the app again.")
                    return
                }
                self.stage = .idle
                self.start(handoff.app)
            }
        } else {
            stage = .idle
            start(handoff.app)
        }
    }

    private var hasActiveWindow: Bool {
        UIApplication.shared.applicationState == .active &&
            UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.contains { scene in
                scene.activationState == .foregroundActive && scene.windows.contains { $0.isKeyWindow }
            }
    }

    func start(_ app: FeedTarget) {
        guard stage == .idle else { return }
        guard prompts.ready(app), prompts.canRequest(app) else {
            failLaunch(app, "Check the app selection and any active Screen Time limits.")
            return
        }
        guard hasActiveWindow else {
            failLaunch(app, "Return to Black&White Phone and try again.")
            return
        }
        pendingLaunchGeneration = nil
        requestID = UUID()
        let id = requestID
        let generation = prompts.requestGeneration
        current = app
        FeedShieldNotice.clear()
        stage = .asking
        handoff = FeedHandoff(app: app, step: .permission)
        status[app] = "Waiting for your approval…"
        setDeadline(seconds: 60, message: "Approval timed out.")
        capture.request(app: app, onReady: { [weak self] in
            self?.open(app, id: id, generation: generation)
        }, shouldScan: { [weak self] in
            guard let self else { return false }
            return self.requestID == id && self.stage == .scanning && self.prompts.enabled(app) && self.prompts.ready(app) &&
                UIApplication.shared.applicationState == .background
        }, onIdle: { [weak self] in
            guard self?.requestID == id, self?.stage == .scanning else { return }
            self?.lastFrame = .now
        }, onSample: { [weak self] sample in
            guard self?.requestID == id else { return }
            self?.receive(sample)
        }, onEnd: { [weak self] message in
            guard self?.requestID == id else { return }
            if self?.stage == .scanning {
                self?.finishVisit(.sharingEnded, detail: message)
            } else if self?.stage == .asking, let message {
                self?.failLaunch(app, message)
            } else {
                self?.stop(message ?? "Screen sharing cancelled.")
            }
        })
    }

    private func failLaunch(_ app: FeedTarget, _ message: String) {
        stop(message)
        status[app] = message
        handoff = FeedHandoff(app: app, step: .failed(message))
    }

    private func open(_ app: FeedTarget, id: UUID, generation: UUID) {
        guard requestID == id, stage == .asking else { return }
        stage = .approved
        handoff = FeedHandoff(app: app, step: .approved)
        status[app] = "Sharing is on. Tap outside the panel if it stays open."
        setDeadline(seconds: 30, message: "Sharing stopped because the app didn’t open.")
        Task { @MainActor in
            // Capture can start while Apple's panel is still frontmost.
            // Keep every shield in place until the app can actually open a URL.
            let blocked = "Check the app selection and any active Screen Time limits."
            while self.requestID == id && self.stage == .approved {
                guard generation == self.prompts.requestGeneration, self.prompts.ready(app) else {
                    self.stop("Protection changed. Sharing stopped.")
                    return
                }
                guard self.hasActiveWindow else {
                    try? await Task.sleep(for: .milliseconds(100))
                    continue
                }
                guard self.prompts.canRequest(app), self.prompts.admit(app) else {
                    self.failLaunch(app, blocked)
                    return
                }
                // Allow Screen Time to release only this token. An interruption
                // here must restore it and resume on the same approval.
                try? await Task.sleep(for: .milliseconds(350))
                guard self.requestID == id, self.stage == .approved else { return }
                if self.hasActiveWindow { break }
                self.prompts.rearm()
            }
            guard self.requestID == id, self.stage == .approved else { return }
            self.stage = .opening
            self.handoff = FeedHandoff(app: app, step: .opening)
            self.status[app] = "Opening \(app.rawValue)…"
            self.setDeadline(seconds: 7, message: "The app didn’t open. Try again.")
            for scheme in app.schemes {
                guard self.hasActiveWindow, generation == self.prompts.requestGeneration,
                      self.prompts.enabled(app), self.prompts.ready(app), self.prompts.canOpen(app) else {
                    self.failLaunch(app, blocked)
                    return
                }
                guard let url = URL(string: scheme) else { continue }
                let opened = await UIApplication.shared.open(url)
                guard self.requestID == id, self.stage == .opening else { return }
                if opened { self.beginWatching(app); return }
            }
            self.failLaunch(app, "Couldn’t open \(app.rawValue). Check that it’s installed.")
        }
    }

    private func beginWatching(_ app: FeedTarget) {
        current = app
        stage = .scanning
        handoff = nil
        watch = BarWatch(app: app)
        status[app] = "Checking for \(app.feed). Keep screen sharing on while using \(app.rawValue)."
        lastFrame = .now
        unmatched = nil
        setDeadline(seconds: 600, message: "Screen sharing stopped after ten minutes.")
    }

    private func receive(_ sample: BarSample?) {
        guard stage == .scanning, let app = current else { return }
        lastFrame = .now
        switch watch?.receive(sample) {
        case .lost:
            finishVisit(.lostControls)
        case .interrupt:
            // Restore the existing entry shield immediately. There is no
            // independent lock, countdown or background release task.
            finishVisit(.detected)
            #if !targetEnvironment(simulator)
            if prompts.isShielded(app) {
                NotificationCenter.default.post(name: .pausedFeed, object: nil)
            } else {
                status[app] = "Couldn’t block \(app.feed). Check Screen Time access."
            }
            #endif
        case .waiting:
            if unmatched == nil { unmatched = .now }
        case .watching, .none: unmatched = nil
        }
    }

    private func finishVisit(_ reason: FeedShieldNotice.Reason, detail: String? = nil) {
        guard stage == .scanning, let app = current else { return }
        let feed = app == .tiktok ? "the Home feed" : app.feed
        let summary = reason.explanation(app: app.rawValue, feed: feed)
        if let token = prompts.selection(app), prompts.enabled(app) {
            FeedShieldNotice.publish(reason, for: token)
        }
        stop([summary, detail].compactMap { $0 }.joined(separator: " "))
    }

    func stop(_ message: String = "Screen sharing stopped.") {
        handoff = nil
        pendingLaunchGeneration = nil
        requestID = UUID()
        stage = .idle
        timeout?.cancel()
        timeout = nil
        watch = nil
        lastFrame = nil
        unmatched = nil
        capture.stop()
        if let app = current { status[app] = message }
        current = nil
        prompts.rearm()
    }

    private func setDeadline(seconds: Int, message: String) {
        timeout?.cancel()
        let end = ContinuousClock.now.advanced(by: .seconds(seconds))
        timeout = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                do { try await Task.sleep(for: .milliseconds(500)) } catch { return }
                guard let self, !Task.isCancelled else { return }
                if ContinuousClock.now >= end {
                    if self.stage != .scanning, let app = self.current {
                        self.failLaunch(app, message)
                    } else {
                        self.finishVisit(.sessionLimit)
                    }
                    return
                }
                if let lost = self.unmatched, lost.duration(to: .now) >= .seconds(2) {
                    self.finishVisit(.lostControls)
                    return
                }
                if let last = self.lastFrame, last.duration(to: .now) >= .seconds(10) {
                    self.finishVisit(.stalled)
                    return
                }
            }
        }
    }

    #if targetEnvironment(simulator)
    func simulate(_ app: FeedTarget, samples: [BarSample?]) {
        beginWatching(app)
        for sample in samples { receive(sample) }
    }
    #endif
}
