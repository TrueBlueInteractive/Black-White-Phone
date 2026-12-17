/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import XCTest

final class LauncherSmokeTests: XCTestCase {
    override func setUpWithError() throws {
        continueAfterFailure = false
    }

    @MainActor
    func testFirstLaunchStartsTheChosenGoal() {
        let app = XCUIApplication()
        app.launch()

        XCTAssertTrue(app.staticTexts["How long are you on your phone each day?"].waitForExistence(timeout: 10))
        capture("first-launch", app: app)
        // The simulator has not allowed Screen Time, so the time is a guess.
        app.buttons["Guess instead"].tap()
        row("4 hours", in: app).tap()
        // The answer follows its question, then the goals.
        XCTAssertTrue(app.buttons["Continue"].waitForExistence(timeout: 5))
        capture("usage-result", app: app)
        app.buttons["Continue"].tap()
        XCTAssertTrue(app.staticTexts["What do you want?"].waitForExistence(timeout: 5))
        let start = app.buttons["Continue"]
        XCTAssertFalse(start.exists && start.isEnabled)
        row("Black & white Home Screen", in: app).tap()
        row("Limit app time", in: app).tap()
        XCTAssertFalse(app.buttons["Not now"].exists)
        capture("goals", app: app)
        start.tap()
        XCTAssertTrue(app.buttons["Done"].waitForExistence(timeout: 5))
        app.buttons["Back"].tap()
        XCTAssertTrue(app.staticTexts["Set up Home Screen"].waitForExistence(timeout: 5))
        XCTAssertTrue(app.buttons["Choose favorites"].exists)
        capture("home-screen-setup", app: app)
        app.buttons["Back"].tap()
        // The second goal opens as soon as the first one is left.
        XCTAssertTrue(app.otherElements["Detox"].waitForExistence(timeout: 5))
        capture("next-goal", app: app)
        app.buttons["Back"].tap()
        XCTAssertTrue(app.staticTexts["Black&White Phone"].waitForExistence(timeout: 5))
    }

    @MainActor
    func testFavoritesChangesWaitForDone() {
        let app = XCUIApplication()
        app.launchArguments = ["-onboardingProgress", "2"]
        app.launch()
        let favoritesRow = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Favorites'")).firstMatch
        XCTAssertTrue(favoritesRow.waitForExistence(timeout: 10))
        capture("main", app: app)
        favoritesRow.tap()

        XCTAssertTrue(app.buttons["Apple Maps"].waitForExistence(timeout: 5))
        app.buttons["Apple Maps"].tap()
        XCTAssertTrue(app.staticTexts["On Home · 1"].waitForExistence(timeout: 5))
        app.buttons["Back"].tap()
        favoritesRow.tap()
        XCTAssertTrue(app.staticTexts["On Home · 0"].waitForExistence(timeout: 5))

        app.buttons["Apple Maps"].tap()
        app.buttons["Done"].tap()
        let saved = app.buttons.matching(NSPredicate(format: "label CONTAINS '1 on Home Screen'")).firstMatch
        if !saved.waitForExistence(timeout: 5) {
            let alert = app.alerts.firstMatch
            XCTFail("Done did not save favorites. Alert: \(alert.exists ? alert.debugDescription : "none")")
        }
    }

    // A row's label can carry its detail line after the name.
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
