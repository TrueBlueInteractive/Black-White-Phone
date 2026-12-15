/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import SwiftUI
import UIKit

struct BWPalette {
    let scheme: ColorScheme
    var paper: Color { scheme == .dark ? .black : .white }
    var ink: Color { scheme == .dark ? .white : .black }
    var surface: Color { ink.opacity(0.07) }
    var muted: Color { ink.opacity(0.7) }
    var stroke: Color { ink.opacity(0.18) }
}

struct BWPage<Content: View>: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.isPresented) private var isPresented
    @Environment(\.colorScheme) private var scheme
    private let title: String?
    private let content: Content
    @ScaledMetric(relativeTo: .title3) private var titleSize = 22.0

    init(title: String? = nil, @ViewBuilder content: () -> Content) {
        self.title = title
        self.content = content()
    }

    var body: some View {
        let palette = BWPalette(scheme: scheme)
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                // The app's first page has nothing to go back to.
                if isPresented {
                    Button { dismiss() } label: {
                        Image(systemName: "arrow.backward")
                            .font(.system(size: 20, weight: .regular))
                            .frame(width: 48, height: 48)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel("Back")
                } else {
                    Color.clear.frame(width: 20, height: 48)
                }
                if let title {
                    Text(title)
                        .font(.system(size: titleSize, weight: .medium))
                        .accessibilityAddTraits(.isHeader)
                        .frame(maxWidth: .infinity, alignment: .leading)
                } else {
                    Spacer()
                }
            }
            .padding(.horizontal, 12)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    content
                }
                .padding(.horizontal, 24)
                .padding(.top, 12)
                .padding(.bottom, 20)
                .frame(maxWidth: 600, alignment: .leading)
                .frame(maxWidth: .infinity)
            }
            .scrollDismissesKeyboard(.interactively)
        }
        .foregroundStyle(palette.ink)
        .tint(palette.ink)
        .background(palette.paper.ignoresSafeArea())
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .bwBackSwipe { dismiss() }
    }
}

struct BWCopy: View {
    let text: String
    private let secondary: Bool
    @Environment(\.colorScheme) private var scheme
    @ScaledMetric(relativeTo: .body) private var size: CGFloat = 16

    init(_ text: String, size: CGFloat = 16) {
        self.text = text
        secondary = size <= 14
        _size = ScaledMetric(wrappedValue: size, relativeTo: .body)
    }

    var body: some View {
        Text(text)
            .font(.system(size: size, weight: .regular))
            .foregroundStyle(secondary ? BWPalette(scheme: scheme).muted : BWPalette(scheme: scheme).ink)
            .lineSpacing(size * 0.2)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(8)
    }
}

struct BWRow: View {
    let label: String
    let detail: String?
    let action: () -> Void
    @ScaledMetric(relativeTo: .body) private var labelSize = 18.0
    @ScaledMetric(relativeTo: .footnote) private var detailSize = 13.0
    @Environment(\.colorScheme) private var scheme

    init(_ label: String, detail: String? = nil, action: @escaping () -> Void) {
        self.label = label
        self.detail = detail
        self.action = action
    }

    var body: some View {
        let palette = BWPalette(scheme: scheme)
        Button(action: action) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(label).font(.system(size: labelSize))
                    if let detail {
                        Text(detail).font(.system(size: detailSize)).foregroundStyle(palette.muted)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Image(systemName: "chevron.right")
                    .font(.system(size: 16))
                    .foregroundStyle(palette.muted)
            }
            .padding(8)
            .frame(minHeight: 48)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
    }
}

struct BWField: View {
    let label: String
    @Binding var text: String
    let hint: String
    let showLabel: Bool
    let inset: CGFloat
    @Environment(\.colorScheme) private var scheme
    @ScaledMetric(relativeTo: .body) private var fieldSize = 18.0
    @ScaledMetric(relativeTo: .footnote) private var labelSize = 13.0

    init(_ label: String, text: Binding<String>, hint: String = "", showLabel: Bool = true, inset: CGFloat = 8) {
        self.label = label
        _text = text
        self.hint = hint
        self.showLabel = showLabel
        self.inset = inset
    }

    var body: some View {
        let palette = BWPalette(scheme: scheme)
        VStack(alignment: .leading, spacing: 8) {
            if showLabel {
                Text(label)
                    .font(.system(size: labelSize))
                    .foregroundStyle(palette.muted)
                    .accessibilityHidden(true)
            }
            TextField(label, text: $text, prompt: Text(hint).foregroundStyle(palette.muted))
                .font(.system(size: fieldSize))
                .padding(16)
                .background(palette.surface, in: RoundedRectangle(cornerRadius: 16))
                .accessibilityLabel(label)
        }
        .padding(inset)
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
            .padding(8)
    }
}

struct BWButtonStyle: ButtonStyle {
    var primary = false
    @Environment(\.colorScheme) private var scheme
    @Environment(\.isEnabled) private var enabled
    @ScaledMetric(relativeTo: .callout) private var size = 15.0

