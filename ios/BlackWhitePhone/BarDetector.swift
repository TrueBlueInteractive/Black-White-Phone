/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Foundation

// Only these three regions can be copied out of a display buffer. Vision gets
// up to two pixels per point. Geometry uses one sample per point.
struct FeedRegions: Sendable {
    struct Band: Sendable {
        let width: Int
        let height: Int
        let pixels: [UInt8]
    }
    let title: Band
    let controls: Band
    let navigation: Band
    let navigationLabels: Band?

    // Both 8-bit and high-byte 10-bit video-range buffers encode black
    // and white at 16 and 235. Match the full-range thresholds used for RGB.
    static func expandVideoLuma(_ value: UInt8) -> UInt8 {
        UInt8(clamping: ((Int(value) - 16) * 255 + 109) / 219)
    }

    static func read(width: Int, height: Int, bounds: CGRect, checkYouTubeLabels: Bool = false,
                     pixel: (Int, Int) -> UInt8) -> Self? {
        guard bounds.origin == .zero, (300...600).contains(bounds.width),
              (520...1250).contains(bounds.height), bounds.height > bounds.width,
              (300...4096).contains(width), (width...8192).contains(height),
              abs(Double(width) * Double(bounds.height / bounds.width) - Double(height)) <= 2
        else { return nil }
        let w = Int(bounds.width), h = Int(bounds.height)
        let scale = min(2, width / w, height / h)
        guard scale >= 1 else { return nil }

        func band(_ xs: Range<Int>, _ ys: Range<Int>, _ resolution: Int = 1) -> Band {
            let count = xs.count * ys.count * resolution * resolution
            var data = [UInt8]()
            data.reserveCapacity(count)
            for row in (ys.lowerBound * resolution)..<(ys.upperBound * resolution) {
                let y = row * height / (h * resolution)
                for col in (xs.lowerBound * resolution)..<(xs.upperBound * resolution) {
                    data.append(pixel(col * width / (w * resolution), y))
                }
            }
            return Band(width: xs.count * resolution, height: ys.count * resolution, pixels: data)
        }
        return FeedRegions(title: band(0..<w, 28..<124, scale),
                           controls: band((w - 66)..<w, (h / 4)..<(h - 70)),
                           navigation: band(0..<w, (h - 104)..<(h - 8)),
                           navigationLabels: checkYouTubeLabels ? band(0..<w, (h - 72)..<(h - 8), scale) : nil)
    }
}

private extension FeedRegions.Band {
    func columns(_ range: Range<Int>, step: Int = 1) -> Self {
        var data: [UInt8] = []
        data.reserveCapacity(range.count * height / (step * step))
        for y in stride(from: 0, to: height, by: step) {
            for x in stride(from: range.lowerBound, to: range.upperBound, by: step) {
                data.append(pixels[y * width + x])
            }
        }
        return Self(width: (range.count + step - 1) / step, height: (height + step - 1) / step, pixels: data)
    }

    struct Component {
        let x: Int
        let y: Int
        let mask: UInt64
        let w: Int
        let h: Int
        let inkCount: Int

        // The small mask preserves the silhouette but can fill in the play
        // triangle. Measure the fill and the central cutout at point resolution.
        func glyph(in ink: [Bool], stride: Int) -> BarSample.Glyph {
            guard (15...34).contains(w), (16...34).contains(h) else { return .other }
            let top = Int(mask & 0xff), bottom = Int(mask >> 56)
            let fill = inkCount * 100 / (w * h)
            // A pitched roof above two sides and a central doorway.
            let doorway = !ink[(y + h / 2 - 2) * stride + x]
            if doorway, top & 0x81 == 0, top & 0x18 == 0x18, bottom & 0x66 == 0x66 {
                return .house(filled: fill >= 54)
            }
            // The two lobes of Shorts lean in opposite directions.
            let shorts = w <= h && top & 0x03 == 0 && top & 0xc0 != 0 &&
                bottom & 0xc0 == 0 && bottom & 0x03 != 0
            let rounded = top & 0x7e == 0x7e && bottom & 0x7e == 0x7e
            guard shorts || rounded else { return .other }
            let app: FeedTarget = shorts ? .youtube : .instagram
            guard fill >= (shorts ? 58 : 70) else { return .video(app, filled: false) }
            var hole = 0
            for row in (y - 2)...(y + 2) {
                for col in (x - 2)...(x + 2) where !ink[row * stride + col] { hole += 1 }
            }
            return hole >= 7 ? .video(app, filled: true) : .other
        }
    }

