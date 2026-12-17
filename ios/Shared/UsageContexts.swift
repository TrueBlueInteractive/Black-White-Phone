/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import DeviceActivity
import SwiftUI

extension DeviceActivityReport.Context {
    static let weeklyUsage = Self("weekly-usage")
    static let yearSum = Self("year-sum")

    static func dailyAllowance(_ minutes: Int) -> Self {
        Self("daily-allowance-\(minutes)")
    }
}

func formattedDuration(_ seconds: TimeInterval) -> String {
    let formatter = DateComponentsFormatter()
    formatter.allowedUnits = [.hour, .minute]
    formatter.unitsStyle = .abbreviated
    return formatter.string(from: seconds) ?? "Unavailable"
}

// What this much time a day adds up to in a year, counted up once. The app draws it for a guess. For
// Screen Time's own figure the report extension draws it, because only the extension may read that.
struct YearSum: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var start = Date()
    @State private var finished = false
    @ScaledMetric(relativeTo: .body) private var dailySize = 18.0
    @ScaledMetric(relativeTo: .largeTitle) private var numberSize = 72.0
    @ScaledMetric(relativeTo: .title) private var labelSize = 26.0
    let secondsPerDay: TimeInterval

    var body: some View {
        // Waking days in a year: 16 waking hours a day, after 8 hours of sleep.
        let days = Int((secondsPerDay * 365 / 57_600).rounded())
        let daily = formattedDuration(secondsPerDay)
        TimelineView(.animation(paused: finished || reduceMotion)) { context in
            // Ease out, so the count slows as it lands.
            let left = (finished || reduceMotion) ? 0 : max(0, 1 - context.date.timeIntervalSince(start) / 1.6)
            VStack(alignment: .leading, spacing: 0) {
                Text("\(daily) a day is").font(.system(size: dailySize)).padding(8)
                Text(String(Int((Double(days) * (1 - left * left * left)).rounded())))
                    .font(.system(size: numberSize, weight: .medium))
                    .monospacedDigit()
                    .padding(.horizontal, 8)
                Text("waking days a year").font(.system(size: labelSize, weight: .medium)).padding(8)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(daily) a day is \(days) waking days a year.")
        .task {
            try? await Task.sleep(for: .seconds(1.6))
            finished = true
        }
    }
}
