/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

@main
struct UsageWindowChecks {
    static func main() {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Amsterdam")!
        let now = calendar.date(from: DateComponents(year: 2026, month: 11, day: 2, hour: 12))!
        let windows = UsageWindows(now: now, calendar: calendar)
        precondition(windows.both.end == calendar.startOfDay(for: now))
        precondition(windows.previous.end == windows.recent.start)
        precondition(windows.both.duration == 14 * 86_400 + 3_600)
        precondition(windows.includingToday.duration == 15 * 86_400 + 3_600)
        precondition(UsageWindows.series(for: windows.both, days: [:], calendar: calendar).count == 14)
        let spring = UsageWindows(
            now: calendar.date(from: DateComponents(year: 2026, month: 4, day: 1))!,
            calendar: calendar
        )
        precondition(spring.both.duration == 14 * 86_400 - 3_600)
        precondition(UsageWindows.series(for: spring.both, days: [:], calendar: calendar).count == 14)
        var days = Dictionary(uniqueKeysWithValues: (0..<7).map { offset in
            (calendar.date(byAdding: .day, value: offset, to: windows.recent.start)!, Double(offset * 60))
        })
        let week = UsageWindows.summary(for: windows.recent, days: days, calendar: calendar)
        precondition(week == UsageWindows.PeriodAverage(average: 180, days: 7))
        precondition(week?.fullWeekAverage == 180)
        precondition(UsageWindows.summary(for: windows.previous, days: days, calendar: calendar) == nil)
        let zero = UsageWindows.PeriodAverage(average: 0, days: 7)
        precondition(UsageWindows.change(previous: zero, recent: week) == 180)
        precondition(UsageWindows.change(previous: week, recent: zero) == -180)
        precondition(UsageWindows.change(previous: zero, recent: zero) == 0)
        precondition(UsageWindows.change(previous: nil, recent: zero) == nil)
        days.removeValue(forKey: windows.recent.start)
        let partial = UsageWindows.summary(for: windows.recent, days: days, calendar: calendar)
        precondition(partial == UsageWindows.PeriodAverage(average: 210, days: 6))
        precondition(partial?.fullWeekAverage == nil)
        precondition(UsageWindows.change(previous: zero, recent: partial) == nil)
        precondition(UsageWindows.change(previous: partial, recent: week) == nil)
        precondition(UsageWindows.summary(for: windows.recent, days: [:], calendar: calendar) == nil)
        let invalid: [Date: TimeInterval] = [
            windows.recent.start: -10,
            calendar.date(byAdding: .day, value: 1, to: windows.recent.start)!: .nan
        ]
        precondition(UsageWindows.summary(for: windows.recent, days: invalid, calendar: calendar) == nil)

        var records = UsageDays()
        let yesterday = calendar.dateInterval(of: .day, for: windows.today.start.addingTimeInterval(-1))!
        let incomplete = DateInterval(start: windows.today.start, end: now)
        records.record(interval: incomplete, duration: 60, updated: now, now: now, calendar: calendar)
        precondition(windows.usageToday(days: records.durations, updated: now) == 60)
        precondition(windows.usageToday(days: records.durations, updated: yesterday.start) == nil)
        precondition(windows.usageToday(days: records.durations, updated: nil) == nil)
        precondition(UsageWindows.summary(for: windows.recent, days: records.durations, calendar: calendar) == nil)
        records.record(interval: yesterday, duration: 0, updated: now, now: now, calendar: calendar)
        precondition(records.durations[yesterday.start] == 0)
        records.record(interval: yesterday, duration: 40, updated: now, now: now, calendar: calendar)
        precondition(records.durations[yesterday.start] == nil)
        let invalidRecords: [(DateInterval, TimeInterval, Date)] = [
            (yesterday, 60, yesterday.start),
            (DateInterval(start: yesterday.start, duration: 3600), 40, now),
            (yesterday, .infinity, now),
            (yesterday, -1, now),
            (yesterday, yesterday.duration + 1, now)
        ]
        for (interval, duration, update) in invalidRecords {
            var sample = UsageDays()
            sample.record(interval: interval, duration: duration, updated: update, now: now, calendar: calendar)
            precondition(sample.durations.isEmpty)
        }
        let estimates = [2, 4, 5, 6, 8].map { UsageWindows.wakingDays(secondsPerDay: Double($0 * 3600)) }
        precondition(estimates == [46, 91, 114, 137, 183])
        print("Usage window checks passed")
    }
}