    // Keep compact, high-contrast shapes. Text, separators, the home
    // indicator, flat backgrounds and large regions of video are rejected.
    func shapes(_ foreground: [Bool]) -> [Component] {
        var remaining = foreground
        var found: [Component] = []
        var queue: [Int] = []
        for seed in remaining.indices where remaining[seed] {
            var left = width, right = 0, top = height, bottom = 0
            remaining[seed] = false
            queue.removeAll(keepingCapacity: true)
            queue.append(seed)
            var cursor = 0
            while cursor < queue.count {
                let p = queue[cursor]
                cursor += 1
                let x = p % width, y = p / width
                left = min(x, left)
                right = max(x, right)
                top = min(y, top)
                bottom = max(y, bottom)
                // The caller always leaves a one-pixel empty border.
                for dy in -1...1 {
                    for dx in -1...1 {
                        let neighbor = p + dy * width + dx
                        if remaining[neighbor] {
                            remaining[neighbor] = false
                            queue.append(neighbor)
                        }
                    }
                }
            }
            let w = right - left + 1, h = bottom - top + 1
            guard (12...44).contains(w), (12...44).contains(h),
                  max(w, h) <= min(w, h) * 2, queue.count >= 35 else { continue }
            var mask: UInt64 = 0
            for point in queue {
                let x = (point % width - left) * 8 / w
                let y = (point / width - top) * 8 / h
                mask |= 1 << (y * 8 + x)
            }
            found.append(Component(x: (left + right) / 2, y: (top + bottom) / 2, mask: mask,
                                   w: w, h: h, inkCount: queue.count))
        }
        return found
    }

    func tabRows(minimumSpan: Int = 72) -> [[BarSample.Icon]] {
        var ink = [Bool](repeating: false, count: pixels.count)
        for y in 1..<(height - 1) {
            let start = y * width
            let samples = stride(from: 2, to: width, by: 9).map { Int(pixels[start + $0]) }.sorted()
            let background = samples[samples.count / 2]
            for x in 1..<(width - 1) {
                ink[start + x] = abs(Int(pixels[start + x]) - background) >= 44
            }
        }
        let icons = shapes(ink).sorted { $0.x < $1.x }
        var rows: [[BarSample.Icon]] = []
        var seen = Set<Int>()
        for icon in icons where seen.insert(icon.y).inserted {
            var row: [BarSample.Icon] = []
            for other in icons where abs(icon.y - other.y) <= 8 {
                if let last = row.last, other.x - last.center < 38 { continue }
                row.append(.init(center: other.x, mask: other.mask,
                                 glyph: other.glyph(in: ink, stride: width)))
            }
            // Partially obscured bars can sit beside a larger, unrelated row
            // during scrolling. Compare each plausible row independently.
            guard (2...6).contains(row.count), row.spans(minimumSpan), !rows.contains(row) else { continue }
            rows.append(row)
        }
        return rows.sorted { $0.count > $1.count }
    }

    func controlRail() -> [BarSample.Control] {
        var best: [BarSample.Control] = []
        // White overlaid video controls on a changing background.
        // On very bright video, separate the white outline from the image
        // behind it before giving up on a partly visible rail.
        for threshold: UInt8 in [228, 198, 246] {
            if threshold == 246 && best.count >= 3 { break }
            var ink = [Bool](repeating: false, count: pixels.count)
            for y in 1..<(height - 1) {
                for x in 1..<(width - 1) {
                    let p = y * width + x
                    ink[p] = pixels[p] >= threshold
                }
            }
            let shapes = shapes(ink).filter { (14...48).contains($0.x) }.sorted { $0.y < $1.y }
            for first in shapes {
                var row = [BarSample.Control(x: first.x, y: first.y)]
                var previous = first.y
                for other in shapes where abs(other.x - first.x) <= 7 {
                    let distance = other.y - previous
                    if distance > 102 { break }
                    if distance < 35 { continue }
                    previous = other.y
                    row.append(.init(x: other.x, y: other.y))
                }
                if row.count > best.count { best = row }
            }
        }
        return best
    }
}

private extension Array where Element == BarSample.Icon {
    func spans(_ points: Int) -> Bool {
        guard let first, let last else { return false }
        return last.center - first.center >= points
    }

