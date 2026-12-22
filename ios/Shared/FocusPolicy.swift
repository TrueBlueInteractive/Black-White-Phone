/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

enum FocusPolicy {
    // The full-day interval ends at 23:59:59 local time.
    static let allowances = 1...1439
    static let monitorLimit = 20

    static func shieldLimitMessage(apps: Int, categories: Int, sites: Int) -> String? {
        if apps > 50 { return "Choose up to 50 individual apps. You can also choose whole categories." }
        if categories > 50 { return "Choose up to 50 categories." }
        if sites > 50 { return "Choose up to 50 individual websites." }
        return nil
    }

    enum Replacement {
        case startFirst, stopFirst, overCapacity
    }

    static func replacement(monitored: Int, replacing: Int, adding: Int) -> Replacement {
        if monitored + adding <= monitorLimit { return .startFirst }
        return monitored - replacing + adding <= monitorLimit ? .stopFirst : .overCapacity
    }

    // For overlapping limits and schedules, avoid promising access before all
    // currently applicable shields have ended, including back-to-back windows.
    static func blockingEnd(now: Date, intervals: [DateInterval]) -> Date? {
        var end: Date?
        for interval in intervals.sorted(by: { $0.start < $1.start }) {
            guard interval.start <= (end ?? now) else { break }
            if interval.end > (end ?? now) { end = interval.end }
        }
        return end
    }
}

struct FocusWindow {
    let weekdays: Set<Int>
    let startMinute: Int
    let endMinute: Int

    var duration: Int {
        guard (0..<1440).contains(startMinute), (0..<1440).contains(endMinute) else { return 0 }
        return (endMinute - startMinute + 1440) % 1440
    }

    var valid: Bool {
        !weekdays.isEmpty && weekdays.allSatisfy((1...7).contains) && duration >= 15
    }

    struct Interval {
        let day: Int
        let start: DateComponents
        let end: DateComponents
    }

    // Day 0 means daily recurrence. Upgraded installs keep their existing
    // per-weekday monitor names until the next schedule edit.
    func intervals(combineEveryDay: Bool) -> [Interval] {
        guard valid else { return [] }
        let days = combineEveryDay && weekdays.count == 7 ? [0] : weekdays.sorted()
        return days.map { day in
            let endDay = endMinute < startMinute ? day % 7 + 1 : day
            return Interval(
                day: day,
                start: DateComponents(hour: startMinute / 60, minute: startMinute % 60,
                                      weekday: day == 0 ? nil : day),
                end: DateComponents(hour: endMinute / 60, minute: endMinute % 60,
                                    weekday: day == 0 ? nil : endDay)
            )
        }
    }
}
