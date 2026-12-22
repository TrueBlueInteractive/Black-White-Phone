/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import AppIntents
import Foundation
import SwiftUI
import WidgetKit

@main
struct BlackWhiteWidgets: WidgetBundle {
    var body: some Widget {
        FavoritesWidget()
        FocusSwitchWidget()
        if #available(iOS 18.0, *) {
            FocusControlWidget()
        }
    }
}

struct FocusSwitchWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: FocusSwitchKind.widget, provider: FocusSwitchProvider()) { entry in
            FocusSwitchWidgetView(snapshot: entry.snapshot)
        }
        .configurationDisplayName("Focus Switch")
        .description("Block your chosen distracting apps in one tap.")
        .supportedFamilies([.systemSmall, .accessoryCircular, .accessoryRectangular])
    }
}

@available(iOS 18.0, *)
struct FocusControlWidget: ControlWidget {
    var body: some ControlWidgetConfiguration {
        StaticControlConfiguration(kind: FocusSwitchKind.control, provider: Provider()) { isOn in
            ControlWidgetToggle(
                "Focus",
                isOn: isOn,
                action: SetFocusSwitchIntent()
            ) { active in
                Label(active ? "On" : "Off", systemImage: active ? "moon.fill" : "moon")
            }
        }
        .displayName("Focus Switch")
        .description("Toggle Black&White Phone’s Focus switch from Control Center or the Lock Screen.")
    }

    struct Provider: ControlValueProvider {
        var previewValue: Bool { false }

        func currentValue() async throws -> Bool {
            FocusSwitchStatusStore.load().enabled
        }
    }
}

private struct FocusSwitchEntry: TimelineEntry {
    let date = Date()
    let snapshot: FocusSwitchSnapshot
}

private struct FocusSwitchProvider: TimelineProvider {
    private static let previewSnapshot = FocusSwitchSnapshot(
        enabled: false,
        itemCount: 4,
        summary: "4 apps",
        needsSelection: false,
        authorized: true
    )

    func placeholder(in context: Context) -> FocusSwitchEntry {
        FocusSwitchEntry(snapshot: Self.previewSnapshot)
    }

    func getSnapshot(in context: Context, completion: @escaping (FocusSwitchEntry) -> Void) {
        let snapshot = context.isPreview ? Self.previewSnapshot : FocusSwitchStatusStore.load()
        completion(FocusSwitchEntry(snapshot: snapshot))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<FocusSwitchEntry>) -> Void) {
        completion(Timeline(entries: [FocusSwitchEntry(snapshot: FocusSwitchStatusStore.load())], policy: .never))
    }
}

private struct FocusSwitchWidgetView: View {
    @Environment(\.widgetFamily) private var family
    let snapshot: FocusSwitchSnapshot
    private let setupURL = URL(string: "blackwhitephone://focus")!

    var body: some View {
        switch family {
        case .accessoryCircular:
            interactiveContainer {
                ZStack {
                    AccessoryWidgetBackground()
                    Image(systemName: snapshot.enabled ? "moon.fill" : "moon")
                        .font(.system(size: 20, weight: .medium))
                }
                .accessibilityLabel("Focus switch")
                .accessibilityValue(accessibilityState)
            }
            .containerBackground(for: .widget) { Color.clear }

        case .accessoryRectangular:
            interactiveContainer {
                HStack(spacing: 10) {
                    Image(systemName: snapshot.enabled ? "moon.fill" : "moon")
                        .font(.system(size: 18, weight: .medium))
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Focus")
                            .font(.headline)
                        Text(compactSubtitle)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityElement(children: .combine)
                .accessibilityLabel("Focus switch")
                .accessibilityValue(accessibilityState)
            }
            .containerBackground(for: .widget) { Color.clear }

        default:
            interactiveContainer {
                VStack(alignment: .leading, spacing: 0) {
                    verticalSwitch(isOn: snapshot.enabled)
                    Spacer(minLength: 8)
                    Text("Focus")
                        .font(.system(size: 20, weight: .medium))
                        .foregroundStyle(.white)
                    Text(homeSubtitle)
                        .font(.system(size: 13))
                        .foregroundStyle(.white.opacity(0.68))
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .padding(2)
                .accessibilityElement(children: .combine)
                .accessibilityLabel("Focus switch")
                .accessibilityValue(accessibilityState)
            }
            .containerBackground(for: .widget) { Color.black }
        }
    }

    @ViewBuilder
    private func interactiveContainer<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        if snapshot.isReady {
            Group {
                #if compiler(>=6.4)
                if #available(iOS 27.0, *) {
                    Button(intent: ToggleFocusSwitchIntent()) { content() }
                } else {
                    Button(intent: OpenAndToggleFocusIntent()) { content() }
                }
                #else
                Button(intent: OpenAndToggleFocusIntent()) { content() }
                #endif
            }
            .buttonStyle(.plain)
        } else {
            content()
                .widgetURL(setupURL)
        }
    }

    // Echoes Android's vertical monochrome Home screen Focus switch.
    private func verticalSwitch(isOn: Bool) -> some View {
        Capsule()
            .fill(isOn ? Color.white : Color.clear)
            .overlay {
                Capsule().strokeBorder(isOn ? Color.clear : Color.white.opacity(0.68), lineWidth: 1.5)
            }
            .overlay(alignment: isOn ? .top : .bottom) {
                Circle()
                    .fill(isOn ? Color.black : Color.white)
                    .frame(width: 20, height: 20)
                    .padding(5)
            }
            .frame(width: 30, height: 52)
    }

    private var homeSubtitle: String {
        if !snapshot.isReady { return "Tap to set up" }
        if snapshot.enabled { return "On · \(snapshot.summary)" }
        return "Off · \(snapshot.summary)"
    }

    private var compactSubtitle: String {
        if !snapshot.isReady { return "Set up" }
        return snapshot.enabled ? "On" : "Off"
    }

    private var accessibilityState: String {
        if !snapshot.isReady { return "Not set up" }
        return snapshot.enabled ? "On, blocking \(snapshot.summary)" : "Off"
    }
}

struct FavoritesWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: FavoriteStore.widgetKind, provider: FavoriteProvider()) { entry in
            FavoriteRows(entry: entry)
        }
        .configurationDisplayName("Favorites")
        .description("Your favorite apps as plain names. Tap one to open it.")
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

private struct FavoriteRows: View {
    @ScaledMetric(relativeTo: .body) private var nameSize = 18.0

    let entry: FavoriteEntry

    var body: some View {
        FittingFavorites(favorites: entry.favorites)
            .font(.system(size: nameSize, weight: .regular))
            .lineSpacing(nameSize * 0.2)
            .foregroundStyle(Color.white)
            .tint(Color.white)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
            .containerBackground(for: .widget) {
                Color.black
            }
    }
}

private struct FavoriteEntry: TimelineEntry {
    let date = Date()
    let favorites: [Favorite]
}

private struct FavoriteProvider: TimelineProvider {
    func placeholder(in context: Context) -> FavoriteEntry {
        FavoriteEntry(
            favorites: ["Maps", "Music", "Notes"].compactMap { Favorite(name: $0, method: .shortcut, destination: $0) }
        )
    }

    func getSnapshot(in context: Context, completion: @escaping (FavoriteEntry) -> Void) {
        completion(context.isPreview ? placeholder(in: context) : savedEntry())
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<FavoriteEntry>) -> Void) {
        completion(Timeline(entries: [savedEntry()], policy: .never))
    }

    private func savedEntry() -> FavoriteEntry {
        FavoriteEntry(favorites: (try? FavoriteStore.load().filter(\.isOnHome)) ?? [])
    }
}
