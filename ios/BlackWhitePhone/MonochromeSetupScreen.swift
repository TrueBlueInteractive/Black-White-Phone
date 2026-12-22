/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import Photos
import SwiftUI
import UIKit

struct MonochromeSetupScreen: View {
    @Environment(\.openURL) private var openURL
    @Environment(\.scenePhase) private var scenePhase
    @State private var grayscaleEnabled = UIAccessibility.isGrayscaleEnabled
    @State private var wallpaperStatus: String?
    @State private var isSavingWallpaper = false
    @State private var photosDenied = false

    var body: some View {
        BWPage(title: "Black & white iPhone") {
            BWCopy("Choose a wallpaper, simplify your icons or use grayscale across your iPhone. Each step is optional.", size: 14)

            BWSection("1. Black wallpaper")
            wallpaperPreview
            BWAction(isSavingWallpaper ? "Saving…" : "Save black wallpaper to Photos", primary: true) {
                saveBlackWallpaper()
            }
            .disabled(isSavingWallpaper)

            if let wallpaperStatus {
                BWCopy(wallpaperStatus, size: 13)
            }
            if photosDenied, let settings = URL(string: UIApplication.openSettingsURLString) {
                BWRow("Open app settings") { openURL(settings) }
            }

            BWDivider()

            BWSection("2. Monochrome Home Screen")
            if #available(iOS 18, *) {
                BWCopy("Hold an empty spot on your Home Screen → \(editLabel) → Customize. Choose Tinted and slide the color bar to white or gray. Choose Large to hide app names.", size: 14)
            } else {
                BWCopy("Choose Dark appearance in Settings → Display & Brightness so apps match your black wallpaper.", size: 14)
            }
            BWCopy("Keep new downloads off your Home Screen in Settings → Home Screen & App Library → App Library Only.", size: 14)

            BWDivider()

            BWSection("3. Grayscale everything")
            HStack {
                Text("Grayscale")
                    .font(.body)
                Spacer()
                Text(grayscaleEnabled ? "On" : "Off")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(grayscaleEnabled ? BWPalette.ink : BWPalette.muted)
            }
            .padding(8)
            .frame(minHeight: 48)
            .accessibilityElement(children: .ignore)
            .accessibilityIdentifier("grayscaleStatus")
            .accessibilityLabel("Grayscale")
            .accessibilityValue(grayscaleEnabled ? "On" : "Off")

            BWCopy("Open Settings → Accessibility → Display & Text Size → Color Filters. Turn on Color Filters and choose Grayscale.", size: 14)
            BWCopy("Select Color Filters under Settings → Accessibility → Accessibility Shortcut. Triple-click the side button or Home button to switch grayscale on or off.", size: 14)

        }
        .onChange(of: scenePhase, initial: true) { _, _ in
            grayscaleEnabled = UIAccessibility.isGrayscaleEnabled
        }
        .onReceive(NotificationCenter.default.publisher(for: UIAccessibility.grayscaleStatusDidChangeNotification)) { _ in
            grayscaleEnabled = UIAccessibility.isGrayscaleEnabled
        }
    }

    private var editLabel: String {
        if #available(iOS 27, *) { return "the brush at the top left" }
        return "Edit"
    }

    private var wallpaperPreview: some View {
        VStack(spacing: 6) {
            Text("9:41")
                .font(.system(size: 38, weight: .light))
                .monospacedDigit()
                .foregroundStyle(BWPalette.ink)
            Text("Pure black · #000000")
                .font(.system(size: 12))
                .foregroundStyle(BWPalette.muted)
        }
        .frame(maxWidth: .infinity)
        .frame(height: 128)
        .background(Color.black, in: RoundedRectangle(cornerRadius: 16))
        .overlay {
            RoundedRectangle(cornerRadius: 16)
                .strokeBorder(BWPalette.stroke, lineWidth: 1)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 8)
        .environment(\.colorScheme, .dark)
        .accessibilityHidden(true)
    }

    private func saveBlackWallpaper() {
        guard !isSavingWallpaper else { return }
        isSavingWallpaper = true
        wallpaperStatus = nil
        photosDenied = false

        Task { @MainActor in
            defer { isSavingWallpaper = false }
            let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
            guard status == .authorized || status == .limited else {
                photosDenied = true
                wallpaperStatus = "Allow Photos access to save the wallpaper, or pick solid black under Settings → Wallpaper → Color."
                return
            }

            let image = Self.makeSolidBlackWallpaper()
            do {
                try await PHPhotoLibrary.shared().performChanges {
                    PHAssetCreationRequest.creationRequestForAsset(from: image)
                }
                wallpaperStatus = "Saved to Photos. Set it in Settings → Wallpaper → Add New Wallpaper → Photos."
                UIAccessibility.post(notification: .announcement, argument: wallpaperStatus)
            } catch {
                wallpaperStatus = "Couldn’t save the wallpaper. You can also choose solid black in Settings → Wallpaper → Color."
            }
        }
    }

    private static func makeSolidBlackWallpaper() -> UIImage {
        let size = CGSize(width: 1290, height: 2796)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        return UIGraphicsImageRenderer(size: size, format: format).image { context in
            UIColor.black.setFill()
            context.fill(CGRect(origin: .zero, size: size))
        }
    }
}
