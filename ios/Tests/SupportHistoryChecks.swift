/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

@main
struct SupportHistoryChecks {
    static func main() {
        let suite = "SupportHistoryChecks.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }

        let reminders: [String: Any] = [
            "setupSupportPending": true, "bw.feedSupport": true, "support.invitationSeen": true,
            "support.start": 100, "support.days": [101, 102, 103], "support.lastPrompt": 104,
            "support.completed.0": true, "support.completed.1": false, "support.completed.2": true
        ]
        for (key, value) in reminders { defaults.set(value, forKey: key) }
        defaults.set(2, forKey: "onboardingProgress")
        defaults.set("home,focus", forKey: "setupGoals")
        defaults.set(true, forKey: "bw.darkMode")

        for _ in 0..<2 {
            SupportHistory.removeLegacyReminders(from: defaults)
            for key in reminders.keys { precondition(defaults.object(forKey: key) == nil) }
            precondition(defaults.integer(forKey: "onboardingProgress") == 2)
            precondition(defaults.string(forKey: "setupGoals") == "home,focus")
            precondition(defaults.bool(forKey: "bw.darkMode"))
        }
        print("Support reminder cleanup checks passed")
    }
}
