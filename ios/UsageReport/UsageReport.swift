/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import DeviceActivity
import Foundation
import SwiftUI

@main
struct UsageReportExtension: DeviceActivityReportExtension {
    var body: some DeviceActivityReportScene {
        WeeklyUsageScene(content: WeeklyUsageView.init)
        YearSumScene(content: YearSumView.init)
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
    var durations: [Date: TimeInterval] = [:]
    var completeDays: Set<Date> = []
    var updated: Date?
    var hasSingleDevice = false

    init(_ data: DeviceActivityResults<DeviceActivityData>) async {
        var device: DeviceActivityData.Device?
        var invalidDays = Set<Date>()
        let calendar = Calendar.current
        for await activity in data {
            if let device, device != activity.device { return }
            device = activity.device
            updated = max(updated ?? .distantPast, activity.lastUpdatedDate)
            for await segment in activity.activitySegments {
                let day = calendar.startOfDay(for: segment.dateInterval.start)
                guard segment.dateInterval.start == day,
                      segment.totalActivityDuration.isFinite,
                      segment.totalActivityDuration >= 0 else {
                    invalidDays.insert(day)
                    continue
                }
                if durations.updateValue(segment.totalActivityDuration, forKey: day) != nil {
                    invalidDays.insert(day)
                }
                if segment.dateInterval.end == calendar.date(byAdding: .day, value: 1, to: day) {
                    completeDays.insert(day)
                }
            }
        }
        hasSingleDevice = device != nil
        for day in invalidDays { durations.removeValue(forKey: day) }
    }
}

private struct WeeklyUsage {
    let windows: UsageWindows
    let previous: TimeInterval?
    let recent: TimeInterval?
    let updated: Date?
}

private struct WeeklyUsageScene: DeviceActivityReportScene {
    let context: DeviceActivityReport.Context = .weeklyUsage
    let content: (WeeklyUsage) -> WeeklyUsageView

    func makeConfiguration(representing data: DeviceActivityResults<DeviceActivityData>) async -> WeeklyUsage {
        let windows = UsageWindows()
        let snapshot = await ActivitySnapshot(data)
        let days = snapshot.hasSingleDevice
            ? snapshot.durations.filter { snapshot.completeDays.contains($0.key) } : [:]
        let update = snapshot.hasSingleDevice ? snapshot.updated : nil
        return WeeklyUsage(
            windows: windows,
            previous: update.map { $0 >= windows.previous.end } == true
                ? UsageWindows.average(for: windows.previous, days: days) : nil,
            recent: update.map { $0 >= windows.recent.end } == true
                ? UsageWindows.average(for: windows.recent, days: days) : nil,
            updated: update
        )
    }
}

private struct WeeklyUsageView: View {
    let usage: WeeklyUsage

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let recent = usage.recent {
                Text("\(formattedDuration(recent)) / day")
                    .font(.system(size: 20)).padding(8)
            }
            if let recent = usage.recent, let previous = usage.previous {
                let difference = recent - previous
                Text(abs(difference) < 60 ? "No change" :
                     "\(formattedDuration(abs(difference))) / day \(difference < 0 ? "less" : "more")")
                    .font(.system(size: 15)).padding(8)
            } else {
                Text("Comparison unavailable")
                    .font(.system(size: 13)).foregroundStyle(.secondary).padding(8)
            }

            if usage.previous != nil || usage.recent != nil {
                Canvas { context, size in
                    let values = [usage.previous, usage.recent]
                    let maximum = max(values.compactMap { $0 }.max() ?? 1, 1)
                    let points = values.enumerated().compactMap { index, value -> CGPoint? in
                        guard let value else { return nil }
                        return CGPoint(x: 4 + CGFloat(index) * (size.width - 8),
                                       y: size.height - 4 - CGFloat(value / maximum) * (size.height - 8))
                    }
                    if points.count == 2 {
                        var path = Path()
                        path.move(to: points[0])
                        path.addLine(to: points[1])
                        context.stroke(path, with: .color(.primary), lineWidth: 2)
                    }
                    for point in points {
                        context.fill(Path(ellipseIn: CGRect(x: point.x - 4, y: point.y - 4, width: 8, height: 8)),
                                     with: .color(.primary))
                    }
                }
                .frame(height: 112)
                .padding(8)
                .accessibilityLabel("Previous week: \(usage.previous.map(formattedDuration) ?? "unavailable") per day. Recent week: \(usage.recent.map(formattedDuration) ?? "unavailable") per day.")
                HStack {
                    Text(usage.windows.previous.start.formatted(.dateTime.day().month()))
                    Spacer()
                    Text(usage.windows.recent.start.formatted(.dateTime.day().month()))
                }
                .font(.system(size: 13)).foregroundStyle(.secondary).padding(8)
            } else {
                Text("Usage unavailable")
                    .font(.system(size: 14)).foregroundStyle(.secondary).padding(8)
            }
            Text("Daily average · iPhone app usage")
                .font(.system(size: 13)).foregroundStyle(.secondary).padding(8)
            if let updated = usage.updated {
                Text("Updated \(updated.formatted(date: .abbreviated, time: .shortened))")
                    .font(.system(size: 13)).foregroundStyle(.secondary).padding(8)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

// First launch: last week's daily average as waking days a year. Nil until Screen Time has a full week.
private struct YearSumScene: DeviceActivityReportScene {
    let context: DeviceActivityReport.Context = .yearSum
    let content: (TimeInterval?) -> YearSumView

    func makeConfiguration(representing data: DeviceActivityResults<DeviceActivityData>) async -> TimeInterval? {
        let windows = UsageWindows()
        let snapshot = await ActivitySnapshot(data)
        guard snapshot.hasSingleDevice, let updated = snapshot.updated, updated >= windows.recent.end else { return nil }
        return UsageWindows.average(for: windows.recent,
                                    days: snapshot.durations.filter { snapshot.completeDays.contains($0.key) })
    }
}

private struct YearSumView: View {
    let average: TimeInterval?

    var body: some View {
        if let average, average >= 60 {
            YearSum(secondsPerDay: average)
        } else {
            Text("Screen Time has no full week yet.")
                .foregroundStyle(.secondary)
                .padding(8)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

private struct DailyUsage {
    let allowance: TimeInterval
    let used: TimeInterval?
    let updated: Date?
}

private struct DailyUsageScene: DeviceActivityReportScene {
    let minutes: Int
    let content: (DailyUsage) -> DailyUsageView
    var context: DeviceActivityReport.Context { .dailyAllowance(minutes) }

    func makeConfiguration(representing data: DeviceActivityResults<DeviceActivityData>) async -> DailyUsage {
        let today = Calendar.current.startOfDay(for: Date())
        let snapshot = await ActivitySnapshot(data)
        let updated = snapshot.hasSingleDevice ? snapshot.updated : nil
        let used = updated.map { $0 >= today } == true ? snapshot.durations[today] : nil
        return DailyUsage(allowance: TimeInterval(minutes * 60), used: used, updated: updated)
    }
}

private struct DailyUsageView: View {
    let usage: DailyUsage

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if let used = usage.used, let updated = usage.updated {
                Text("\(formattedDuration(used)) used today")
                Text("\(formattedDuration(max(0, usage.allowance - used))) remaining")
                Text("Updated \(updated.formatted(date: .omitted, time: .shortened))")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            } else {
                Text("Today’s usage and remaining time are unavailable.")
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
