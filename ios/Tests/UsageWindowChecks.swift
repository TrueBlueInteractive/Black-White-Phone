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
        var days = Dictionary(uniqueKeysWithValues: (0..<7).map { offset in
            (calendar.date(byAdding: .day, value: offset, to: windows.recent.start)!, Double(offset * 60))
        })
        precondition(UsageWindows.average(for: windows.recent, days: days, calendar: calendar) == 180)
        precondition(UsageWindows.average(for: windows.previous, days: days, calendar: calendar) == nil)
        days.removeValue(forKey: windows.recent.start)
        precondition(UsageWindows.average(for: windows.recent, days: days, calendar: calendar) == nil)
        print("Usage window checks passed")
    }
}
