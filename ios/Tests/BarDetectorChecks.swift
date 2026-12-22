/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation
#if canImport(Vision)
import CoreGraphics
import CoreText
#endif

#if !FEED_SESSION_CHECKS
@main
#endif
struct BarDetectorChecks {
    static func main() {
        checkBounds()
        for app in FeedTarget.allCases {
            for tabCount in 3...6 {
                for dark in [true, false] {
                    check(app, count: tabCount, dark: dark)
                }
            }
        }
        precondition(BarSample.headings(["Voor jou"]) == [.tiktok])
        precondition(BarSample.headings(["instagram", "these are long titles where shorts is just a word"]) == [])
        precondition(BarSample.headings(["Best Reels today", "Shorts from friends", "Spotlight on travel", "Reels 2026"]) == [])
        precondition(BarSample.headings(["Following"]) == [.tiktok])
        precondition(BarSample.headings(["Reels · Friends"]) == [.instagram])
        for app in [FeedTarget.instagram, .youtube] {
            for dark in [true, false] { checkScrolling(app, dark: dark) }
        }
        checkYouTubeHome()
        #if canImport(Vision)
        if #available(macOS 14.0, iOS 17.0, *) { checkVision() }
        #endif
        print("Feed checks passed for four apps, variable tab layouts, light and dark bars, false positives, exits and privacy bounds.")
    }

    private static func checkBounds() {
        for (w, h) in [(375, 812), (393, 852), (430, 932)] {
            let bounds = CGRect(x: 0, y: 0, width: w, height: h)
            for scale in 1...3 {
                let bands = FeedRegions.read(width: w * scale, height: h * scale, bounds: bounds,
                                             checkYouTubeLabels: true) { x, y in
                    let (u, v) = (x / scale, y / scale)
                    precondition(u >= 0 && u < w && v >= 0 && v < h)
                    precondition((28..<124).contains(v) || (h - 104..<h - 8).contains(v) ||
                                 (u >= w - 66 && (h / 4..<h - 70).contains(v)))
                    return 128
                }!
                precondition(bands.navigationLabels?.width == w * min(2, scale))
                precondition(bands.navigationLabels?.height == 64 * min(2, scale))
                let blank = BarSample.analyze(bands) { _ in fatalError("OCR on blank frame") }
                precondition(blank.tabs.isEmpty && blank.rail.isEmpty)
            }
            precondition(FeedRegions.read(width: h, height: w, bounds: bounds) { _, _ in fatalError() } == nil)
        }
    }

    // Exercise the same pixel path as the camera-free capture callback, with
    // different icon counts, outlines, badges and a top separator.
    private static func image(count: Int, dark: Bool, controls: Int, labeled: String,
                              offset: Int = 0, visibleTabs: Set<Int>? = nil, competing: Bool = false,
                              actions: Bool = false, checkLabels: Bool = false,
                              read: ((FeedRegions.Band) -> [String])? = nil) -> BarSample {
        let w = 375, h = 812
        let bounds = CGRect(x: 0, y: 0, width: w, height: h)
        let regions = FeedRegions.read(width: w, height: h, bounds: bounds, checkYouTubeLabels: checkLabels) { x, y in
            if y >= h - 96 {
                if competing && abs(y - (h - 22)) <= 8 && abs(x % 90 - 59) <= 8 {
                    return dark ? 246 : 15
                }
                let index = min(count - 1, x * count / w)
                let dx = x - ((2 * index + 1) * w / (2 * count)), dy = y - (h - 58)
                let r = max(abs(dx), abs(dy))
                let icon = r <= 11 && (index == 1 || r > 8)
                let badge = (11...15).contains(dx) && (-17 ... -13).contains(dy)
                let ink = ((icon || badge) && (visibleTabs?.contains(index) ?? true)) || y == h - 96
                return ink == dark ? 246 : 15
            }
            if actions && abs(y - 75) <= 10 && (abs(x - 304) <= 10 || abs(x - 348) <= 10) { return 249 }
            if x > w - 66 {
                for index in 0..<controls {
                    let dx = x - w + 27 + index % 3, dy = y - h + 150 + index * 65 + offset
                    let distance = dx * dx + dy * dy
                    if distance >= 81 && distance <= 144 { return 249 }
                }
            }
            return UInt8((x + y) % 65)
        }!
        return BarSample.analyze(regions, checkYouTubeLabels: checkLabels) { read?($0) ?? [labeled] }
    }

