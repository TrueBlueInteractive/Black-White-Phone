/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import SwiftUI
import UIKit

enum BWPalette {
    static let paper = Color(uiColor: UIColor { $0.userInterfaceStyle == .dark ? .black : .white })
    static let ink = Color(uiColor: UIColor { $0.userInterfaceStyle == .dark ? .white : .black })
    static let surface = ink.opacity(0.07)
    static let surfacePressed = ink.opacity(0.14)
    static let muted = ink.opacity(0.70)
    static let stroke = ink.opacity(0.18)
    static let divider = ink.opacity(0.12)
}

struct BWPage<Content: View>: View {
    @Environment(\.dismiss) private var dismiss
    private let title: String
    private let hideTitle: Bool
    private let content: Content
    @ScaledMetric(relativeTo: .title3) private var titleSize = 22.0

    init(title: String, hideTitle: Bool = false, @ViewBuilder content: () -> Content) {
        self.title = title
        self.hideTitle = hideTitle
        self.content = content()
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                Button { dismiss() } label: {
                    Image(systemName: "arrow.backward")
                        .font(.system(size: 20, weight: .regular))
                        .frame(width: 48, height: 48)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel("Back")

                if hideTitle {
                    Spacer()
                } else {
                    Text(title)
                        .font(.system(size: titleSize, weight: .medium))
                        .accessibilityAddTraits(.isHeader)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .padding(.horizontal, 12)

            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    content
                }
                .padding(.horizontal, 24)
                .padding(.top, 12)
                .padding(.bottom, 24)
                .frame(maxWidth: 600, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .foregroundStyle(BWPalette.ink)
        .tint(BWPalette.ink)
        .background(BWPalette.paper.ignoresSafeArea())
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .bwBackSwipe { dismiss() }
    }
}

struct BWSection: View {
    let title: String
    @ScaledMetric(relativeTo: .subheadline) private var size = 15.0

    init(_ title: String) {
        self.title = title
    }

    var body: some View {
        Text(title)
            .font(.system(size: size, weight: .medium))
            .foregroundStyle(BWPalette.muted)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 8)
            .padding(.top, 16)
            .padding(.bottom, 4)
            .accessibilityAddTraits(.isHeader)
    }
}

struct BWDivider: View {
    var body: some View {
        Rectangle()
            .fill(BWPalette.divider)
            .frame(height: 0.5)
            .padding(.horizontal, 8)
            .padding(.vertical, 8)
    }
}

struct BWCopy: View {
    let text: String
    private let secondary: Bool
    @ScaledMetric(relativeTo: .body) private var size: CGFloat = 16

    init(_ text: String, size: CGFloat = 16) {
        self.text = text
        secondary = size <= 14
        _size = ScaledMetric(wrappedValue: size, relativeTo: .body)
    }

    var body: some View {
        Text(text)
            .font(.system(size: size, weight: .regular))
            .foregroundStyle(secondary ? BWPalette.muted : BWPalette.ink)
            .lineSpacing(size * 0.25)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(8)
    }
}

struct BWRow: View {
    let label: String
    let detail: String?
    let trailing: String?
    let chevron: String?
    let action: () -> Void
    @ScaledMetric(relativeTo: .body) private var labelSize = 18.0
    @ScaledMetric(relativeTo: .footnote) private var detailSize = 13.0
    @Environment(\.isEnabled) private var isEnabled

    init(
        _ label: String,
        detail: String? = nil,
        trailing: String? = nil,
        chevron: String? = "chevron.right",
        action: @escaping () -> Void
    ) {
        self.label = label
        self.detail = detail
        self.trailing = trailing
        self.chevron = chevron
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(verbatim: label)
                        .font(.system(size: labelSize))
                        .fixedSize(horizontal: false, vertical: true)
                    if let detail {
                        Text(detail)
                            .font(.system(size: detailSize))
                            .foregroundStyle(BWPalette.muted)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                if let trailing {
                    Text(trailing)
                        .font(.system(size: detailSize, weight: .medium))
                        .foregroundStyle(BWPalette.muted)
                }

                if let chevron {
                    Image(systemName: chevron)
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(BWPalette.muted)
                }
            }
        }
        .buttonStyle(BWRowButtonStyle())
        .opacity(isEnabled ? 1 : 0.38)
        .accessibilityElement(children: .combine)
    }
}

