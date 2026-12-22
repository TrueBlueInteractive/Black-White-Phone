/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import DeviceActivity
import ExtensionKit
import Foundation
import SwiftUI
import UIKit

@main
struct UsageReportExtension: DeviceActivityReportExtension {
    var body: some DeviceActivityReportScene {
        WeeklyUsageScene(content: WeeklyUsageView.init)
        YearSumScene(content: YearSumView.init)
        // Each report context is registered at build time. For custom limits the
        // main app shows the chosen limit and the extension shows today's usage.
        DailyUsageScene(minutes: nil, content: DailyUsageView.init)
        DailyUsageScene(minutes: 5, content: DailyUsageView.init)
        DailyUsageScene(minutes: 10, content: DailyUsageView.init)
        DailyUsageScene(minutes: 15, content: DailyUsageView.init)
        DailyUsageScene(minutes: 20, content: DailyUsageView.init)
        DailyUsageScene(minutes: 30, content: DailyUsageView.init)
        DailyUsageScene(minutes: 45, content: DailyUsageView.init)
        DailyUsageScene(minutes: 60, content: DailyUsageView.init)
        DailyUsageScene(minutes: 90, content: DailyUsageView.init)
        DailyUsageScene(minutes: 120, content: DailyUsageView.init)
        DailyUsageScene(minutes: 180, content: DailyUsageView.init)
    }
}

private struct ActivitySnapshot {
    let durations: [Date: TimeInterval]
    let updated: Date?

    init(_ data: DeviceActivityResults<DeviceActivityData>) async {
        var days = UsageDays()
        var lastUpdate: Date?
        let now = Date()
        let calendar = Calendar.current
        for await activity in data {
            lastUpdate = max(lastUpdate ?? .distantPast, activity.lastUpdatedDate)
            for await segment in activity.activitySegments {
                days.record(
                    interval: segment.dateInterval,
                    duration: segment.totalActivityDuration,
                    updated: activity.lastUpdatedDate,
                    now: now,
                    calendar: calendar
                )
            }
        }
        durations = days.durations
        updated = lastUpdate
    }
}

private struct YearSumScene: DeviceActivityReportScene {
    let context: DeviceActivityReport.Context = .yearSum
    let content: (TimeInterval?) -> YearSumView

    func makeConfiguration(representing data: DeviceActivityResults<DeviceActivityData>) async -> TimeInterval? {
        let snapshot = await ActivitySnapshot(data)
        return UsageWindows.summary(for: UsageWindows().recent, days: snapshot.durations)?.fullWeekAverage
    }
}

private struct YearSumView: View {
    let average: TimeInterval?

    var body: some View {
        Group {
            if let average {
                YearSum(secondsPerDay: average)
            } else {
                Text("Screen Time needs seven full days of usage. You can use an estimate instead.")
                    .foregroundStyle(Color.primary.opacity(0.70))
                    .padding(8)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .background(Color(uiColor: .systemBackground))
    }
}

private struct WeeklyUsage {
    let days: [UsageWindows.Day]
    let previous: UsageWindows.PeriodAverage?
    let recent: UsageWindows.PeriodAverage?
    let today: TimeInterval?
    let updated: Date?
}

private struct WeeklyUsageScene: DeviceActivityReportScene {
    let context: DeviceActivityReport.Context = .weeklyUsage
    let content: (WeeklyUsage) -> WeeklyUsageView

    func makeConfiguration(representing data: DeviceActivityResults<DeviceActivityData>) async -> WeeklyUsage {
        let snapshot = await ActivitySnapshot(data)
        let windows = UsageWindows()
        return WeeklyUsage(
            days: UsageWindows.series(for: windows.both, days: snapshot.durations),
            previous: UsageWindows.summary(for: windows.previous, days: snapshot.durations),
            recent: UsageWindows.summary(for: windows.recent, days: snapshot.durations),
            today: windows.usageToday(days: snapshot.durations, updated: snapshot.updated),
            updated: snapshot.updated
        )
    }
}

private struct WeeklyUsageView: View {
    let usage: WeeklyUsage
    private let muted = Color.primary.opacity(0.70)

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let today = usage.today {
                Text("\(formattedDuration(today)) today")
                    .font(.title2.weight(.medium))
                    .monospacedDigit()
            } else {
                Text("Today’s usage is unavailable.")
                    .font(.body)
            }

            if let recent = usage.recent {
                let period = recent.days == 7 ? "last 7 days" : "\(recent.days) of the last 7 days"
                Text("\(formattedDuration(recent.average)) a day · \(period)")
                    .font(.subheadline)
                if let change = UsageWindows.change(previous: usage.previous, recent: recent) {
                    Text(change == 0 ? "Same as the previous week" :
                            "\(formattedDuration(abs(change))) \(change < 0 ? "less" : "more") per day than the previous week")
                        .font(.footnote)
                        .foregroundStyle(muted)
                }
            } else if usage.previous != nil {
                Text("No readings for the last seven full days.")
                    .font(.subheadline)
                    .foregroundStyle(muted)
            }

            if usage.previous != nil || usage.recent != nil {
                dailyBars
            } else {
                Text("No daily history from Screen Time yet.")
                    .font(.subheadline)
                    .foregroundStyle(muted)
            }

            if let updated = usage.updated {
                Text("Updated \(updated.formatted(date: .abbreviated, time: .shortened))")
                    .font(.footnote)
                    .foregroundStyle(muted)
            }
        }
        .foregroundStyle(Color.primary)
        .padding(8)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(Color(uiColor: .systemBackground))
    }