    private static func check(_ app: FeedTarget, count: Int, dark: Bool) {
        let title = app == .tiktok ? "Following For You" : app.feed
        let feed = image(count: count, dark: dark, controls: 3, labeled: title)
        precondition(feed.tabs.count == count && feed.rail.count == 3 && feed.titles == [app])
        var watch = BarWatch(app: app)
        let browsing = image(count: count, dark: dark, controls: 0, labeled: title)
        precondition(watch.receive(browsing) == .watching)
        precondition(watch.receive(feed) == .watching)
        precondition(watch.receive(browsing) == .watching)
        precondition(watch.receive(feed) == .watching)
        precondition(watch.receive(feed) == .interrupt)
        var hidden = BarWatch(app: app)
        let plain = image(count: count, dark: dark, controls: 3, labeled: "")
        for _ in 0..<3 { precondition(hidden.receive(plain) == .watching) }
        let rail = image(count: count, dark: !dark, controls: 4, labeled: "")
        for _ in 0..<4 { precondition(hidden.receive(rail) == .watching) }
        precondition(hidden.receive(feed) == .watching)
        precondition(hidden.receive(rail) == .interrupt)
        var unrelated = BarWatch(app: app)
        let other = BarSample.simulated(app == .youtube ? .snapchat : .youtube, isFeed: true)
        precondition(unrelated.receive(browsing) == .watching)
        precondition(unrelated.receive(other) == .waiting)
        precondition(unrelated.receive(other) == .waiting)
        precondition(unrelated.receive(nil) == .lost)
    }

    private static func checkScrolling(_ app: FeedTarget, dark: Bool) {
        var watch = BarWatch(app: app)
        let normal = image(count: 5, dark: dark, controls: 0, labeled: "")
        let partial = image(count: 5, dark: dark, controls: 0, labeled: "", visibleTabs: [0, 3])
        let hidden = image(count: 5, dark: dark, controls: 0, labeled: "", visibleTabs: [])
        precondition(partial.tabs.count == 2 && hidden.tabs.isEmpty)
        var immediate = BarWatch(app: app)
        precondition(immediate.receive(normal) == .watching)
        for _ in 0..<8 { precondition(immediate.receive(partial) == .watching) }
        for visible: Set<Int> in [[0, 1], [0, 1, 2]] {
            let adjacent = image(count: 5, dark: dark, controls: 0, labeled: "", visibleTabs: visible)
            precondition(adjacent.tabs.count == visible.count)
            var fresh = BarWatch(app: app)
            precondition(fresh.receive(adjacent) == .waiting)
            precondition(immediate.receive(adjacent) == .watching)
        }
        let crowded = image(count: 5, dark: dark, controls: 0, labeled: "", visibleTabs: [0, 3], competing: true)
        precondition(crowded.tabs.count == 4 && immediate.receive(crowded) == .watching)
        // A transition frame with a different layout must not poison the session.
        let launch = image(count: 3, dark: dark, controls: 0, labeled: "")
        precondition(watch.receive(launch) == .watching)
        precondition(watch.receive(normal) == .waiting)
        precondition(watch.receive(normal) == .watching)
        for _ in 0..<6 { precondition(watch.receive(partial) == .watching) }
        for _ in 0..<5 { precondition(watch.receive(hidden) == .waiting) }
        precondition(watch.receive(normal) == .watching)
        for title in ["Best " + app.feed + " today", "Following", "For You", ""] {
            let post = image(count: 5, dark: dark, controls: 4, labeled: title)
            precondition(post.rail.count == 4 && !post.titles.contains(app))
            for _ in 0..<4 { precondition(watch.receive(post) == .watching) }
        }
        let shelf = image(count: 5, dark: dark, controls: 2, labeled: app.feed)
        for _ in 0..<4 { precondition(watch.receive(shelf) == .watching) }
        // Even a literal heading must not block while the controls move.
        for y in [0, 18, 36, 54, 72] {
            let moving = image(count: 5, dark: dark, controls: 3, labeled: app.feed, offset: y)
            precondition(moving.titles == [app] && watch.receive(moving) == .watching)
        }
        precondition(watch.receive(normal) == .watching)
        let feed = image(count: 5, dark: dark, controls: 3, labeled: app.feed)
        precondition(watch.receive(feed) == .watching)
        precondition(watch.receive(feed) == .interrupt)
        var exited = BarWatch(app: app)
        for _ in 0..<2 { precondition(exited.receive(normal) == .watching) }
        for _ in 0..<6 { precondition(exited.receive(hidden) == .waiting) }
        precondition(exited.receive(hidden) == .lost)
        var swapped = BarWatch(app: app)
        for _ in 0..<2 { precondition(swapped.receive(normal) == .watching) }
        // Occlusion followed by a noisy frame isn't three confirmed mismatches.
        for _ in 0..<2 { precondition(swapped.receive(hidden) == .waiting) }
        precondition(swapped.receive(launch) == .waiting)
        precondition(swapped.receive(hidden) == .waiting)
        for _ in 0..<2 { precondition(swapped.receive(launch) == .waiting) }
        precondition(swapped.receive(normal) == .watching)
        for _ in 0..<2 { precondition(swapped.receive(launch) == .waiting) }
        precondition(swapped.receive(launch) == .lost)
        var mixed = immediate
        for _ in 0..<3 {
            precondition(mixed.receive(hidden) == .waiting)
            precondition(mixed.receive(launch) == .waiting)
        }
        precondition(mixed.receive(hidden) == .lost)
    }