private struct BWRowButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .multilineTextAlignment(.leading)
            .padding(8)
            .frame(minHeight: 48)
            .background(
                configuration.isPressed ? BWPalette.surface : Color.clear,
                in: RoundedRectangle(cornerRadius: 12)
            )
            .contentShape(RoundedRectangle(cornerRadius: 12))
    }
}

struct BWField: View {
    let label: String
    @Binding var text: String
    let hint: String
    let showLabel: Bool
    let autofocus: Bool
    @FocusState private var focused: Bool
    let inset: CGFloat
    @ScaledMetric(relativeTo: .body) private var fieldSize = 17.0
    @ScaledMetric(relativeTo: .footnote) private var labelSize = 13.0

    init(_ label: String, text: Binding<String>, hint: String = "", showLabel: Bool = true, inset: CGFloat = 8, autofocus: Bool = false) {
        self.label = label
        _text = text
        self.hint = hint
        self.showLabel = showLabel
        self.autofocus = autofocus
        self.inset = inset
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if showLabel {
                Text(label)
                    .font(.system(size: labelSize))
                    .foregroundStyle(BWPalette.muted)
                    .accessibilityHidden(true)
            }
            HStack(spacing: 0) {
                TextField(label, text: $text, prompt: Text(hint).foregroundStyle(BWPalette.muted))
                    .focused($focused)
                    .onSubmit { focused = false }
                    .font(.system(size: fieldSize))
                    .padding(16)
                    .accessibilityLabel(label)
                if !showLabel && !text.isEmpty {
                    Button { text = "" } label: {
                        Image(systemName: "xmark")
                            .frame(width: 48, height: 48)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel("Clear search")
                }
            }
            .background(BWPalette.surface, in: RoundedRectangle(cornerRadius: 16))
            .overlay {
                RoundedRectangle(cornerRadius: 16)
                    .strokeBorder(focused ? BWPalette.muted : .clear, lineWidth: 1)
                    .allowsHitTesting(false)
            }
        }
        .padding(inset)
        .onAppear { if autofocus { focused = true } }
    }
}

struct BWAction: View {
    let title: String
    let primary: Bool
    let action: () -> Void

    init(_ title: String, primary: Bool = false, action: @escaping () -> Void) {
        self.title = title
        self.primary = primary
        self.action = action
    }

    var body: some View {
        Button(title, action: action)
            .buttonStyle(BWButtonStyle(primary: primary))
            .padding(.vertical, 4)
    }
}

struct BWButtonStyle: ButtonStyle {
    var primary = false
    @Environment(\.isEnabled) private var enabled
    @ScaledMetric(relativeTo: .callout) private var size = 15.0

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(size: size, weight: .medium))
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .frame(minHeight: 48)
            .foregroundStyle(primary ? BWPalette.paper : BWPalette.ink)
            .background(
                primary
                    ? BWPalette.ink
                    : (configuration.isPressed ? BWPalette.surfacePressed : Color.clear),
                in: RoundedRectangle(cornerRadius: 24)
            )
            .opacity(enabled ? (configuration.isPressed ? 0.78 : 1) : 0.38)
            .contentShape(RoundedRectangle(cornerRadius: 24))
    }
}

struct BWChip: View {
    let title: String
    let selected: Bool
    let action: () -> Void
    @ScaledMetric(relativeTo: .callout) private var size = 14.0
    @Environment(\.isEnabled) private var isEnabled

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: size, weight: .medium))
                .foregroundStyle(selected ? BWPalette.paper : BWPalette.ink)
                .frame(maxWidth: .infinity)
                .frame(minHeight: 48)
                .padding(.horizontal, 6)
                .frame(minWidth: 48)
                .background(selected ? BWPalette.ink : BWPalette.surface, in: Capsule())
        }
        .buttonStyle(.plain)
        .opacity(isEnabled ? 1 : 0.38)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

