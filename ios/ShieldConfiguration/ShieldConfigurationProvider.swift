/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import ManagedSettings
import ManagedSettingsUI
import UIKit

final class ShieldConfigurationProvider: ShieldConfigurationDataSource {
    override func configuration(shielding application: Application) -> ShieldConfiguration {
        let details = application.token.flatMap { FocusRuleStore.shieldDetails(for: $0) }
        let manualFocus = application.token.map {
            ManagedSettingsStore(named: .init("bw.manual-focus")).shield.applications?.contains($0) == true
        } ?? false
        // The Reels app lock: point to the Reels-free view in this app instead.
        let feedLockOnly = !manualFocus && details == nil && application.token.map {
            ManagedSettingsStore(named: .init("bw.feed-lock")).shield.applications?.contains($0) == true
        } ?? false
        let reason: String
        if manualFocus {
            reason = "Focus is enabled."
        } else {
            switch details?.rule.kind {
            case .dailyLimit:
                reason = "Daily limit reached."
            case .schedule:
                reason = "A focus schedule is active."
            case nil:
                reason = feedLockOnly
                    ? "Open it in Black&White Phone, without Reels and Shorts."
                    : "Access is restricted by a focus rule."
            }
        }

        let end = manualFocus ? "" : details?.end.map { "\nScheduled until \($0.formatted(date: .abbreviated, time: .shortened))." } ?? ""
        return ShieldConfiguration(
            backgroundColor: .systemBackground,
            title: .init(text: application.localizedDisplayName ?? "App blocked", color: .label),
            subtitle: .init(text: reason + end + (feedLockOnly ? "" : "\nManage rules in Black&White Phone."),
                            color: .secondaryLabel),
            primaryButtonLabel: .init(text: "Close app", color: .systemBackground),
            primaryButtonBackgroundColor: .label
        )
    }
}
