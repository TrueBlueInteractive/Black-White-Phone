/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

#if os(Linux)
import Foundation
#else
import ManagedSettings
#endif

final class ShieldActionHandler: ShieldActionDelegate {
    override func handle(
        action: ShieldAction,
        for application: ApplicationToken,
        completionHandler: @escaping (ShieldActionResponse) -> Void
    ) {
        // Close is always primary. Only the feed gate has a secondary button.
        guard #available(iOS 27.0, *), action == .secondaryButtonPressed else {
            completionHandler(.close)
            return
        }

        let gateName = ManagedSettingsStore.Name("bw.feed-gate")
        let requestName = ManagedSettingsStore.Name("bw.feed-request")
        let gate = ManagedSettingsStore(named: gateName)
        guard gate.isActive, gate.shield.applications?.contains(application) == true else {
            completionHandler(.close)
            return
        }

        // Focus or another lock may have started since the shield appeared.
        // Check the actual shields without needing access to the rules file.
        for name in ManagedSettingsStore.stores where name != gateName && name != requestName {
            let store = ManagedSettingsStore(named: name)
            if store.isActive, store.shield.applications?.contains(application) == true {
                completionHandler(.close)
                return
            }
        }

        // openParentalControlsApp has no payload. The host consumes the token
        // on activation. An inactive store never imposes a second lock.
        let request = ManagedSettingsStore(named: requestName)
        request.isActive = false
        guard !request.isActive else {
            completionHandler(.close)
            return
        }
        request.shield.applications = [application]
        completionHandler(.openParentalControlsApp)
    }

    override func handle(
        action: ShieldAction,
        for webDomain: WebDomainToken,
        completionHandler: @escaping (ShieldActionResponse) -> Void
    ) {
        completionHandler(.close)
    }

    override func handle(
        action: ShieldAction,
        for category: ActivityCategoryToken,
        completionHandler: @escaping (ShieldActionResponse) -> Void
    ) {
        completionHandler(.close)
    }
}