// Fill a single row when the labels fit and wrap at larger text sizes.
struct BWChipRow<Content: View>: View {
    @ScaledMetric(relativeTo: .callout) private var chipWidth = 48.0
    @ViewBuilder let content: () -> Content

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 8, content: content)
            LazyVGrid(columns: [GridItem(.adaptive(minimum: max(48, chipWidth)))], spacing: 8, content: content)
        }
    }
}

struct BWCheckbox: View {
    let checked: Bool

    var body: some View {
        Image(systemName: checked ? "checkmark.square.fill" : "square")
            .font(.title2)
            .foregroundStyle(checked ? BWPalette.ink : BWPalette.muted)
            .accessibilityHidden(true)
    }
}

struct BWSwitchCapsule: View {
    let isOn: Bool
    var width: CGFloat = 46
    var height: CGFloat = 28

    var body: some View {
        let thumb = height - 8
        Capsule()
            .fill(isOn ? BWPalette.ink : Color.clear)
            .overlay {
                Capsule().strokeBorder(isOn ? Color.clear : BWPalette.muted, lineWidth: 1.5)
            }
            .overlay(alignment: isOn ? .trailing : .leading) {
                Circle()
                    .fill(isOn ? BWPalette.paper : BWPalette.ink)
                    .frame(width: thumb, height: thumb)
                    .padding(4)
            }
            .frame(width: width, height: height)
    }
}

struct BWToggle: View {
    let label: String
    let detail: String?
    @Binding var isOn: Bool
    @ScaledMetric(relativeTo: .body) private var size = 18.0
    @ScaledMetric(relativeTo: .footnote) private var detailSize = 13.0
    @Environment(\.isEnabled) private var isEnabled

    init(_ label: String, detail: String? = nil, isOn: Binding<Bool>) {
        self.label = label
        self.detail = detail
        _isOn = isOn
    }

    var body: some View {
        Button { isOn.toggle() } label: {
            HStack(spacing: 16) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(label)
                        .font(.system(size: size))
                        .fixedSize(horizontal: false, vertical: true)
                    if let detail {
                        Text(detail)
                            .font(.system(size: detailSize))
                            .foregroundStyle(BWPalette.muted)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                BWSwitchCapsule(isOn: isOn)
            }
        }
        .buttonStyle(BWRowButtonStyle())
        .opacity(isEnabled ? 1 : 0.38)
        .sensoryFeedback(.impact(weight: .light), trigger: isOn)
        .accessibilityElement(children: .combine)
        .accessibilityValue(isOn ? "On" : "Off")
        .accessibilityAddTraits(isOn ? [.isButton, .isSelected] : .isButton)
    }
}

extension View {
    func bwBackSwipe(perform action: @escaping () -> Void) -> some View {
        modifier(BWBackSwipe(action: action))
    }
}

// Keep swipes that start on selectors, text fields and draggable favorites local to those controls.
private struct BWBackSwipe: ViewModifier {
    @Environment(\.layoutDirection) private var direction
    @Environment(\.isEnabled) private var enabled
    @State private var width: CGFloat = 0
    let action: () -> Void

    func body(content: Content) -> some View {
        content
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
            .simultaneousGesture(
                DragGesture(minimumDistance: 12).onEnded { drag in
                    let rtl = direction == .rightToLeft
                    let start = rtl ? width - drag.startLocation.x : drag.startLocation.x
                    let distance = rtl ? -drag.translation.width : drag.translation.width
                    guard enabled, (0...24).contains(start), distance >= 64,
                          distance > abs(drag.translation.height) else { return }
                    action()
                }
            )
    }
}
