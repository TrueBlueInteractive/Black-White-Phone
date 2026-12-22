/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

enum SupportHistory {
    // Older builds stored reminder eligibility and activity days. The manual
    // Settings page needs none of these. StoreKit owns transaction history.
    static func removeLegacyReminders(from defaults: UserDefaults) {
        let keys = [
            "setupSupportPending", "bw.feedSupport", "support.invitationSeen",
            "support.start", "support.days", "support.lastPrompt",
            "support.completed.0", "support.completed.1", "support.completed.2"
        ]
        for key in keys where defaults.object(forKey: key) != nil {
            defaults.removeObject(forKey: key)
        }
    }
}