    private static func checkYouTubeHome() {
        func home(_ labels: [String], logo: String = "", actions: Bool = false,
                  visible: Set<Int> = [], controls: Int = 0) -> BarSample {
            image(count: 5, dark: false, controls: controls, labeled: "", visibleTabs: visible,
                  actions: actions, checkLabels: true) { band in
                if band.height == 64 { return labels }
                if band.width < 375 { return [logo] }
                return []
            }
        }
        let clear = image(count: 5, dark: false, controls: 0, labeled: "", checkLabels: true) { _ in
            fatalError("OCR on an unambiguous navigation row")
        }
        let english = home(["Home", "Shorts", "Subscriptions", "You"], controls: 4)
        let dutch = home(["Start Shorts", "Abonnementen"])
        precondition(english.titles.isEmpty && english.rail.count == 4 && english.tabs.isEmpty)
        var watch = BarWatch(app: .youtube)
        let unreadable = BarSample(tabs: [], rail: [], titles: [])
        // Only a periodic sample has permission to check the navigation text.
        for frame in [english, dutch, english, english] {
            precondition(watch.receive(frame) == .watching)
            for _ in 0..<2 { precondition(watch.receive(unreadable) == .waiting) }
        }
        var other = BarWatch(app: .instagram)
        precondition(other.receive(english) == .waiting)
        var fresh = BarWatch(app: .youtube)
        for ambiguous in [home(["Shorts"]), home(["home Home Start", "Shorts"]),
                          home(["My Home Shorts Subscriptions"]), home([], logo: "YouTube"),
                          home([], logo: "YouTube reviews", actions: true)] {
            precondition(fresh.receive(ambiguous) == .waiting)
        }
        precondition(fresh.receive(home([], logo: "YouTube", actions: true)) == .watching)
        precondition(fresh.receive(home(["Shorts", "You"], logo: "YouTube")) == .watching)
        precondition(fresh.receive(home([], logo: "YouTube", visible: [0, 1])) == .watching)
        precondition(fresh.receive(clear) == .watching)
        precondition(fresh.receive(dutch) == .watching)
        for _ in 0..<2 { precondition(fresh.receive(nil) == .waiting) }
        precondition(fresh.receive(nil) == .lost)
        let feed = BarSample.simulated(.youtube, isFeed: true)
        precondition(watch.receive(feed) == .watching)
        precondition(watch.receive(feed) == .interrupt)
    }

    #if canImport(Vision)
    @available(macOS 14.0, iOS 17.0, *)
    private static func checkVision() {
        for app in FeedTarget.allCases {
            let width = 750, height = 192
            let context = CGContext(data: nil, width: width, height: height, bitsPerComponent: 8,
                                    bytesPerRow: width, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: 0)!
            context.setFillColor(gray: 0, alpha: 1)
            context.fill(CGRect(x: 0, y: 0, width: width, height: height))
            let title = app == .tiktok ? "For You" : app.feed
            let text = NSAttributedString(string: title, attributes: [
                NSAttributedString.Key(kCTFontAttributeName as String): CTFontCreateWithName("Helvetica-Bold" as CFString, 44, nil),
                NSAttributedString.Key(kCTForegroundColorAttributeName as String): CGColor(gray: 1, alpha: 1)
            ])
            context.textPosition = CGPoint(x: 100, y: 74)
            CTLineDraw(CTLineCreateWithAttributedString(text as CFAttributedString), context)
            let data = UnsafeBufferPointer(start: context.data!.assumingMemoryBound(to: UInt8.self), count: width * height)
            let region = FeedRegions.Band(width: width, height: height, pixels: Array(data))
            let words = FeedTitleReader.read(region)
            precondition(BarSample.headings(words) == [app], "Check Vision recognition for \(app.rawValue)")
            print("Vision recognized synthetic \(title) heading")
        }
    }
    #endif
}
