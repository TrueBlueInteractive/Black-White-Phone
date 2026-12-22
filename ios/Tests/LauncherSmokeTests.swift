/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import XCTest

final class LauncherSmokeTests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    @MainActor
    func testReelBlockerSession() throws {
        guard #available(iOS 27.0, *) else { throw XCTSkip("ScreenCaptureKit requires iOS 27.") }
        let app = launchHome(barFixtures: true)
        openSettings(app)
        tap(row("Block infinite feeds", in: app), in: app)
        XCTAssertFalse(row("Filtered Instagram", in: app).exists)
        capture("feed-apps", app: app)
        let result = app.staticTexts["reelSessionStatus"]
        for name in ["Instagram", "YouTube", "Snapchat", "TikTok"] {
            tap(row(name, in: app), in: app)
            XCTAssertTrue(app.buttons["Simulate feed"].waitForExistence(timeout: 5))
            if name == "Instagram" { capture("reel-blocker", app: app) }
            tap(app.buttons["Simulate feed"], in: app)
            XCTAssertTrue(result.waitForExistence(timeout: 5))
            let feed = ["Instagram": "Reels", "YouTube": "Shorts", "Snapchat": "Spotlight", "TikTok": "the Home feed"][name]!
            XCTAssertEqual(result.label, "\(feed) detected. Screen sharing stopped.")
            if app.buttons["Add to favorites"].exists {
                tap(app.buttons["Add to favorites"], in: app)
            }
            XCTAssertTrue(app.staticTexts["In Favorites"].waitForExistence(timeout: 5))
            if name == "Instagram" { capture("reel-detected", app: app) }
            tap(app.buttons["Simulate exit"], in: app)
            XCTAssertTrue(result.label.contains("without detecting \(feed)"))
            if name == "YouTube" { capture("youtube-controls-lost", app: app) }
            app.buttons["Back"].tap()
        }
        app.terminate()
        app.launch()
        for name in ["Instagram", "YouTube", "Snapchat", "TikTok"] {
            XCTAssertTrue(row(name, in: app).waitForExistence(timeout: 8))
        }
        capture("native-favorites", app: app)
        tap(row("Instagram", in: app), in: app)
        let privacy = app.staticTexts["feedSharingPrivacy"]
        XCTAssertTrue(privacy.waitForExistence(timeout: 5))
        XCTAssertTrue(privacy.label.contains("No screen content is saved or sent."))
        XCTAssertTrue(app.staticTexts["Block Reels"].exists)
        XCTAssertTrue(app.buttons["OK"].isHittable)
        capture("screen-access", app: app)
        let details = app.staticTexts["feedSharingDetails"]
        XCTAssertFalse(details.exists)
        tap(row("How it works", in: app), in: app)
        XCTAssertTrue(details.waitForExistence(timeout: 5))
        capture("screen-access-details", app: app)
        tap(row("How it works", in: app), in: app)
        waitForDismissal(details)
        tap(app.buttons["OK"], in: app)
        XCTAssertTrue(app.staticTexts["Allow screen sharing"].waitForExistence(timeout: 5))
        tap(app.buttons["Cancel"], in: app)
        waitForDismissal(privacy)
        XCTAssertTrue(app.buttons["Settings"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["Back"].exists)
        openSettings(app)
        tap(row("Block infinite feeds", in: app), in: app)
        for name in ["Instagram", "YouTube", "Snapchat", "TikTok"] {
            tap(row(name, in: app), in: app)
            XCTAssertTrue(app.staticTexts["In Favorites"].waitForExistence(timeout: 5))
            XCTAssertFalse(app.buttons["Learn and enable"].exists)
            XCTAssertFalse(app.buttons["Forget icons"].exists)
            XCTAssertFalse(app.buttons["Position 2"].exists)
            app.buttons["Back"].tap()
        }
    }

    @MainActor
    func testEstimateAndSelectedGoals() {
        let app = launchHome()
        openSettings(app)
        tap(row("Privacy and help", in: app), in: app)
        tap(row("Repeat setup", in: app), in: app)
        XCTAssertTrue(app.buttons["Skip setup"].waitForExistence(timeout: 5))
        capture("onboarding", app: app)
        app.buttons["Guess instead"].tap()
        XCTAssertTrue(row("8 or more", in: app).waitForExistence(timeout: 5))
        capture("hours", app: app)
        tap(row("4 hours", in: app), in: app)
        let result = app.descendants(matching: .any)["setupYearSum"]
        XCTAssertTrue(result.waitForExistence(timeout: 5))
        XCTAssertTrue(result.label.contains("91 waking days"))
        capture("estimate", app: app)
        app.buttons["Continue"].tap()
        XCTAssertTrue(app.staticTexts["What do you want?"].waitForExistence(timeout: 5))
        tap(row("Limit app time", in: app), in: app)
        tap(row("Block distracting apps", in: app), in: app)
        capture("goals", app: app)
        app.buttons["Continue"].tap()
        XCTAssertTrue(app.staticTexts["A little quiet"].waitForExistence(timeout: 8))
        capture("focus-switch", app: app)
        app.buttons["Back"].tap()
        XCTAssertTrue(app.staticTexts["Daily limits"].waitForExistence(timeout: 5))
        app.buttons["Back"].tap()
        assertHomeRemainsVisible(app)
        openSettings(app)
        tap(row("Privacy and help", in: app), in: app)
        tap(row("Repeat setup", in: app), in: app)
        tap(app.buttons["Guess instead"], in: app)
        tap(row("2 hours", in: app), in: app)
        tap(app.buttons["Continue"], in: app)
        tap(row("Black & white Home screen", in: app), in: app)
        tap(app.buttons["Continue"], in: app)
        XCTAssertTrue(app.staticTexts["A simpler Home"].waitForExistence(timeout: 8))
        capture("setup-home", app: app)
        let save = app.buttons["Save favorites"]
        XCTAssertFalse(save.isEnabled)
        let search = app.textFields["Search apps"]
        tap(search, in: app)
        search.typeText("App Store\n")
        waitForDismissal(app.keyboards.firstMatch)
        tap(row("App Store", in: app), in: app)
        XCTAssertTrue(app.buttons["Edit App Store"].waitForExistence(timeout: 8))
        XCTAssertTrue(save.isEnabled)
        tap(save, in: app)
        assertHomeRemainsVisible(app)
        XCTAssertTrue(row("App Store", in: app).isHittable)
        capture("setup-complete", app: app)
    }

    @MainActor
    private func assertHomeRemainsVisible(_ app: XCUIApplication) {
        let settings = app.buttons["Settings"]
        XCTAssertTrue(settings.waitForExistence(timeout: 8))
        // Cover the former delayed invitation as well as an immediate presentation.
        let invitation = app.staticTexts.matching(NSPredicate(
            format: "label IN %@", ["Donate?", "Help others detox?", "Checking available options…"] as NSArray
        )).firstMatch
        XCTAssertFalse(invitation.waitForExistence(timeout: 2))
        XCTAssertTrue(settings.isHittable)
        XCTAssertFalse(row("Request a feature", in: app).exists)
    }

    @MainActor
    func testFavoritesPersistAndPauseCanBeCancelled() {
        let app = launchHome()
        let name = "Reading"
        openSettings(app)
        tap(row("Home screen", in: app), in: app)
        tap(row("Favorites", in: app), in: app)
        tap(row("Add custom favorite", in: app), in: app)
        let field = app.textFields["Name"]
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        field.typeText(String(name))
        let link = app.textFields["App link"]
        link.tap()
        link.typeText("https://example.com/\n")
        waitForDismissal(app.keyboards.firstMatch)
        tap(app.buttons["30s"], in: app)
        capture("favorite-editor", app: app)
        app.buttons["saveFavoriteDraft"].tap()
        XCTAssertTrue(app.buttons["Edit \(name)"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["Save favorites"].waitForExistence(timeout: 5))
        app.buttons["Save favorites"].tap()
        XCTAssertTrue(row("Favorites", in: app).waitForExistence(timeout: 5))
        app.terminate()
        app.launch()
        let saved = row(String(name), in: app)
        XCTAssertTrue(saved.waitForExistence(timeout: 10))
        capture("home-favorites", app: app)
        saved.tap()
        XCTAssertTrue(app.buttons["Open app"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["Open app"].isEnabled)
        capture("opening-pause", app: app)
        tap(app.buttons["Cancel opening"], in: app)
        XCTAssertTrue(app.buttons["Settings"].waitForExistence(timeout: 5))
        waitForDismissal(app.buttons["Open app"])
    }

    @MainActor
    func testSupportQuestions() {
        let app = launchHome()
        openSettings(app)
        tap(row("Support this project", in: app), in: app)
        // The simulator has no App Store products. Skip to the first available question.
        let share = row("Share on social media", in: app)
        XCTAssertTrue(share.waitForExistence(timeout: 5))
        XCTAssertFalse(row("Request a feature", in: app).exists)
        capture("support-share", app: app)
        tap(app.buttons["Not now"], in: app)
        XCTAssertTrue(row("Request a feature", in: app).waitForExistence(timeout: 5))
        XCTAssertFalse(share.exists)
        capture("support-feedback", app: app)
        app.buttons["Back"].tap()
        XCTAssertTrue(share.waitForExistence(timeout: 5))
        tap(app.buttons["Not now"], in: app)
        tap(app.buttons["Not now"], in: app)
        XCTAssertTrue(row("Support this project", in: app).waitForExistence(timeout: 5))
    }

    @MainActor
    func testSearchWaitsForExplicitAction() {
        let app = launchHome()
        app.buttons["Search"].tap()
        let field = app.textFields["Search"]
        XCTAssertTrue(field.waitForExistence(timeout: 5))
        field.tap()
        field.typeText("nothing matches this")
        XCTAssertTrue(row("Search web", in: app).waitForExistence(timeout: 5))
        app.buttons["Clear search"].tap()
        waitForDismissal(row("Search web", in: app))
        app.buttons["Back"].tap()
        XCTAssertTrue(app.buttons["Settings"].waitForExistence(timeout: 5))
    }

    @MainActor
    func testDetoxEditorsWithoutAccess() {
        let app = launchHome()
        openSettings(app)
        row("Detox", in: app).tap()
        XCTAssertTrue(app.staticTexts["Daily limits"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts["Schedules"].exists)
        capture("detox", app: app)
        row("Add daily limit", in: app).tap()
        XCTAssertTrue(app.staticTexts["Daily allowance"].waitForExistence(timeout: 5))
        tap(app.buttons["1h"], in: app)
        XCTAssertEqual(app.textFields["Minutes"].value as? String, "60")
        XCTAssertFalse(app.buttons["Save"].isEnabled)
        capture("daily-limit", app: app)
        app.buttons["Back"].tap()
        tap(row("Add schedule", in: app), in: app)
        XCTAssertTrue(app.staticTexts["Starts on"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.buttons["Save"].isEnabled)
        capture("schedule", app: app)
        app.buttons["Back"].tap()
        XCTAssertTrue(row("Add schedule", in: app).waitForExistence(timeout: 5))
    }

    @MainActor
    func testSettingsAndPrivacy() {
        let app = launchHome()
        capture("home", app: app)
        openSettings(app)
        capture("settings", app: app)
        XCTAssertFalse(row("More", in: app).exists)
        tap(row("Home screen", in: app), in: app)
        tap(row("Dark mode", in: app), in: app)
        app.buttons["Back"].tap()
        XCTAssertTrue(row("Home screen", in: app).waitForExistence(timeout: 5))
        capture("settings-light", app: app)
        tap(row("Home screen", in: app), in: app)
        tap(row("Dark mode", in: app), in: app)
        app.buttons["Back"].tap()
        tap(row("Black & white everything", in: app), in: app)
        XCTAssertTrue(app.staticTexts["1. Black wallpaper"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.buttons["Save black wallpaper to Photos"].exists)
        XCTAssertTrue(app.descendants(matching: .any)["grayscaleStatus"].exists)
        capture("monochrome", app: app)
        app.buttons["Back"].tap()
        tap(row("Permissions", in: app), in: app)
        XCTAssertTrue(row("Add to Photos", in: app).waitForExistence(timeout: 5))
        app.buttons["Back"].tap()
        tap(row("Privacy and help", in: app), in: app)
        XCTAssertTrue(row("Source code", in: app).waitForExistence(timeout: 5))
        tap(row("Privacy policy", in: app), in: app)
        XCTAssertTrue(app.staticTexts["Black&White Phone for iPhone"].waitForExistence(timeout: 5))
    }

    @MainActor
    private func launchHome(barFixtures: Bool = false) -> XCUIApplication {
        let app = XCUIApplication()
        if barFixtures { app.launchEnvironment["BW_BAR_TEST"] = "1" }
        app.launch()
        let entry = app.buttons.matching(NSPredicate(format: "label == %@ OR label == %@", "Skip setup", "Settings")).firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 15))
        if entry.label == "Skip setup" { entry.tap() }
        XCTAssertTrue(app.buttons["Settings"].waitForExistence(timeout: 10))
        return app
    }

    @MainActor
    private func openSettings(_ app: XCUIApplication) {
        app.buttons["Settings"].tap()
        XCTAssertTrue(row("Home screen", in: app).waitForExistence(timeout: 5))
    }

    @MainActor
    private func waitForDismissal(_ element: XCUIElement) {
        let gone = expectation(for: NSPredicate(format: "exists == false"), evaluatedWith: element)
        wait(for: [gone], timeout: 5)
    }

    @MainActor
    private func tap(_ element: XCUIElement, in app: XCUIApplication) {
        guard element.waitForExistence(timeout: 10) else {
            // Expo may drop attachments after a failed job. Preserve simulator context.
            XCTFail("Missing control. Simulator hierarchy: \(app.debugDescription.prefix(6500))")
            return
        }
        for _ in 0..<4 {
            if element.isHittable {
                element.tap()
                return
            }
            app.swipeUp()
        }
        XCTAssertTrue(element.isHittable)
        element.tap()
    }

    @MainActor
    private func row(_ name: String, in app: XCUIApplication) -> XCUIElement {
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", name)).firstMatch
    }

    @MainActor
    private func capture(_ name: String, app: XCUIApplication) {
        let attachment = XCTAttachment(screenshot: app.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
