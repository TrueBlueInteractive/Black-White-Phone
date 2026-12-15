/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import DeviceActivity
import ManagedSettings
import SwiftUI

struct UsageReports: View {
    @Environment(\.scenePhase) private var scenePhase
    @State private var window = UsageWindows()
    @ScaledMetric(relativeTo: .body) private var reportHeight = 320

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            BWCopy("Usage", size: 18)
            DeviceActivityReport(
                .weeklyUsage,
                filter: DeviceActivityFilter(segment: .daily(during: window.both), users: .all, devices: .init([.iPhone]))
            )
            .frame(minHeight: reportHeight)
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { window = UsageWindows() }
        }
    }
}

struct DailyAllowanceReport: View {
    let token: ApplicationToken
    let allowanceMinutes: Int
    @Environment(\.scenePhase) private var scenePhase
    @State private var now = Date()
    @ScaledMetric(relativeTo: .body) private var reportHeight = 104

    var body: some View {
        let start = Calendar.current.startOfDay(for: now)
        let end = Calendar.current.date(byAdding: .day, value: 1, to: start)!
        DeviceActivityReport(
            .dailyAllowance(allowanceMinutes),
            filter: DeviceActivityFilter(
                segment: .daily(during: DateInterval(start: start, end: end)),
                users: .all, devices: .init([.iPhone]), applications: [token]
            )
        )
        .frame(minHeight: reportHeight)
        .padding(8)
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { now = Date() }
        }
    }
}
