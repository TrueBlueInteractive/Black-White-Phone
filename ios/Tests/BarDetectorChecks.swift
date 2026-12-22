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
            for dark in [true, false] {
                checkScrolling(app, dark: dark)
                for count in 4...5 { checkSelectedTab(app, count: count, dark: dark) }
            }
        }
        checkYouTubeHome()
        checkHiddenYouTubeBar()
        #if canImport(Vision)
        if #available(macOS 14.0, iOS 17.0, *) { checkVision() }
        #endif
        print("Feed checks passed for four apps, variable tab layouts, light and dark bars, false positives, exits and privacy bounds.")
    }

    private static func checkBounds() {
        precondition(FeedRegions.expandVideoLuma(0) == 0)
        precondition(FeedRegions.expandVideoLuma(16) == 0)
        precondition(FeedRegions.expandVideoLuma(235) == 255)
        precondition(FeedRegions.expandVideoLuma(255) == 255)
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

    // Draw the two leftmost glyphs at point resolution. The detector must infer
    // their selection from the pixels, without any injected recognition flags.
    private struct VideoTabs {
        let app: FeedTarget
        let homeSelected: Bool
        var videoIndex = 1

        // The upper half of the Shorts silhouette. Rotate it for the lower lobe.
        private static let shortsRows: [ClosedRange<Int>] = [
            3...6, 1...8, -1 ... 9, -3 ... 9, -5 ... 9, -7 ... 9,
            -8 ... 9, -9 ... 8, -9 ... 6, -9 ... 4, -9 ... 6, -8 ... 8
        ]

        private func video(_ x: Int, _ y: Int) -> Bool {
            if app == .youtube {
                guard abs(y) <= 11 else { return false }
                return Self.shortsRows[11 - abs(y)].contains(y > 0 ? -x : x)
            }
            let dx = max(0, abs(x) - 5)
            let dy = max(0, y - 5, -6 - y)
            return dx * dx + dy * dy <= 25
        }

        func ink(index: Int, x: Int, y: Int) -> Bool {
            guard abs(x) <= 11, abs(y) <= 11 else { return false }
            if index == 0 {
                let house = abs(x) <= min(10, y + 12) && y <= 10
                let door = abs(x) <= 3 && y >= 3
                let hollow = abs(x) <= min(8, y + 9) && y <= 8 && (abs(x) > 5 || y < 1)
                return house && !door && (homeSelected || !hollow)
            }
            guard video(x, y) else { return false }
            let play = (-3...4).contains(x) && 2 * abs(y) <= 5 - x
            if !homeSelected { return !play }
            let hollow = video(x - 2, y) && video(x + 2, y) && video(x, y - 2) && video(x, y + 2)
            return !hollow || play
        }
    }

    // Exercise the same pixel path as the camera-free capture callback, with
    // different icon counts, outlines, badges and a top separator.
    private static func image(count: Int, dark: Bool, controls: Int, labeled: String,
                              offset: Int = 0, visibleTabs: Set<Int>? = nil, competing: Bool = false,
                              actions: Bool = false, checkLabels: Bool = false, videoTabs: VideoTabs? = nil,
                              read: ((FeedRegions.Band) -> [String])? = nil) -> BarSample {
        let w = 375, h = 812
        let bounds = CGRect(x: 0, y: 0, width: w, height: h)
        let centerY = h - (videoTabs == nil ? 58 : 60)
        let regions = FeedRegions.read(width: w, height: h, bounds: bounds, checkYouTubeLabels: checkLabels) { x, y in
            if y >= h - 96 {
                if competing && abs(y - (h - 22)) <= 8 && abs(x % 90 - 59) <= 8 {
                    return dark ? 246 : 15
                }
                let index = min(count - 1, x * count / w)
                let dx = x - ((2 * index + 1) * w / (2 * count)), dy = y - centerY
                let r = max(abs(dx), abs(dy))
                let icon: Bool
                if let videoTabs, index == 0 || index == videoTabs.videoIndex {
                    icon = videoTabs.ink(index: index, x: dx, y: dy)
                }
                else { icon = r <= 11 && (index == 1 || r > 8) }
                let badge = videoTabs == nil && (11...15).contains(dx) && (-17 ... -13).contains(dy)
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

    private static func checkSelectedTab(_ app: FeedTarget, count: Int, dark: Bool) {
        let context = "\(app.rawValue), \(count) tabs, dark=\(dark)"
        func frame(home: Bool, title: String = "", controls: Int = 3, offset: Int = 0) -> BarSample {
            let sample = image(count: count, dark: dark, controls: controls, labeled: title, offset: offset,
                               videoTabs: VideoTabs(app: app, homeSelected: home))
            precondition(sample.tabs.count == count && sample.rail.count == controls, "Malformed fixture: \(context)")
            return sample
        }
        let feed = frame(home: false)
        let home = frame(home: true, controls: 4)
        let shelf = frame(home: true, title: app.feed, controls: 4)
        precondition(feed.titles.isEmpty && shelf.titles == [app])
        var cold = BarWatch(app: app)
        precondition(cold.receive(feed) == .watching)
        precondition(cold.receive(feed) == .interrupt, "Missed untitled feed at launch: \(context)")
        var changedTitle = BarWatch(app: app)
        let forYou = frame(home: false, title: "For you")
        precondition(changedTitle.receive(forYou) == .watching)
        precondition(changedTitle.receive(forYou) == .interrupt)
        var wrongApp = BarWatch(app: app == .instagram ? .youtube : .instagram)
        for _ in 0..<3 { precondition(wrongApp.receive(feed) != .interrupt) }
        var coldHome = BarWatch(app: app)
        for _ in 0..<3 { precondition(coldHome.receive(shelf) == .watching, "Home blocked at launch: \(context)") }
        let partialShelf = image(count: count, dark: dark, controls: 4, labeled: app.feed,
                                 visibleTabs: [0, count - 1], videoTabs: VideoTabs(app: app, homeSelected: true))
        for _ in 0..<3 { precondition(coldHome.receive(partialShelf) == .watching) }
        if app == .instagram && count == 5 {
            let alternate = image(count: count, dark: dark, controls: 4, labeled: "",
                                  videoTabs: VideoTabs(app: app, homeSelected: false, videoIndex: 3))
            var later = BarWatch(app: app)
            precondition(later.receive(alternate) == .watching)
            precondition(later.receive(alternate) == .interrupt)
        }

        // The same rail can appear on Home beside a named shelf. The selected
        // Home tab must also break a pending match from the preceding video.
        var watch = BarWatch(app: app)
        for sample in [home, home, shelf, shelf, feed, shelf, feed, home] {
            precondition(watch.receive(sample) == .watching, "Home triggered or lost tracking: \(context)")
        }
        let weak = frame(home: false, controls: 2)
        for sample in [feed, weak, weak, feed] {
            precondition(watch.receive(sample) == .watching, "Partial rail triggered: \(context)")
        }
        for offset in [18, 36, 54] {
            let moving = frame(home: false, offset: offset)
            precondition(watch.receive(moving) == .watching, "Moving rail triggered: \(context)")
        }
        precondition(watch.receive(frame(home: false, offset: 56)) == .interrupt,
                     "Stationary rail with minor jitter missed: \(context)")

        // A filled second square surrounded by outlined squares is not a video tab.
        let generic = image(count: count, dark: dark, controls: 4, labeled: "")
        var unrelated = BarWatch(app: app)
        for _ in 0..<4 { precondition(unrelated.receive(generic) == .watching, "Generic row triggered: \(context)") }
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

    private static func checkHiddenYouTubeBar() {
        let home = image(count: 4, dark: true, controls: 0, labeled: "",
                         videoTabs: VideoTabs(app: .youtube, homeSelected: true))
        let hidden = BarSample(tabs: [], rail: [], titles: [])
        let start = ContinuousClock.now
        var watch = BarWatch(app: .youtube)
        precondition(watch.receive(home, at: start) == .watching)
        // A paused preview can generate three high-contrast shapes. Stable
        // positions alone don't make them a replacement navigation bar.
        let preview = BarSample(tabs: [18, 234, 310].map { .init(center: $0, mask: 0xff) },
                                rail: [], titles: [])
        var previewWatch = watch
        for _ in 0..<4 { precondition(previewWatch.receive(preview, at: start) == .waiting) }
        precondition(previewWatch.receive(home, at: start.advanced(by: .seconds(4))) == .watching)
        var threeTabs = watch
        let replacement = image(count: 3, dark: false, controls: 0, labeled: "")
        for _ in 0..<2 { precondition(threeTabs.receive(replacement, at: start) == .waiting) }
        precondition(threeTabs.receive(replacement, at: start) == .lost)
        // A long upward scroll can hide the entire bar for several seconds.
        // The frame counter and the idle watchdog must agree about the deadline.
        for i in 1...20 {
            let t = start.advanced(by: .milliseconds(335 * i))
            precondition(watch.receive(hidden, at: t) == .waiting && !watch.lostControls(at: t))
        }
        var expired = watch
        let end = start.advanced(by: .milliseconds(8335))
        precondition(expired.lostControls(at: end))
        precondition(expired.receive(home, at: end) == .lost)
        precondition(watch.receive(home, at: start.advanced(by: .seconds(7))) == .watching)
        precondition(!watch.lostControls(at: end))
        let otherApp = image(count: 5, dark: true, controls: 0, labeled: "")
        for _ in 0..<2 { precondition(watch.receive(otherApp, at: end) == .waiting) }
        precondition(watch.receive(otherApp, at: end) == .lost)

        var unknown = BarWatch(app: .youtube)
        precondition(unknown.receive(hidden, at: start) == .waiting)
        precondition(unknown.lostControls(at: start.advanced(by: .seconds(2))))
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