    private var dailyBars: some View {
        let maximum = max(usage.days.compactMap(\.duration).max() ?? 0, 1)
        return VStack(spacing: 6) {
            HStack(alignment: .bottom, spacing: 4) {
                ForEach(usage.days) { day in
                    VStack(spacing: 0) {
                        Spacer(minLength: 0)
                        if let duration = day.duration {
                            RoundedRectangle(cornerRadius: 3)
                                .fill(Color.primary)
                                .frame(height: max(2, 88 * CGFloat(duration / maximum)))
                        } else {
                            // A missing reading is a dot. An observed zero is a baseline.
                            Circle().fill(muted).frame(width: 4, height: 4)
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(day.id.formatted(.dateTime.weekday(.wide).day().month()))
                    .accessibilityValue(day.duration.map(formattedDuration) ?? "Unavailable")
                }
            }
            .frame(height: 88)
            HStack {
                if let first = usage.days.first {
                    Text(first.id.formatted(.dateTime.day().month()))
                }
                Spacer()
                if usage.days.contains(where: { $0.duration == nil }) {
                    Text("• No data")
                }
                Spacer()
                Text("Yesterday")
            }
            .font(.caption)
            .foregroundStyle(muted)
            .accessibilityHidden(true)
        }
        .padding(.vertical, 6)
    }
}

private struct DailyUsage {
    let allowance: TimeInterval?
    let used: TimeInterval?
    let updated: Date?
}

private struct DailyUsageScene: DeviceActivityReportScene {
    let minutes: Int?
    let content: (DailyUsage) -> DailyUsageView

    var context: DeviceActivityReport.Context {
        minutes.map(DeviceActivityReport.Context.dailyAllowance) ?? .dailyUsage
    }

    func makeConfiguration(representing data: DeviceActivityResults<DeviceActivityData>) async -> DailyUsage {
        let snapshot = await ActivitySnapshot(data)
        let used = UsageWindows().usageToday(days: snapshot.durations, updated: snapshot.updated)
        return DailyUsage(allowance: minutes.map { TimeInterval($0 * 60) }, used: used, updated: snapshot.updated)
    }
}

private struct DailyUsageView: View {
    let usage: DailyUsage

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if let used = usage.used, let updated = usage.updated {
                Text("\(formattedDuration(used)) used today")
                if let allowance = usage.allowance {
                    Text("\(formattedDuration(max(0, allowance - used))) remaining")
                        .foregroundStyle(Color.primary.opacity(0.70))
                }
                Text("Updated \(updated.formatted(date: .omitted, time: .shortened))")
                    .font(.footnote)
                    .foregroundStyle(Color.primary.opacity(0.70))
            } else {
                Text("Today’s usage is unavailable.")
                    .foregroundStyle(Color.primary.opacity(0.70))
            }
        }
        .foregroundStyle(Color.primary)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .background(Color(uiColor: .systemBackground))
    }
}
