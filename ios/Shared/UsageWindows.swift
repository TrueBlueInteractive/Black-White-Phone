/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

// Screen Time may send a partial segment for today. Only closed days can enter a weekly average.
struct UsageDays {
    private(set) var durations: [Date: TimeInterval] = [:]
    private var seen: Set<Date> = []

    mutating func record(
        interval: DateInterval, duration: TimeInterval, updated: Date,
        now: Date = .now, calendar: Calendar = .current
    ) {
        guard let day = calendar.dateInterval(of: .day, for: interval.start) else { return }
        let current = day.start <= now && now < day.end
        guard seen.insert(day.start).inserted, interval.start == day.start, interval.end <= day.end,
              (0...interval.duration).contains(duration),
              current ? updated >= day.start : (day.end <= now && interval.end == day.end && updated >= day.end)
        else {
            // Ambiguous or invalid segments stay missing, including repeated dates.
            durations.removeValue(forKey: day.start)
            return
        }
        durations[day.start] = duration
    }
}

struct UsageWindows {
    struct PeriodAverage: Equatable {
        let average: TimeInterval
        let days: Int

        var fullWeekAverage: TimeInterval? { days == 7 ? average : nil }
    }

    struct Day: Identifiable {
        let id: Date
        let duration: TimeInterval?
    }

    let previous: DateInterval
    let recent: DateInterval
    let today: DateInterval

    init(now: Date = Date(), calendar: Calendar = .current) {
        // Calendar days can start after midnight or run for 23 or 25 hours.
        today = calendar.dateInterval(of: .day, for: now)!
        let split = calendar.startOfDay(for: calendar.date(byAdding: .day, value: -7, to: now)!)
        let start = calendar.startOfDay(for: calendar.date(byAdding: .day, value: -14, to: now)!)
        previous = DateInterval(start: start, end: split)
        recent = DateInterval(start: split, end: today.start)
    }

    var both: DateInterval { DateInterval(start: previous.start, end: recent.end) }
    var includingToday: DateInterval { DateInterval(start: previous.start, end: today.end) }

    static func series(
        for period: DateInterval, days: [Date: TimeInterval], calendar: Calendar = .current
    ) -> [Day] {
        var result: [Day] = []
        var date = period.start
        while date < period.end {
            guard let interval = calendar.dateInterval(of: .day, for: date), interval.end > date else { break }
            let duration = days[date].flatMap { (0...interval.duration).contains($0) ? $0 : nil }
            result.append(Day(id: date, duration: duration))
            date = interval.end
        }
        return result
    }

    static func summary(
        for period: DateInterval, days: [Date: TimeInterval], calendar: Calendar = .current
    ) -> PeriodAverage? {
        let durations = series(for: period, days: days, calendar: calendar).compactMap(\.duration)
        guard !durations.isEmpty else { return nil }
        return PeriodAverage(average: durations.reduce(0, +) / Double(durations.count), days: durations.count)
    }

    static func change(previous: PeriodAverage?, recent: PeriodAverage?) -> TimeInterval? {
        guard let previous = previous?.fullWeekAverage, let recent = recent?.fullWeekAverage else { return nil }
        return recent - previous
    }

    func usageToday(days: [Date: TimeInterval], updated: Date?) -> TimeInterval? {
        guard let updated, updated >= today.start, updated < today.end,
              let duration = days[today.start], (0...today.duration).contains(duration) else { return nil }
        return duration
    }

    static func wakingDays(secondsPerDay: TimeInterval) -> Int {
        Int((secondsPerDay * 365 / (16 * 3_600)).rounded())
    }
}