    func makeBody(configuration: Configuration) -> some View {
        let palette = BWPalette(scheme: scheme)
        configuration.label
            .font(.system(size: size, weight: .medium))
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .frame(minHeight: 48)
            .foregroundStyle(primary ? palette.paper : palette.ink)
            .background(primary ? palette.ink : configuration.isPressed ? palette.surface : .clear,
                        in: RoundedRectangle(cornerRadius: 24))
            .opacity(enabled ? (configuration.isPressed ? 0.75 : 1) : 0.4)
            .contentShape(RoundedRectangle(cornerRadius: 24))
    }
}

struct BWToggle: View {
    let label: String
    @Binding var isOn: Bool
    @ScaledMetric(relativeTo: .body) private var size = 18.0
    @Environment(\.colorScheme) private var scheme

    init(_ label: String, isOn: Binding<Bool>) {
        self.label = label
        _isOn = isOn
    }

    var body: some View {
        let palette = BWPalette(scheme: scheme)
        Toggle(isOn: $isOn) { Text(label).font(.system(size: size)) }
            .toggleStyle(BWToggleStyle())
            .foregroundStyle(palette.ink)
            .padding(8)
            .frame(minHeight: 48)
    }
}

private struct BWToggleStyle: ToggleStyle {
    @Environment(\.colorScheme) private var scheme

    func makeBody(configuration: Configuration) -> some View {
        let palette = BWPalette(scheme: scheme)
        Button { configuration.isOn.toggle() } label: {
            HStack(spacing: 16) {
                configuration.label.frame(maxWidth: .infinity, alignment: .leading)
                Capsule()
                    .fill(configuration.isOn ? palette.ink : palette.surface)
                    .overlay {
                        Capsule().strokeBorder(configuration.isOn ? .clear : palette.muted, lineWidth: 1.5)
                    }
                    .overlay(alignment: configuration.isOn ? .trailing : .leading) {
                        Circle().fill(configuration.isOn ? palette.paper : palette.ink)
                            .frame(width: 18, height: 18).padding(4)
                    }
                    .frame(width: 44, height: 26)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityValue(configuration.isOn ? "On" : "Off")
        .accessibilityAddTraits(configuration.isOn ? [.isButton, .isSelected] : .isButton)
    }
}

enum BWSwipe {
    static let touchSlop: CGFloat = 8

    static func completes(distance: CGFloat, velocity: CGFloat) -> Bool {
        distance.isFinite && velocity.isFinite && distance > 0 && velocity > -800 &&
            (distance >= 72 || velocity >= 800)
    }
}

extension View {
    func bwBackSwipe(perform action: @escaping () -> Void) -> some View {
        modifier(BWBackSwipe(action: action))
    }

    func bwPan(changed: @escaping (CGSize) -> Void, ended: @escaping (CGSize, CGSize) -> Void,
               cancelled: @escaping () -> Void) -> some View {
        modifier(BWPan(changed: changed, ended: ended, cancelled: cancelled))
    }
}

private struct BWPan: ViewModifier {
    @GestureState private var dragging = false
    let changed: (CGSize) -> Void
    let ended: (CGSize, CGSize) -> Void
    let cancelled: () -> Void

    @ViewBuilder
    func body(content: Content) -> some View {
        if #available(iOS 18, *) {
            content.gesture(BWPanRecognizer(changed: changed, ended: ended, cancelled: cancelled))
        } else {
            content.simultaneousGesture(
                DragGesture(minimumDistance: BWSwipe.touchSlop)
                    .updating($dragging) { _, dragging, _ in dragging = true }
                    .onChanged { changed($0.translation) }
                    .onEnded { ended($0.translation, $0.velocity) }
            )
            .onChange(of: dragging) { _, active in
                if !active { cancelled() }
            }
        }
    }
}

@available(iOS 18, *)
private struct BWPanRecognizer: UIGestureRecognizerRepresentable {
    let changed: (CGSize) -> Void
    let ended: (CGSize, CGSize) -> Void
    let cancelled: () -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = UIPanGestureRecognizer()
        pan.maximumNumberOfTouches = 1
        pan.delegate = context.coordinator
        return pan
    }

    func handleUIGestureRecognizerAction(_ pan: UIPanGestureRecognizer, context: Context) {
        let translation = pan.translation(in: pan.view)
        let travel = CGSize(width: translation.x, height: translation.y)
        switch pan.state {
        case .began, .changed: changed(travel)
        case .ended:
            let speed = pan.velocity(in: pan.view)
            ended(travel, CGSize(width: speed.x, height: speed.y))
        case .cancelled, .failed: cancelled()
        default: break
        }
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                               shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer) -> Bool {
            otherGestureRecognizer is UIPanGestureRecognizer
        }
    }
}

private struct BWBackSwipe: ViewModifier {
    @State private var horizontal: Bool?
    let action: () -> Void

    func body(content: Content) -> some View {
        content
            .contentShape(Rectangle())
            .bwPan { travel in
                if horizontal == nil, max(abs(travel.width), abs(travel.height)) >= BWSwipe.touchSlop {
                    horizontal = abs(travel.width) > abs(travel.height)
                }
            } ended: { travel, velocity in
                if horizontal == true, BWSwipe.completes(distance: travel.width, velocity: velocity.width) {
                    var transaction = Transaction()
                    transaction.disablesAnimations = true
                    withTransaction(transaction, action)
                }
                horizontal = nil
            } cancelled: {
                horizontal = nil
            }
    }
}
