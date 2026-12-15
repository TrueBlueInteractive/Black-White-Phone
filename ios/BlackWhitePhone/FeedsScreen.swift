/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import SwiftUI
import UIKit
import WebKit

struct FeedsScreen: View {
    let open: (FeedSite) -> Void

    var body: some View {
        BWPage(title: "Block Reels & Shorts") {
            BWCopy("iPhone doesn’t let apps change Instagram or YouTube, so use them here instead. Reels and Shorts are gone. Messages, posts and Stories still work.")
            ForEach(FeedSite.allCases, id: \.self) { site in
                BWRow(site.name) { open(site) }
            }
            BWCopy("To open one from your Home Screen, add Instagram without Reels or YouTube without Shorts in Favorites.", size: 14)

            GuideSection("Lock the real apps")
            BWCopy("Lock the Instagram and YouTube apps so Reels stay out of reach. Opening them shows a reminder to use them here.", size: 14)
            AppBlockControls(focus: .feedLock, enabledLabel: "Lock the apps", pickerTitle: "Apps to lock")
            BWCopy("To post with music or edit a photo in the real app, turn the lock off for a moment.", size: 14)
        }
    }
}

struct FeedBrowser: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var scheme
    let site: FeedSite

    var body: some View {
        let palette = BWPalette(scheme: scheme)
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                Button { dismiss() } label: {
                    Image(systemName: "arrow.backward")
                        .font(.system(size: 20, weight: .regular))
                        .frame(width: 48, height: 48)
                        .contentShape(Rectangle())
                }
                .accessibilityLabel("Back")
                Text(site.name)
                    .font(.system(size: 17, weight: .medium))
                    .accessibilityAddTraits(.isHeader)
                Spacer()
            }
            .padding(.horizontal, 12)
            FeedWebView(site: site)
        }
        .foregroundStyle(palette.ink)
        .tint(palette.ink)
        .background(palette.paper.ignoresSafeArea())
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
    }
}

private struct FeedWebView: UIViewRepresentable {
    let site: FeedSite

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIView(context: Context) -> WKWebView {
        let configuration = WKWebViewConfiguration()
        configuration.allowsInlineMediaPlayback = true
        // Look like Safari, so sign-in pages don't turn the in-app browser away.
        let major = UIDevice.current.systemVersion.split(separator: ".").first ?? "17"
        configuration.applicationNameForUserAgent = "Version/\(major).0 Mobile/15E148 Safari/604.1"
        configuration.userContentController.addUserScript(WKUserScript(
            source: FeedSite.hidingScript, injectionTime: .atDocumentStart, forMainFrameOnly: true
        ))
        // The default data store keeps you signed in between visits.
        let webView = WKWebView(frame: .zero, configuration: configuration)
        webView.allowsBackForwardNavigationGestures = true
        webView.uiDelegate = context.coordinator
        context.coordinator.watch(webView)
        webView.load(URLRequest(url: site.home))
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {}

    final class Coordinator: NSObject, WKUIDelegate {
        private var observation: NSKeyValueObservation?

        func watch(_ webView: WKWebView) {
            // The sites change pages without reloading, so watch the address, not just page loads.
            observation = webView.observe(\.url, options: [.new]) { webView, _ in
                guard let url = webView.url, let target = FeedSite.redirect(for: url) else { return }
                DispatchQueue.main.async { [weak webView] in webView?.load(URLRequest(url: target)) }
            }
        }

        // Links that ask for a new window open in place.
        func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                     for navigationAction: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
            if navigationAction.targetFrame == nil { webView.load(navigationAction.request) }
            return nil
        }
    }
}
