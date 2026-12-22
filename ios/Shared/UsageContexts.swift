/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import DeviceActivity
import Foundation
import SwiftUI

extension DeviceActivityReport.Context {
    static let weeklyUsage = Self("weekly-usage")
    static let yearSum = Self("year-sum")
    static let dailyUsage = Self("today")

    static func dailyAllowance(_ minutes: Int) -> Self {
        Self("daily-allowance-\(minutes)")
    }
}

func formattedDuration(_ seconds: TimeInterval) -> String {
    if seconds == 0 { return "0 min" }
    if seconds < 60 { return "<1 min" }
    let formatter = DateComponentsFormatter()
    formatter.allowedUnits = [.hour, .minute]
    formatter.unitsStyle = .abbreviated
    return formatter.string(from: seconds) ?? "Unavailable"
}

// The extension renders measured time. The app can render the same calculation for a guess.
struct YearSum: View {
    let secondsPerDay: TimeInterval
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @ScaledMetric(relativeTo: .body) private var timeSize = 18.0
    @ScaledMetric(relativeTo: .largeTitle) private var size = 72.0
    @ScaledMetric(relativeTo: .title) private var labelSize = 26.0
    @State private var count = 0.0

    var body: some View {
        let days = UsageWindows.wakingDays(secondsPerDay: secondsPerDay)
        let daily = secondsPerDay.truncatingRemainder(dividingBy: 3_600) == 0 && secondsPerDay > 0
            ? "\(Int(secondsPerDay / 3_600)) hr" : formattedDuration(secondsPerDay)
        let units = days == 1 ? "waking day a year" : "waking days a year"
        VStack(alignment: .leading, spacing: 8) {
            Text("\(daily) a day is")
                .font(.system(size: timeSize))
            CountUp(animatableData: reduceMotion ? Double(days) : count)
                .font(.system(size: size, weight: .medium))
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.55)
            Text(units)
                .font(.system(size: labelSize, weight: .medium))
        }
        .foregroundStyle(Color.primary)
        .padding(8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(daily) a day is \(days) \(units).")
        .onChange(of: days, initial: true) { _, value in
            withAnimation(reduceMotion ? nil : .timingCurve(1.0 / 3, 1, 2.0 / 3, 1, duration: 1.6)) {
                count = Double(value)
            }
        }
    }

    private struct CountUp: View, Animatable {
        var animatableData: Double

        var body: some View {
            Text("\(Int(animatableData.rounded()))")
        }
    }
}
