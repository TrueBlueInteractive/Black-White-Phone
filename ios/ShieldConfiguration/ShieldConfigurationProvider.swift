/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import ManagedSettings
import ManagedSettingsUI
import UIKit

final class ShieldConfigurationProvider: ShieldConfigurationDataSource {
    override func configuration(shielding application: Application) -> ShieldConfiguration {
        makeConfiguration(
            title: application.localizedDisplayName ?? "App blocked",
            application: application.token,
            category: nil,
            webDomain: nil
        )
    }

    override func configuration(
        shielding application: Application,
        in category: ActivityCategory
    ) -> ShieldConfiguration {
        makeConfiguration(
            title: application.localizedDisplayName ?? category.localizedDisplayName ?? "App blocked",
            application: application.token,
            category: category,
            webDomain: nil
        )
    }

    override func configuration(shielding webDomain: WebDomain) -> ShieldConfiguration {
        makeConfiguration(
            title: webDomain.domain ?? "Site blocked",
            application: nil,
            category: nil,
            webDomain: webDomain.token
        )
    }

    override func configuration(
        shielding webDomain: WebDomain,
        in category: ActivityCategory
    ) -> ShieldConfiguration {
        makeConfiguration(
            title: webDomain.domain ?? category.localizedDisplayName ?? "Site blocked",
            application: nil,
            category: category,
            webDomain: webDomain.token
        )
    }

    private func makeConfiguration(
        title: String,
        application: ApplicationToken?,
        category: ActivityCategory?,
        webDomain: WebDomainToken?
    ) -> ShieldConfiguration {
        let manualFocus = isManualFocusShielding(
            application: application,
            category: category?.token,
            webDomain: webDomain
        )
        let details = manualFocus ? nil : FocusRuleStore.shieldDetails(
            application: application,
            category: category?.token,
            webDomain: webDomain
        )

        let appLock = ManagedSettingsStore(named: .init("bw.feed-app-lock")).shield.applications
        let locked = application.map { appLock?.contains($0) == true } ?? false
        let subtitle: String
        var secondary: ShieldConfiguration.Label?
        if locked {
            subtitle = "App lock is on. Unlock in Black&White Phone under Settings → Permissions."
        } else if manualFocus {
            subtitle = "Focus switch is on.\nManage in Black&White Phone."
        } else if let details {
            let reason = details.rule.kind == .dailyLimit ? "Daily limit reached." : "Blocked by your Focus schedule."
            let end = details.end.map { "\nBlocked until \($0.formatted(date: .abbreviated, time: .shortened))." } ?? ""
            subtitle = reason + end + "\nManage in Black&White Phone."
        } else if #available(iOS 27.0, *), category == nil, let application, isFeedGate(application) {
            let feed: String
            switch title.lowercased() {
            case "instagram": feed = "Reels"
            case "youtube": feed = "Shorts"
            case "snapchat": feed = "Spotlight"
            case "tiktok": feed = "the Home feed"
            default: feed = "video feeds"
            }
            if let reason = FeedShieldNotice.recent(for: application) {
                subtitle = reason.explanation(app: title, feed: feed) + "\n\nTap Continue to try again."
            } else {
                subtitle = "Block \(feed) while you use \(title).\nScreen sharing stays on this iPhone."
            }
            secondary = .init(text: "Continue", color: .white)
        } else {
            subtitle = "Blocked by Black&White Phone.\nManage in Black&White Phone."
        }

        // The system renders this screen outside the host app. A default
        // material can be light even when the app requests a black background.
        return ShieldConfiguration(
            backgroundBlurStyle: .systemChromeMaterialDark,
            backgroundColor: .black,
            icon: nil,
            title: .init(text: title, color: .white),
            subtitle: .init(text: subtitle, color: .white),
            primaryButtonLabel: .init(text: "Close", color: .black),
            primaryButtonBackgroundColor: .white,
            secondaryButtonLabel: secondary
        )
    }

    @available(iOS 27.0, *)
    private func isFeedGate(_ application: ApplicationToken) -> Bool {
        let gate = ManagedSettingsStore(named: .init("bw.feed-gate"))
        return gate.isActive && gate.shield.applications?.contains(application) == true
    }

    private func isManualFocusShielding(
        application: ApplicationToken?,
        category: ActivityCategoryToken?,
        webDomain: WebDomainToken?
    ) -> Bool {
        let shield = ManagedSettingsStore(named: .init("bw.manual-focus")).shield
        if let application, shield.applications?.contains(application) == true { return true }
        if let webDomain, shield.webDomains?.contains(webDomain) == true { return true }
        if let category {
            if case .specific(let blocked, _) = shield.applicationCategories, blocked.contains(category) { return true }
            if case .specific(let blocked, _) = shield.webDomainCategories, blocked.contains(category) { return true }
        }
        return false
    }
}
