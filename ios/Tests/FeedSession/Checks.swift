/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

@main @MainActor struct FeedSessionChecks {
  static func sleep(_ ms: Int) async { try? await Task.sleep(for: .milliseconds(ms)) }
  static func main() async {
    let auth = AuthorizationCenter.shared
    let ui = UIApplication.shared
    let gate = ManagedSettingsStore(named: .init("bw.feed-gate"))
    let temp = ManagedSettingsStore(named: .init("bw.reel-break"))
    let req = ManagedSettingsStore(named: .init("bw.feed-request"))
    let focus = ManagedSettingsStore(named: .init("bw.focus.2"))
    let handler = ShieldActionHandler()
    let a = ApplicationToken("IG")
    let b = ApplicationToken("YT")
    let both: Set<ApplicationToken> = [a, b]
    var total = 0
    var failed = 0
    func check(_ condition: Bool, _ what: String) {
      total += 1
      if !condition {
        failed += 1
        print("FAIL:", what)
      }
    }
    func tap(_ token: ApplicationToken, _ action: ShieldAction = .secondaryButtonPressed)
      -> ShieldActionResponse
    {
      var replies = [ShieldActionResponse]()
      handler.handle(action: action, for: token) { replies.append($0) }
      precondition(replies.count == 1)
      return replies.first!
    }
    struct Choices: Codable {
      var tokens: [FeedTarget: ApplicationToken]
      var armed: Set<FeedTarget>
      var paused: Bool
    }
    let paused = CommandLine.arguments.contains("--paused")
    let choices = Choices(
      tokens: [.instagram: a, .youtube: b], armed: [.instagram, .youtube], paused: paused)
    let defaults = UserDefaults.standard
    // Exercise the user-selected shortcut, then the default OK flow below.
    defaults.set(true, forKey: "bw.skipFeedGuide")
    let keys = FeedTarget.allCases.map(\.templateKey) + ["reelBlocker.icons.v1"]
    defaults.set(try! JSONEncoder().encode(choices), forKey: "bw.feed.choices")
    for key in keys { defaults.set(Data([0xFF]), forKey: key) }
    defaults.removeObject(forKey: FeedTarget.youtube.templateKey)
    if !paused { gate.shield.applications = both }
    if !paused { check(tap(a) == .openParentalControlsApp, "cold-start seal") }
    temp.shield.applications = [b]
    auth.authorizationStatus = .notDetermined
    let p = ReelBreak.shared
    let s = ReelSession.shared
    let c = BarCapture.latest!
    func scene(_ phase: ScenePhase) {
      ui.applicationState = phase
      s.sceneChanged(phase)
    }
    check(temp.shield.applications == nil, "upgrade clears the legacy timed shield")
    check(keys.allSatisfy { defaults.object(forKey: $0) == nil }, "upgrade deletes old icon data")
    check(
      p.armed(.instagram) && p.armed(.youtube) && p.enabled == !paused
        && p.selection(.instagram) == a && p.selection(.youtube) == b,
      "preserve selection, enabled apps and global pause with corrupt or absent icon data")
    if paused {
      check(!s.startFromFavorite(.instagram), "paused favorite uses normal launch")
      auth.authorizationStatus = .approved
      p.setEnabled(true)
      check(gate.shield.applications == both, "resume protects both apps without icon data")
      check(!s.startFromFavorite(.snapchat), "unconfigured favorite uses normal launch")
      auth.authorizationStatus = .notDetermined
      scene(.background)
      scene(.inactive)
      check(s.startFromFavorite(.instagram), "cold widget URL handled before activation")
      await sleep(180)
      check(c.requests == 0 && ui.urls.isEmpty, "no picker or launch while inactive")
      scene(.active)
      await sleep(650)
      check(c.requests == 0, "favorite waits for Screen Time authorization")
      auth.authorizationStatus = .approved
      p.sync()
      await sleep(220)
      check(
        c.requests == 1 && s.current == .instagram && gate.shield.applications == both,
        "cold widget requests approval and retains the shield")
      c.finish?(nil)
      check(s.current == nil && s.handoff == nil && ui.urls.isEmpty, "cancelled favorite leaves no overlay or URL")
      print("Paused feed checks:", total, "Failed:", failed)
      if failed > 0 { exit(1) }
      return
    }
    scene(.background)
    scene(.inactive)
    check(
      req.shield.applications == [a],
      "cold-start preserved through migration, initial background and inactive scene")
    scene(.active)
    await sleep(760)
    auth.authorizationStatus = .approved
    p.sync()
    await sleep(240)
    check(
      s.current == .instagram && !c.scan() && req.shield.applications == nil,
      "cold launch while permission loads")
    s.reset()
    auth.authorizationStatus = .denied
    check(!p.select(a, for: .instagram), "denied selection")
    auth.authorizationStatus = .approved
    check(p.select(a, for: .instagram), "selection")
    check(!p.select(a, for: .youtube), "duplicate selection")
    check(p.select(b, for: .youtube), "second selection")
    let beforeArming = c.requests
    s.start(.instagram)
    check(
      c.requests == beforeArming && s.current == nil && gate.shield.applications == nil,
      "selecting an app alone cannot start capture")
    p.arm(.instagram, true)
    p.arm(.youtube, true)
    // The host can count a protected day only after capture stops and the entry shield returns.
    var interruptions = 0
    let observer = NotificationCenter.default.addObserver(forName: .pausedFeed, object: nil, queue: nil) { _ in
      MainActor.assumeIsolated {
        interruptions += 1
        check(c.stopped && s.current == nil && c.app.map(p.isShielded) == true,
              "interrupt notification follows capture stop and shield restoration")
      }
    }
    defer { NotificationCenter.default.removeObserver(observer) }
    for app in FeedTarget.allCases {
      if app != .instagram && app != .youtube {
        check(p.select(ApplicationToken(app.rawValue), for: app), "select \(app.rawValue)")
        p.arm(app, true)
      }
      let token = p.selection(app)!
      let initial = gate.shield.applications!
      let count = interruptions
      s.start(app)
      check(c.app == app && !c.scan() && p.isShielded(app), "first capture waits for approval")
      c.ready()
      await sleep(420)
      check(!c.scan() && gate.shield.applications == initial.subtracting([token]),
            "only the requested app is admitted, no scan in foreground")
      scene(.background)
      check(c.scan(), "scan after approval and background")
      // The app may open directly onto its feed without ever showing another tab.
      c.sample(.simulated(app, isFeed: true))
      c.idle()
      check(c.scan() && interruptions == count, "one hit and an idle frame cannot block")
      c.sample(.simulated(app, isFeed: true))
      check(s.current == nil && c.stopped && !c.scan() && interruptions == count + 1,
            "two automatic hits interrupt \(app.rawValue) without training")
      check(
        gate.shield.applications == initial && temp.shield.applications == nil && p.canRequest(app),
        "only the entry gate remains and can immediately accept Continue")
      check(
        tap(token, .primaryButtonPressed) == .close && req.shield.applications == nil
          && p.isShielded(app), "Close leaves protection on without scheduling a launch")
      if app != .instagram && app != .youtube { p.clear(app) }
      scene(.active)
    }
    check(keys.allSatisfy { defaults.object(forKey: $0) == nil }, "capture never saves icons")
    check(gate.shield.applications == both, "both armed")

    // Scrolling can leave part of the navigation visible or briefly hide
    // every tab. These are valid frames, distinct from a missing sample.
    let obscured = BarSample(tabs: [], rail: [], titles: [])
    for app in [FeedTarget.instagram, .youtube] {
      let normal = BarSample.simulated(app, isFeed: false)
      let partial = BarSample(tabs: [normal.tabs[0], normal.tabs[3]], rail: [], titles: [])
      let other = both.subtracting([p.selection(app)!])
      let count = interruptions
      s.start(app)
      c.ready()
      await sleep(420)
      scene(.background)
      c.sample(normal)
      c.sample(normal)
      for _ in 0..<4 { c.sample(partial) }
      check(c.scan() && gate.shield.applications == other && interruptions == count,
            "\(app.rawValue) keeps scrolling with two familiar tabs")
      for _ in 0..<4 { c.sample(obscured) }
      check(c.scan() && gate.shield.applications == other && interruptions == count,
            "\(app.rawValue) tolerates briefly hidden controls")
      c.sample(normal)
      check(s.current == app && c.scan() && gate.shield.applications == other && interruptions == count,
            "\(app.rawValue) restores the full bar without a shield or interruption")
      let detected = BarSample.simulated(app, isFeed: true)
      c.sample(detected)
      check(c.scan() && interruptions == count, "first feed hit after scrolling waits for confirmation")
      c.sample(detected)
      check(c.stopped && s.current == nil && gate.shield.applications == both && interruptions == count + 1,
            "two confirmed hits after scrolling restore the \(app.rawValue) gate")
      check(FeedShieldNotice.recent(for: p.selection(app)!) == .detected
            && s.status[app]?.contains("\(app.feed) detected") == true,
            "a confirmed detection is reported to both the shield and app settings")
      check(FeedShieldNotice.recent(for: app == .instagram ? b : a) == nil,
            "the other app doesn't inherit the previous result")
      scene(.active)
    }

    let beforeIdle = interruptions
    s.start(.instagram)
    c.ready()
    await sleep(420)
    scene(.background)
    let ordinary = BarSample.simulated(.instagram, isFeed: false)
    c.sample(ordinary)
    c.sample(ordinary)
    c.sample(obscured)
    await sleep(1200)
    check(c.scan() && gate.shield.applications == [b], "one obscured frame allows recovery")
    c.idle()
    await sleep(1500)
    check(FeedShieldNotice.recent(for: a) == .lostControls &&
          s.status[.instagram]?.contains("without detecting Reels") == true,
          "unrecognized controls explicitly rule out a detected feed")
    check(c.stopped && !c.scan() && s.current == nil && gate.shield.applications == both
            && interruptions == beforeIdle, "idle heartbeat cannot extend the unmatched screen deadline")
    scene(.active)

    let beforeFavorite = c.requests
    let beforeOpen = ui.urls.count
    check(!s.startFromFavorite(.tiktok), "unselected target uses normal launch")
    check(s.startFromFavorite(.instagram), "warm favorite handled")
    check(s.startFromFavorite(.instagram), "duplicate favorite handled")
    check(tap(a) == .openParentalControlsApp, "shield handoff during favorite navigation")
    scene(.active)
    await sleep(700)
    check(
      c.requests == beforeFavorite + 1 && s.current == .instagram && req.shield.applications == nil
        && ui.urls.count == beforeOpen && gate.shield.applications == both,
      "concurrent favorite and shield requests show one picker and leave the gate in place")
    check(s.startFromFavorite(.youtube) && s.current == .instagram, "busy favorite cannot bypass approval")
    c.ready()
    await sleep(420)
    check(
      ui.urls.count == beforeOpen + 1 && ui.urls.last?.scheme == "instagram"
        && gate.shield.applications == [b],
      "only the approved favorite opens")
    scene(.background)
    scene(.inactive)
    check(s.startFromFavorite(.youtube), "widget returns during previous watch")
    scene(.active)
    await sleep(680)
    check(
      c.requests == beforeFavorite + 2 && s.current == .youtube && gate.shield.applications == both
        && ui.urls.count == beforeOpen + 1,
      "returning from a previous watch requires fresh approval")
    c.finish(nil)
    check(s.startFromFavorite(.instagram), "favorite queued before preference change")
    p.setEnabled(false)
    p.setEnabled(true)
    await sleep(600)
    check(s.current == nil && c.requests == beforeFavorite + 2, "stale favorite cancelled")
    check(s.startFromFavorite(.instagram), "favorite queued before leaving")
    scene(.background)
    scene(.active)
    await sleep(640)
    check(s.current == nil && c.requests == beforeFavorite + 2, "return never replays a favorite")
    check(
      tap(a, .primaryButtonPressed) == .close && req.shield.applications == nil, "primary closes")
    focus.shield.applications = [a]
    check(tap(a) == .close, "focus wins")
    check(s.startFromFavorite(.instagram), "Focus-blocked favorite handled without URL fallback")
    await sleep(600)
    check(
      s.current == nil && c.requests == beforeFavorite + 2 && ui.urls.count == beforeOpen + 1
        && gate.shield.applications == both && focus.shield.applications == [a],
      "favorite respects competing shields")
    focus.shield.applications = [b]
    check(
      tap(a) == .openParentalControlsApp && !req.isActive && req.shield.applications == [a],
      "secondary opens")
    scene(.active)
    await sleep(740)
    check(
      s.current == .instagram && !c.scan() && req.shield.applications == nil
        && gate.shield.applications == both, "picker and consumption")
    let oldReady = c.ready!
    let oldIdle = c.idle!
    let oldSample = c.sample!
    let oldEnd = c.finish!
    c.finish(nil)
    check(s.current == nil && s.handoff == nil && c.stopped && gate.shield.applications == both,
          "cancel returns directly to the prior screen and keeps the gate")
    check(tap(a) == .openParentalControlsApp, "retry shield")
    scene(.active)
    await sleep(240)
    check(s.startFromFavorite(.instagram), "favorite handled during pending shield navigation")
    await sleep(490)
    oldReady()
    oldIdle()
    oldEnd("stale")
    let feed = BarSample.simulated(.instagram, isFeed: true)
    oldSample(feed)
    check(
      s.current == .instagram && !c.stopped && gate.shield.applications == both,
      "old callbacks ignored")
    c.ready()
    await sleep(60)
    check(
      gate.shield.applications == [b] && focus.shield.applications == [b],
      "only selected token removed on approval")
    await sleep(360)
    scene(.background)
    check(c.scan(), "start scanning")
    let beforeExit = interruptions
    c.sample(.simulated(.instagram, isFeed: false))
    c.sample(nil)
    c.idle()
    c.sample(nil)
    check(c.scan(), "two misses after a recognized bar allow recovery")
    c.sample(nil)
    check(
      c.stopped && !c.scan() && s.current == nil && gate.shield.applications == both
        && interruptions == beforeExit, "third miss restores gate without counting a detection")
    scene(.active)
    s.start(.instagram)
    c.ready()
    await sleep(410)
    scene(.background)
    for _ in 0..<6 { c.sample(nil) }
    check(c.scan(), "startup allows six missing bars before recognition")
    c.sample(nil)
    check(c.stopped && s.current == nil && gate.shield.applications == both
            && interruptions == beforeExit, "seventh initial miss restores gate without an interrupt")
    scene(.active)
    s.start(.instagram)
    c.ready()
    await sleep(410)
    scene(.background)
    c.sample(feed)
    c.sample(nil)
    c.sample(feed)
    check(c.scan() && interruptions == beforeExit, "a miss breaks consecutive hits")
    c.sample(feed)
    c.sample(feed)
    c.idle()
    check(
      s.current == nil && gate.shield.applications == both && temp.shield.applications == nil
        && interruptions == beforeExit + 1, "interrupt once and ignore late callbacks")
    let beforeRetry = c.requests
    check(tap(a) == .openParentalControlsApp && req.shield.applications == [a],
          "Continue immediately after detection requires no cooldown or Close")
    scene(.active)
    await sleep(740)
    check(s.current == .instagram && !c.scan() && c.requests == beforeRetry + 1
            && req.shield.applications == nil && gate.shield.applications == both,
          "Continue opens a fresh picker without reusing earlier consent")
    let retryReady = c.ready!
    scene(.background)
    retryReady()
    check(s.current == nil && gate.shield.applications == both, "exit while asking")
    scene(.active)
    s.start(.instagram)
    c.ready()
    await sleep(400)
    scene(.background)
    scene(.active)
    check(
      s.current == nil && c.stopped && gate.shield.applications == both,
      "return to app while scanning")
    ui.canOpen = false
    s.start(.instagram)
    c.ready()
    await sleep(420)
    check(s.current == nil && gate.shield.applications == both, "open error")
    ui.canOpen = true
    focus.shield.applications = nil
    s.start(.instagram)
    c.ready()
    await sleep(420)
    scene(.background)
    check(tap(b) == .openParentalControlsApp, "request second app from live session")
    scene(.active)
    await sleep(740)
    check(
      s.current == .youtube && !c.scan() && gate.shield.applications == both,
      "handoff stops prior watch and requests new approval")
    c.ready()
    await sleep(90)
    check(gate.shield.applications == [a], "removed second only")
    s.stop()
    await sleep(360)
    check(
      s.current == nil && c.stopped && gate.shield.applications == both,
      "cancel during approval-to-launch delay")
    req.shield.applications = both
    check(p.consumeRequest() == nil && req.shield.applications == nil, "reject multi-token request")
    req.shield.applications = [ApplicationToken("unselected")]
    check(
      p.consumeRequest() == nil && req.shield.applications == nil, "reject unknown token request")
    s.start(.instagram)
    focus.shield.applications = [a]
    c.ready()
    await sleep(420)
    check(
      s.current == nil && gate.shield.applications == both && focus.shield.applications == [a],
      "focus after picker must veto grant")
    s.stop()
    focus.shield.applications = [b]
    s.start(.instagram)
    c.ready()
    await sleep(420)
    scene(.background)
    auth.authorizationStatus = .denied
    check(!c.scan(), "denied while scanning")
    auth.authorizationStatus = .approved
    scene(.active)
    check(temp.shield.applications == nil && gate.shield.applications == both,
          "return with access restored protects each app with the gate alone")
    check(tap(a) == .openParentalControlsApp, "cold-start request")
    auth.authorizationStatus = .notDetermined
    scene(.active)
    await sleep(680)
    auth.authorizationStatus = .approved
    p.sync()
    await sleep(200)
    check(s.current == .instagram, "cold-start permission pending 680ms, should show picker")
    s.stop()
    func delayed(_ scenario: String, _ action: () -> Void) async {
      check(tap(a) == .openParentalControlsApp, "tap before " + scenario)
      scene(.active)
      await sleep(240)
      check(req.shield.applications == nil, "consumed " + scenario)
      action()
      await sleep(480)
      check(s.current == nil, scenario)
      s.stop()
    }
    await delayed("toggle off then on after consumption") {
      p.setEnabled(false)
      p.setEnabled(true)
    }
    await delayed("disarm then rearm after consumption") {
      p.arm(.instagram, false)
      p.arm(.instagram, true)
    }
    await delayed("replace selection after consumption") {
      _ = p.select(ApplicationToken("IG-v2"), for: .instagram)
      p.arm(.instagram, true)
    }
    _ = p.select(a, for: .instagram)
    p.arm(.instagram, true)
    await delayed("reselect the same token after clearing") {
      p.clear(.instagram)
      _ = p.select(a, for: .instagram)
      p.arm(.instagram, true)
    }
    await delayed("competing Focus during delayed request") { focus.shield.applications = both }
    focus.shield.applications = [b]
    check(tap(a) == .openParentalControlsApp, "pending request before reassignment")
    _ = p.select(ApplicationToken("IG-v2"), for: .instagram)
    p.arm(.instagram, true)
    _ = p.select(a, for: .instagram)
    p.arm(.instagram, true)
    check(p.consumeRequest() == nil, "stale selection before consumption")
    check(tap(a) == .openParentalControlsApp, "tap before transient inactive")
    scene(.active)
    await sleep(250)
    scene(.inactive)
    await sleep(430)
    scene(.active)
    await sleep(240)
    check(s.current == .instagram && !c.scan(), "inactive then active preserves request")
    p.arm(.instagram, false)
    p.arm(.instagram, true)
    c.ready()
    await sleep(410)
    check(
      s.current == nil && gate.shield.applications == both, "changes after picker prevent grant")
    s.start(.instagram)
    c.ready()
    await sleep(90)
    focus.shield.applications = both
    await sleep(330)
    check(
      s.current == nil && gate.shield.applications == both, "focus after admission before opening")
    focus.shield.applications = [b]
    check(tap(a) == .openParentalControlsApp, "initial tap")
    p.setEnabled(false)
    p.setEnabled(true)
    check(p.consumeRequest() == nil, "pause/resume invalidates unconsumed request")
    check(tap(a) == .openParentalControlsApp, "next tap")
    focus.shield.applications = both
    check(p.consumeRequest() == nil, "competing Focus started during handoff")
    focus.shield.applications = [b]
    check(tap(a) == .openParentalControlsApp, "new tap")
    scene(.active)
    await sleep(230)
    scene(.background)
    await sleep(70)
    scene(.active)
    await sleep(420)
    check(s.current == nil, "leaving after request consumption invalidates pending delayed launch")
    s.stop()
    check(tap(a) == .openParentalControlsApp, "next tap")
    scene(.active)
    await sleep(30)
    scene(.background)
    await sleep(220)
    scene(.active)
    await sleep(740)
    check(s.current == nil, "exit before consumption invalidates pending request")
    s.stop()

    // Both apps are available for the guide and stream termination cases.
    focus.shield.applications = nil
    let beforeGuide = c.requests
    let beforeGuideURLs = ui.urls.count
    defaults.removeObject(forKey: "bw.skipFeedGuide")
    check(s.startFromFavorite(.instagram), "first direct launch starts the explanation")
    await sleep(2750)
    check(s.handoff == FeedHandoff(app: .instagram, step: .guide) && c.requests == beforeGuide
      && ui.urls.count == beforeGuideURLs && gate.shield.applications == both,
      "guide remains beyond the old delay and keeps all gates armed until OK")
    s.stop()
    s.acceptGuide()
    check(s.handoff == nil && c.requests == beforeGuide && ui.urls.count == beforeGuideURLs,
      "cancelled guide ignores a late OK")
    check(s.startFromFavorite(.youtube), "guide opens from a favorite")
    await sleep(150)
    p.arm(.youtube, false)
    p.arm(.youtube, true)
    s.acceptGuide()
    check(s.handoff == nil && c.requests == beforeGuide, "changed selection invalidates the guide")
    check(tap(a) == .openParentalControlsApp, "shield opens the guide")
    scene(.active)
    await sleep(800)
    check(s.handoff?.step == .guide && c.requests == beforeGuide, "Continue waits for OK")
    s.acceptGuide()
    s.acceptGuide()
    check(s.current == .instagram && c.requests == beforeGuide + 1,
          "OK presents exactly one picker")
    c.finish(nil)
    check(s.handoff == nil && !defaults.bool(forKey: "bw.skipFeedGuide"),
          "cancelling the picker never opts out of the guide")
    check(s.startFromFavorite(.youtube), "YouTube uses the same guide")
    await sleep(150)
    s.acceptGuide()
    check(s.current == .youtube && c.requests == beforeGuide + 2, "OK requests sharing for YouTube")
    c.ready()
    await sleep(420)
    scene(.background)
    check(c.scan() && gate.shield.applications == [a], "YouTube session started before sharing ended")
    check(FeedShieldNotice.recent(for: b) == nil, "new visit clears the old reason")
    c.finish("Screen sharing ended.")
    check(FeedShieldNotice.recent(for: b) == .sharingEnded && s.current == nil &&
          s.status[.youtube]?.contains("without detecting Shorts") == true,
          "stream termination is distinct from detection")
    check(FeedShieldNotice.recent(for: b, now: Date().addingTimeInterval(46)) == nil,
          "shield message expires")
    scene(.active)
    check(s.startFromFavorite(.youtube), "guide opens again next time by default")
    await sleep(150)
    scene(.background)
    scene(.active)
    s.acceptGuide()
    check(s.handoff == nil && c.requests == beforeGuide + 2, "leaving the guide cancels it")
    auth.authorizationStatus = .notDetermined
    check(s.startFromFavorite(.youtube), "guide can open before Screen Time finishes loading")
    await sleep(120)
    s.acceptGuide()
    s.acceptGuide()
    await sleep(180)
    check(c.requests == beforeGuide + 2 && s.current == nil, "OK waits for Screen Time")
    auth.authorizationStatus = .approved
    p.sync()
    await sleep(180)
    check(s.current == .youtube && c.requests == beforeGuide + 3 && gate.shield.applications == both,
          "restoring access continues the same accepted guide once")
    c.finish(nil)

    // The system can deliver capture approval several seconds before its
    // sharing sheet gives the app back the foreground.
    let beforeSheet = c.requests
    let beforeSheetURLs = ui.urls.count
    s.start(.instagram)
    scene(.inactive)
    let approved = c.ready!
    approved()
    await sleep(2900)
    check(!defaults.bool(forKey: "bw.skipFeedGuide"), "approval never skips the guide automatically")
    check(
      s.handoff?.step == .approved && s.current == .instagram && !c.stopped && !c.scan()
        && ui.urls.count == beforeSheetURLs && gate.shield.applications == both,
      "approved handoff waits for foreground beyond the old 2.5 second cutoff")
    scene(.active)
    approved()
    scene(.active)
    await sleep(650)
    check(
      c.requests == beforeSheet + 1 && ui.urls.count == beforeSheetURLs + 1
        && ui.urls.last?.scheme == "instagram" && gate.shield.applications == [b]
        && s.handoff == nil && !c.scan(),
      "duplicate activation and approval produce one picker and one URL")
    scene(.background)
    check(c.scan() && s.current == .instagram, "delayed approval reaches the protected app")
    scene(.active)
    check(s.handoff == nil && c.stopped && gate.shield.applications == both,
          "return after delayed approval restores both gates")

    // A second interruption can span the end of the gate removal delay.
    s.start(.instagram)
    c.ready()
    await sleep(100)
    check(gate.shield.applications == [b], "second interruption starts after admission")
    scene(.inactive)
    await sleep(430)
    check(ui.urls.count == beforeSheetURLs + 1 && !c.stopped && !c.scan() && gate.shield.applications == both,
          "inactive app cannot launch the URL during gate removal")
    scene(.active)
    scene(.active)
    await sleep(650)
    scene(.background)
    check(
      s.handoff == nil && c.scan() && c.requests == beforeSheet + 2
        && ui.urls.count == beforeSheetURLs + 2 && ui.urls.last?.scheme == "instagram"
        && gate.shield.applications == [b],
      "interrupted admission resumes once without another picker")
    scene(.active)

    func abandonApproval(_ scenario: String, _ abandon: () -> Void) async {
      let requests = c.requests
      let urls = ui.urls.count
      s.start(.instagram)
      scene(.inactive)
      let lateApproval = c.ready!
      lateApproval()
      await sleep(100)
      check(s.handoff?.step == .approved, "awaiting foreground before " + scenario)
      abandon()
      scene(.active)
      lateApproval()
      await sleep(650)
      check(
        s.handoff == nil && s.current == nil && c.stopped && !c.scan()
          && c.requests == requests + 1 && ui.urls.count == urls
          && gate.shield.applications == both,
        "no replay after " + scenario)
    }
    await abandonApproval("background before foreground") { scene(.background) }
    await abandonApproval("sharing cancelled before foreground") { c.finish(nil) }
    await abandonApproval("protection changed before foreground") {
      p.arm(.instagram, false)
      p.arm(.instagram, true)
    }

    check(tap(a) == .openParentalControlsApp, "denied access during handoff")
    auth.authorizationStatus = .denied
    s.reset()
    auth.authorizationStatus = .approved
    _ = p.select(a, for: .instagram)
    p.arm(.instagram, true)
    check(p.consumeRequest() == nil, "reset invalidates unconsumed requests")
    s.reset()
    print("Feed prompt and exit checks:", total, "Failed:", failed)
    if failed > 0 { exit(1) }
  }
}