    // Text and video can create a few persistent components with large
    // gaps. Require roughly even spacing before treating them as a new app.
    var hasTabSpacing: Bool {
        guard count >= 3, let first, let last else { return false }
        let step = (last.center - first.center) / (count - 1)
        return zip(self, dropFirst()).allSatisfy { left, right in
            abs(right.center - left.center - step) <= step / 3
        }
    }
}

// Neither the screen regions nor the recognized text leave the per-frame
// analysis. Only tab shapes and control positions survive into the next sample.
struct BarSample: Sendable {
    enum Glyph: Equatable, Sendable {
        case house(filled: Bool)
        case video(FeedTarget, filled: Bool)
        case other
    }

    struct Icon: Sendable, Equatable {
        let center: Int
        let mask: UInt64
        var glyph: Glyph = .other
    }
    struct Control: Sendable {
        let x: Int
        let y: Int
    }
    let tabs: [Icon]
    let rail: [Control]
    let titles: Set<FeedTarget>
    private let rows: [[Icon]]
    fileprivate let canSeed: Bool
    fileprivate let youTubeNavigation: Bool
    enum Selection: Equatable { case home, video, unknown }

    // Never infer selection from ordinal position alone. Retain the matching
    // row, since a floating toolbar can overlap a wider row of reaction icons.
    func navigation(for app: FeedTarget) -> (selection: Selection, row: [Icon]) {
        guard app == .instagram || app == .youtube else { return (.unknown, []) }
        for row in rows where row.count >= 3 && row.spans(displayWidth / 2) {
            for index in 0..<(row.count - 2) where row[index].center < displayWidth / 5 {
                guard case let .house(home) = row[index].glyph else { continue }
                // Instagram also places Reels farther along the bar. Exclude
                // the trailing profile button and require the play cutout.
                for icon in row.dropLast().dropFirst(index + 1) {
                    if app == .youtube && icon.center >= displayWidth * 45 / 100 { break }
                    guard case let .video(target, selected) = icon.glyph,
                          target == app, selected != home else { continue }
                    return (home ? .home : .video, row)
                }
            }
        }
        return (.unknown, [])
    }

    private let displayWidth: Int

    fileprivate var showsHome: Bool {
        rows.contains { row in
            row.contains { $0.center < displayWidth / 5 && $0.glyph == .house(filled: true) }
        }
    }

    private init(rows: [[Icon]], width: Int, rail: [Control], titles: Set<FeedTarget>, youTubeNavigation: Bool) {
        let full = rows.first { $0.count >= 3 && $0.spans(width / 2) }
        self.rows = rows
        self.displayWidth = width
        self.tabs = full ?? rows.first ?? []
        self.canSeed = full != nil
        self.rail = rail
        self.titles = titles
        self.youTubeNavigation = youTubeNavigation
    }

    static func analyze(_ regions: FeedRegions, checkYouTubeLabels: Bool = false,
                        recognize: (FeedRegions.Band) -> [String]) -> Self {
        let rows = regions.navigation.tabRows()
        let width = regions.navigation.width
        let rail = regions.controls.controlRail()
        let titles = rail.count >= 3 ? headings(recognize(regions.title)) : []
        let clearBar = rows.count == 1 && rows[0].count >= 4 && rows[0].spans(width / 2)
        let youtube = checkYouTubeLabels && !clearBar && titles.isEmpty &&
            hasYouTubeNavigation(regions, hasIcons: !rows.isEmpty, recognize: recognize)
        return Self(rows: rows, width: width, rail: rail, titles: titles, youTubeNavigation: youtube)
    }

    // The Shorts tab is visible on Home. Its text must never reach headings().
    // Check labels only on the occasional YouTube frame requested by capture.
    private static func hasYouTubeNavigation(_ regions: FeedRegions, hasIcons: Bool,
                                             recognize: (FeedRegions.Band) -> [String]) -> Bool {
        guard let band = regions.navigationLabels else { return false }
        let names = ["home": 0, "start": 0, "shorts": 1, "subscriptions": 2, "abonnementen": 2,
                     "you": 3, "jij": 3, "je": 3, "library": 3, "bibliotheek": 3]
        var labels = Set<Int>()
        for line in recognize(band) {
            let words = line.lowercased().split { !$0.isLetter && !$0.isNumber }
            let matches = words.compactMap { names[String($0)] }
            if matches.count == words.count { labels.formUnion(matches) }
        }
        if labels.count >= 3 { return true }

        // Home may show its wordmark before all the tabs appear. Require
        // supporting navigation evidence or aligned buttons opposite the logo.
        let title = regions.title
        if !hasIcons && labels.count < 2 {
            let scale = title.width / regions.navigation.width
            let actions = title.columns((title.width / 2)..<title.width, step: scale)
            guard !actions.tabRows(minimumSpan: 38).isEmpty else { return false }
        }
        return recognize(title.columns(0..<(title.width * 45 / 100))).contains {
            $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == "youtube"
        }
    }

