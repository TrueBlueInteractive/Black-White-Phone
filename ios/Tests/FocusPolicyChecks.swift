/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

@main
enum FocusPolicyChecks {
    static func main() {
        precondition(FocusPolicy.allowances.contains(1))
        precondition(FocusPolicy.allowances.contains(1439))
        precondition(!FocusPolicy.allowances.contains(0))
        precondition(!FocusPolicy.allowances.contains(1440))
        precondition(FocusPolicy.shieldLimitMessage(apps: 50, categories: 50, sites: 50) == nil)
        precondition(FocusPolicy.shieldLimitMessage(apps: 51, categories: 0, sites: 0) != nil)
        precondition(FocusPolicy.shieldLimitMessage(apps: 0, categories: 51, sites: 0) != nil)
        precondition(FocusPolicy.shieldLimitMessage(apps: 0, categories: 0, sites: 51) != nil)

        precondition(FocusPolicy.replacement(monitored: 13, replacing: 0, adding: 7) == .startFirst)
        precondition(FocusPolicy.replacement(monitored: 19, replacing: 6, adding: 7) == .stopFirst)
        precondition(FocusPolicy.replacement(monitored: 20, replacing: 1, adding: 1) == .stopFirst)
        precondition(FocusPolicy.replacement(monitored: 20, replacing: 6, adding: 7) == .overCapacity)

        let allDays = Set(1...7)
        let overnight = FocusWindow(weekdays: allDays, startMinute: 23 * 60 + 45, endMinute: 0)
        precondition(overnight.valid && overnight.duration == 15)
        let daily = overnight.intervals(combineEveryDay: true)
        precondition(daily.count == 1 && daily[0].day == 0)
        precondition(daily[0].start.weekday == nil && daily[0].end.weekday == nil)
        precondition(daily[0].start.hour == 23 && daily[0].start.minute == 45)
        precondition(daily[0].end.hour == 0 && daily[0].end.minute == 0)
        let previousVersion = overnight.intervals(combineEveryDay: false)
        precondition(previousVersion.count == 7)
        for interval in previousVersion {
            precondition(interval.start.weekday == interval.day)
            precondition(interval.end.weekday == interval.day % 7 + 1)
        }
        let selected = FocusWindow(weekdays: [1, 7], startMinute: 15, endMinute: 30)
        let weekends = selected.intervals(combineEveryDay: true)
        precondition(weekends.map(\.day) == [1, 7])
        precondition(weekends.allSatisfy { $0.start.weekday == $0.end.weekday })
        precondition(!FocusWindow(weekdays: [], startMinute: 10, endMinute: 100).valid)
        precondition(!FocusWindow(weekdays: [0], startMinute: 10, endMinute: 100).valid)
        precondition(!FocusWindow(weekdays: [2], startMinute: -1, endMinute: 100).valid)
        precondition(!FocusWindow(weekdays: [3], startMinute: 0, endMinute: 1440).valid)
        precondition(!FocusWindow(weekdays: [4], startMinute: 1430, endMinute: 4).valid)
        precondition(!FocusWindow(weekdays: [5], startMinute: 60, endMinute: 60).valid)

        let now = Date(timeIntervalSinceReferenceDate: 0)
        func interval(_ start: TimeInterval, _ end: TimeInterval) -> DateInterval {
            DateInterval(start: now.addingTimeInterval(start), end: now.addingTimeInterval(end))
        }
        let overlapping = [
            interval(7, 9), interval(-4, 4), interval(-1, 1),
            interval(9, 12), interval(2, 8), interval(13, 30)
        ]
        precondition(FocusPolicy.blockingEnd(now: now, intervals: overlapping) == now.addingTimeInterval(12))
        precondition(FocusPolicy.blockingEnd(now: now, intervals: [interval(-1, 0), interval(1, 2)]) == nil)
        precondition(FocusPolicy.blockingEnd(now: now, intervals: [interval(0, 5)]) == now.addingTimeInterval(5))
        print("Focus schedule, allowance, overlap, and capacity checks passed.")
    }
}
