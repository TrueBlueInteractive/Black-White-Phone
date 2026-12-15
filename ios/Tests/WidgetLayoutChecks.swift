/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import AppKit
import SwiftUI
import Vision

@main
struct WidgetLayoutChecks {
    @MainActor
    static func main() throws {
        NSApplication.shared.setActivationPolicy(.prohibited)
        let names = ["ALPHA", "BRAVO", "CHARLIE", "DELTA", "ECHO", "FOXTROT", "GOLF", "HOTEL", "OSCAR", "TANGO", "ROMEO", "SIERRA"]
        let favorites = names.map { Favorite(name: $0, method: .shortcut, destination: $0)! }
        try check("short", favorites: favorites, height: 200, fontSize: 17,
                  present: Array(names.prefix(4)), absent: Array(names.dropFirst(4)))
        try check("large-font", favorites: favorites, height: 200, fontSize: 40,
                  present: Array(names.prefix(3)), absent: Array(names.dropFirst(3)))
        try check("tall", favorites: favorites, height: 480, fontSize: 17,
                  present: Array(names.prefix(10)), absent: Array(names.dropFirst(10)))

        let wrapped = Favorite(name: Array(repeating: "ALPHA", count: 6).joined(separator: " "),
                               method: .shortcut, destination: "ALPHA")!
        try check("wrapped", favorites: [wrapped] + Array(favorites.dropFirst()), height: 170, fontSize: 17,
                  present: ["ALPHA", "BRAVO", "CHARLIE"], absent: Array(names.dropFirst(3)))
        try check("empty", favorites: [], height: 136, fontSize: 17,
                  present: ["ADD FAVORITES"], absent: names)
        let oversized = Favorite(name: Array(repeating: "ALPHA", count: 100).joined(separator: "\n"),
                                 method: .shortcut, destination: "ALPHA")!
        try check("fallback", favorites: [oversized], height: 136, fontSize: 17,
                  present: ["OPEN FAVORITES"], absent: ["ALPHA"])
        print("Widget layout render checks passed")
    }

    @MainActor
    private static func check(
        _ name: String, favorites: [Favorite], height: CGFloat, fontSize: CGFloat,
        present: [String], absent: [String]
    ) throws {
        let content = FittingFavorites(favorites: favorites)
            .font(.system(size: fontSize, weight: .medium))
            .foregroundStyle(.black)
            .tint(.black)
            .frame(width: 280, height: height)
            .background(.white)
        let host = NSHostingView(rootView: content)
        let window = NSWindow(contentRect: NSRect(x: -10000, y: -10000, width: 280, height: height),
                              styleMask: .borderless, backing: .buffered, defer: false)
        window.isReleasedWhenClosed = false
        window.appearance = NSAppearance(named: .aqua)
        window.contentView = host
        window.orderFront(nil)
        defer { window.close() }
        host.layoutSubtreeIfNeeded()
        window.displayIfNeeded()
        RunLoop.current.run(until: Date(timeIntervalSinceNow: 0.1))
        guard let bitmap = host.bitmapImageRepForCachingDisplay(in: host.bounds) else {
            throw CheckError.failed("\(name) produced no bitmap")
        }
        host.cacheDisplay(in: host.bounds, to: bitmap)
        guard let image = bitmap.cgImage else { throw CheckError.failed("\(name) produced no image") }

        if let directory = CommandLine.arguments.dropFirst().first {
            let folder = URL(fileURLWithPath: directory, isDirectory: true)
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            guard let png = NSBitmapImageRep(cgImage: image).representation(using: .png, properties: [:]) else {
                throw CheckError.failed("\(name) produced no PNG")
            }
            try png.write(to: folder.appendingPathComponent("\(name).png"))
        }

        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.recognitionLanguages = ["en-US"]
        request.usesLanguageCorrection = false
        try VNImageRequestHandler(cgImage: image, options: [:]).perform([request])
        let text = (request.results ?? []).compactMap { $0.topCandidates(1).first?.string }
            .joined(separator: " ").uppercased()
        guard present.allSatisfy({ text.contains($0) }), absent.allSatisfy({ !text.contains($0) }) else {
            throw CheckError.failed("\(name) rendered unexpected text: \(text)")
        }
        print("\(name) passed: \(text)")
    }

    private enum CheckError: Error {
        case failed(String)
    }
}