    static func headings(_ observations: [String]) -> Set<FeedTarget> {
        var titles = Set<FeedTarget>()
        for line in observations {
            // Feed names can appear in captions, search results and shelves.
            // Only admit stand-alone headings and known adjacent tab labels.
            let text = line.lowercased().split { !$0.isLetter && !$0.isNumber }.joined(separator: " ")
            switch text {
            case "reels", "reels friends", "reels vrienden", "reels following": titles.insert(.instagram)
            case "shorts": titles.insert(.youtube)
            case "spotlight": titles.insert(.snapchat)
            case "for you", "following", "following for you", "friends following for you",
                 "voor jou", "volgend", "volgend voor jou", "für dich", "pour toi", "para ti",
                 "per te", "para você": titles.insert(.tiktok)
            default: break
            }
        }
        return titles
    }

    func agrees(with baseline: [Icon]) -> Bool {
        rows.contains { row in
            let matches = row.filter { icon in
                baseline.contains { other in
                    guard abs(other.center - icon.center) <= 7 else { return false }
                    let overlap = (other.mask & icon.mask).nonzeroBitCount
                    let union = (other.mask | icon.mask).nonzeroBitCount
                    return union > 0 && overlap * 100 >= union * 77
                }
            }
            return matches.spans(72)
        }
    }

    func hasStationaryControls(comparedTo previous: [Control]) -> Bool {
        // Controls are separated by at least 35 points. The small tolerance
        // permits sampling jitter without counting a scrolling stack of items.
        let matches = rail.filter { item in
            previous.contains { abs($0.x - item.x) <= 4 && abs($0.y - item.y) <= 5 }
        }
        return matches.count >= 3
    }

    #if targetEnvironment(simulator) || !os(iOS)
    init(tabs: [Icon], rail: [Control], titles: Set<FeedTarget>) {
        // The simulator fixtures use a 375-point display.
        self.init(rows: [tabs], width: 375, rail: rail, titles: titles, youTubeNavigation: false)
    }

    static func simulated(_ app: FeedTarget, isFeed: Bool) -> Self {
        let row = (0..<5).map { Icon(center: $0 * 75 + 37, mask: 0xff818181818181ff) }
        let rail = (0..<3).map { Control(x: 38, y: 200 + $0 * 65) }
        return Self(tabs: row, rail: isFeed ? rail : [], titles: isFeed ? [app] : [])
    }
    #endif
}

struct BarWatch {
    enum Event: Equatable { case waiting, watching, interrupt, lost }
    let app: FeedTarget
    private var baseline: [BarSample.Icon] = []
    private var firstRow: [BarSample.Icon] = []
    private var pendingRail: [BarSample.Control] = []
    private var pendingHeading = false
    private var misses = 0
    private var hardMisses = 0
    private var recognized = false
    private var youTubeHome = false
    private var differentBar: [BarSample.Icon] = []
    private var unmatchedSince: ContinuousClock.Instant?

    init(app: FeedTarget) { self.app = app }

    // YouTube hides both toolbars during a continuous Home scroll. Only a
    // positively identified Home bar earns the longer recovery window.
    func lostControls(at now: ContinuousClock.Instant = .now) -> Bool {
        guard let since = unmatchedSince else { return false }
        return since.duration(to: now) >= .seconds(youTubeHome ? 8 : 2)
    }

    mutating func receive(_ sample: BarSample?, at now: ContinuousClock.Instant = .now) -> Event {
        if lostControls(at: now) { return .lost }
        let event = evaluate(sample)
        if event == .waiting {
            if unmatchedSince == nil { unmatchedSince = now }
        } else {
            unmatchedSince = nil
        }
        return event
    }

