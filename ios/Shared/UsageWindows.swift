/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

struct UsageWindows {
    let previous: DateInterval
    let recent: DateInterval

    init(now: Date = Date(), calendar: Calendar = .current) {
        let today = calendar.startOfDay(for: now)
        let split = calendar.date(byAdding: .day, value: -7, to: today)!
        let start = calendar.date(byAdding: .day, value: -7, to: split)!
        previous = DateInterval(start: start, end: split)
        recent = DateInterval(start: split, end: today)
    }

    var both: DateInterval { DateInterval(start: previous.start, end: recent.end) }

    static func average(
        for period: DateInterval, days: [Date: TimeInterval], calendar: Calendar = .current
    ) -> TimeInterval? {
        let dates = (0..<7).compactMap { calendar.date(byAdding: .day, value: $0, to: period.start) }
        let durations = dates.compactMap { days[$0] }
        guard durations.count == 7, durations.allSatisfy({ $0.isFinite && $0 >= 0 }) else { return nil }
        return durations.reduce(0, +) / 7
    }
}
