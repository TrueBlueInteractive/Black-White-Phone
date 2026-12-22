/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Combine
import DeviceActivity
import FamilyControls
import ManagedSettings
import SwiftUI
import UIKit

// The current-user initializer without devices filters to this iPhone. The extension
// receives the activity data, while the app only knows what the person picked.
private struct ScreenTimeReport: View {
    let context: DeviceActivityReport.Context
    let period: KeyPath<UsageWindows, DateInterval>
    var selection = FamilyActivitySelection()
    @Environment(\.scenePhase) private var scenePhase
    @State private var refreshed = Date()

    var body: some View {
        let dates = UsageWindows(now: refreshed)[keyPath: period]
        DeviceActivityReport(
            context,
            filter: DeviceActivityFilter(
                segment: .daily(during: dates),
                applications: selection.applicationTokens,
                categories: selection.categoryTokens,
                webDomains: selection.webDomainTokens
            )
        )
        .id(refreshed)
        .background(alignment: .leading) {
            Text("Reading Screen Time…")
                .font(.subheadline)
                .foregroundStyle(BWPalette.muted)
                .padding(8)
                .accessibilityHidden(true)
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { refreshed = Date() }
        }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.significantTimeChangeNotification)) { _ in
            refreshed = Date()
        }
    }
}

struct UsageReports: View {
    let limitSelection: (FamilyActivitySelection) -> Void
    @State private var selection = FamilyActivitySelection()
    @State private var picking = false
    @State private var revision = UUID()
    @ScaledMetric(relativeTo: .body) private var reportHeight = 282.0

    private var count: Int {
        selection.applicationTokens.count + selection.categoryTokens.count + selection.webDomainTokens.count
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 0) {
                Button { picking = true } label: {
                    HStack(spacing: 8) {
                        if count == 0 {
                            Text("All usage")
                        } else {
                            ActivityTitle(selection: selection, fallback: "\(count) selected")
                        }
                        Image(systemName: "chevron.down")
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(BWPalette.muted)
                    }
                    .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                    .padding(.horizontal, 8)
                    .contentShape(Rectangle())
                }
                .accessibilityHint("Filter usage by app, category or website")
                .familyActivityPicker(isPresented: $picking, selection: $selection)
                if count > 0 {
                    Button { selection = FamilyActivitySelection() } label: {
                        Image(systemName: "xmark")
                            .frame(width: 48, height: 48)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel("Show all usage")
                }
                Button { revision = UUID() } label: {
                    Image(systemName: "arrow.clockwise")
                        .frame(width: 48, height: 48)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel("Refresh usage")
            }
            .font(.headline)
            .buttonStyle(.plain)
            ScreenTimeReport(context: .weeklyUsage, period: \.includingToday, selection: selection)
                .frame(minHeight: reportHeight)
                .id(revision)
            if count > 0 {
                BWRow("Limit this selection", chevron: "plus") {
                    limitSelection(selection)
                }
            }
        }
        .onChange(of: selection) { _, _ in revision = UUID() }
    }
}

struct WakingDaysReport: View {
    @ScaledMetric(relativeTo: .body) private var reportHeight = 205.0

    var body: some View {
        ScreenTimeReport(context: .yearSum, period: \.recent)
            .frame(minHeight: reportHeight)
    }
}

struct DailyAllowanceReport: View {
    let selection: FamilyActivitySelection
    let allowanceMinutes: Int
    @ScaledMetric(relativeTo: .body) private var reportHeight = 88.0

    var body: some View {
        let preset = FocusRule.allowances.contains(allowanceMinutes)
        ScreenTimeReport(
            context: preset ? .dailyAllowance(allowanceMinutes) : .dailyUsage,
            period: \.today,
            selection: selection
        )
        .frame(minHeight: reportHeight)
        .padding(.horizontal, 8)
    }
}

// Let iOS render the name without exposing identifiers to the app.
struct ActivityTitle: View {
    let selection: FamilyActivitySelection
    let fallback: String

    @ViewBuilder
    var body: some View {
        let apps = selection.applicationTokens
        let categories = selection.categoryTokens
        let sites = selection.webDomainTokens
        if apps.count == 1, categories.isEmpty, sites.isEmpty, let token = apps.first {
            Label(token).labelStyle(.titleOnly)
        } else if categories.count == 1, apps.isEmpty, sites.isEmpty, let token = categories.first {
            Label(token).labelStyle(.titleOnly)
        } else if sites.count == 1, apps.isEmpty, categories.isEmpty, let token = sites.first {
            Label(token).labelStyle(.titleOnly)
        } else {
            Text(fallback)
        }
    }
}