    private mutating func evaluate(_ sample: BarSample?) -> Event {
        guard let sample else { return miss() }
        let (selection, row) = sample.navigation(for: app)
        if selection == .home {
            // Home can contain a Shorts/Reels shelf with its own heading.
            pendingRail = []
            baseline = row
            firstRow = []
            youTubeHome = app == .youtube
            return watching()
        }
        if selection == .video {
            youTubeHome = false
            baseline = row
            firstRow = []
        }
        let familiar = !baseline.isEmpty && sample.agrees(with: baseline)
        // "Following" and "For You" are also ordinary sections elsewhere.
        // They cannot override the known navigation of a different app.
        var titles = sample.titles
        // Even a partial bar can show Home is selected. Never use a shelf
        // heading as a fallback in that case.
        if (app == .instagram || app == .youtube) && selection == .unknown && sample.showsHome {
            pendingRail = []
            titles.remove(app)
        }
        if (familiar || selection == .video) && app != .tiktok { titles.remove(.tiktok) }
        let named = titles == [app] && sample.rail.count >= 3
        let selected = selection == .video && titles.isEmpty && sample.rail.count >= 3
        // A changing heading is common after entering the player. Require
        // stationary controls and corroboration on consecutive samples.
        let collapsed = pendingHeading && familiar && sample.titles.isEmpty && sample.rail.count >= 4
        if !pendingRail.isEmpty, named || selected || collapsed,
           sample.hasStationaryControls(comparedTo: pendingRail) {
            return .interrupt
        }
        pendingRail = []
        pendingHeading = named
        if named || selected {
            youTubeHome = false
            pendingRail = sample.rail
            return watching()
        }
        guard titles.isEmpty else { return miss() }
        if selection == .video { return watching() }
        if app == .youtube && sample.youTubeNavigation {
            if baseline.isEmpty && !sample.tabs.isEmpty { firstRow = sample.tabs }
            return watching()
        }
        if baseline.isEmpty {
            if !firstRow.isEmpty && sample.agrees(with: firstRow) {
                baseline = firstRow
                firstRow = []
            } else if sample.canSeed {
                // A launch animation may be the first row in the stream.
                let replacing = !firstRow.isEmpty
                firstRow = sample.tabs
                if replacing { return miss(obscured: true) }
            } else {
                return miss(obscured: true)
            }
        } else if !familiar {
            // Fleeting rows of reactions scroll through the toolbar area.
            // A stable replacement bar, even with three tabs, means we left.
            if youTubeHome {
                guard sample.canSeed && sample.tabs.hasTabSpacing else {
                    differentBar = []
                    return miss(obscured: true)
                }
                if !sample.agrees(with: differentBar) { hardMisses = 0 }
                differentBar = sample.tabs
            }
            return miss(obscured: !sample.canSeed)
        } else if sample.canSeed && !sample.showsHome {
            youTubeHome = false
        }
        return watching()
    }

    private mutating func watching() -> Event {
        differentBar = []
        recognized = true
        misses = 0
        hardMisses = 0
        return .watching
    }

    private mutating func miss(obscured: Bool = false) -> Event {
        pendingRail = []
        misses += 1
        hardMisses = obscured ? 0 : hardMisses + 1
        // Clearly different navigation still ends a visit after three frames.
        return (!youTubeHome && misses >= 7) || (recognized && hardMisses >= 3) ? .lost : .waiting
    }
}

#if canImport(Vision)
import Vision
import CoreML
import CoreGraphics

// Only titles and selected YouTube tab labels are eligible for OCR. Keep
// Vision on the CPU in the background. Never persist or log observations.
@available(iOS 17.0, macOS 14.0, *)
enum FeedTitleReader {
    static func read(_ title: FeedRegions.Band) -> [String] {
        guard let provider = CGDataProvider(data: Data(title.pixels) as CFData),
              let image = CGImage(width: title.width, height: title.height, bitsPerComponent: 8,
                                  bitsPerPixel: 8, bytesPerRow: title.width,
                                  space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGBitmapInfo(rawValue: 0),
                                  provider: provider, decode: nil, shouldInterpolate: false, intent: .defaultIntent)
        else { return [] }
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .fast
        request.usesLanguageCorrection = false
        request.minimumTextHeight = 0.095
        do {
            for (stage, devices) in try request.supportedComputeStageDevices {
                for case let .cpu(cpu) in devices {
                    request.setComputeDevice(.cpu(cpu), for: stage)
                    break
                }
            }
            try VNImageRequestHandler(cgImage: image, options: [:]).perform([request])
        } catch { return [] }
        return (request.results ?? []).compactMap { observation in
            guard let best = observation.topCandidates(1).first, best.confidence >= 0.40 else { return nil }
            return best.string
        }
    }
}
#endif
