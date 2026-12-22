/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import UIKit

#if targetEnvironment(simulator)
// The simulator SDK does not ship ScreenCaptureKit on iOS. Only the UI
// tests supply synthetic tab bars, through ReelSession.simulate.
@available(iOS 27.0, *)
@MainActor
final class BarCapture {
    func request(app: FeedTarget, onReady: @escaping () -> Void, shouldScan: @escaping () -> Bool, onIdle: @escaping () -> Void,
                 onSample: @escaping (BarSample?) -> Void, onEnd: @escaping (String?) -> Void) {
        onEnd("Live detection requires an iPhone.")
    }

    func stop() {}
}
#else
import CoreMedia
import CoreVideo
import ImageIO
@preconcurrency import ScreenCaptureKit

// iPhoneOS 27.2 marks sourceRect and minimumFrameInterval unavailable.
// Gate pixel access, bound all reads and throttle the detector here.
@available(iOS 27.0, *)
@MainActor
final class BarCapture: NSObject {
    private var session: BarCaptureSession?

    func request(
        app: FeedTarget,
        onReady: @escaping () -> Void,
        shouldScan: @escaping () -> Bool, onIdle: @escaping () -> Void,
        onSample: @escaping (BarSample?) -> Void,
        onEnd: @escaping (String?) -> Void
    ) {
        stop()
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
                .first(where: { $0.activationState == .foregroundActive }),
              scene.effectiveGeometry.interfaceOrientation == .portrait,
              UIDevice.current.userInterfaceIdiom == .phone else {
            onEnd("Hold your iPhone upright and try again.")
            return
        }
        let bounds = scene.screen.bounds
        guard bounds.height > bounds.width else {
            onEnd("The navigation bar doesn’t fit this display.")
            return
        }

        // A separate observer per request keeps late picker and stream events
        // from the previous request out of the new session.
        let next = BarCaptureSession(bounds: bounds, app: app)
        session = next
        next.present(onReady: onReady, shouldScan: shouldScan, onIdle: onIdle, onSample: onSample, onEnd: onEnd)
    }

    func stop() {
        session?.finish()
        session = nil
    }

    deinit {
        let last = session
        Task { @MainActor in last?.finish() }
    }
}

@available(iOS 27.0, *)
@MainActor
private final class BarCaptureSession: NSObject, SCContentSharingPickerObserver, SCStreamDelegate, SCStreamOutput {
    private let picker = SCContentSharingPicker.shared
    private var analyzing = false
    private var onIdle: (() -> Void)?
    private let bounds: CGRect
    private let app: FeedTarget
    private var stream: SCStream?
    private var ready = false
    private var nextRead = ContinuousClock.now
    private var nextLabelRead = ContinuousClock.now
    private var observing = false
    private var onReady: (() -> Void)?
    private var shouldScan: (() -> Bool)?
    private var onSample: ((BarSample?) -> Void)?
    private var onEnd: ((String?) -> Void)?

    init(bounds: CGRect, app: FeedTarget) {
        self.bounds = bounds
        self.app = app
    }

    func present(onReady: @escaping () -> Void, shouldScan: @escaping () -> Bool, onIdle: @escaping () -> Void,
                 onSample: @escaping (BarSample?) -> Void, onEnd: @escaping (String?) -> Void) {
        guard picker.isAvailable, !picker.isActive, UIApplication.shared.isProtectedDataAvailable else {
            onEnd("Screen capture is unavailable right now.")
            return
        }
        self.onReady = onReady
        self.onIdle = onIdle
        self.shouldScan = shouldScan
        self.onSample = onSample
        self.onEnd = onEnd
        observing = true
        UIDevice.current.beginGeneratingDeviceOrientationNotifications()
        NotificationCenter.default.addObserver(self, selector: #selector(locked(_:)),
                                               name: UIApplication.protectedDataWillBecomeUnavailableNotification,
                                               object: nil)
        NotificationCenter.default.addObserver(self, selector: #selector(rotated(_:)),
                                               name: UIDevice.orientationDidChangeNotification, object: nil)
        var options = SCContentSharingPickerConfiguration()
        options.showsMicrophoneControl = false
        options.showsCameraControl = false
        picker.defaultConfiguration = options
        picker.add(self)
        picker.isActive = true
        picker.present()
    }

    func finish(_ message: String? = nil) {
        guard observing else { return }
        observing = false
        ready = false
        let end = onEnd
        onEnd = nil
        onReady = nil
        onSample = nil
        onIdle = nil
        shouldScan = nil
        if let stream {
            self.stream = nil
            // A detector result can end capture from inside the output
            // callback. Detach after the asynchronous stop has completed.
            stream.stopCapture { [self] _ in
                try? stream.removeStreamOutput(self, type: .screen)
            }
        }
        NotificationCenter.default.removeObserver(self)
        UIDevice.current.endGeneratingDeviceOrientationNotifications()
        picker.remove(self)
        picker.isActive = false
        if let message { end?(message) }
    }

    @objc private func locked(_ notification: Notification) {
        finish("The iPhone was locked.")
    }

    @objc private func rotated(_ notification: Notification) {
        let orientation = UIDevice.current.orientation
        if orientation.isLandscape || orientation == .portraitUpsideDown {
            finish("Screen capture stopped. Keep your iPhone upright.")
        }
    }

    nonisolated func contentSharingPicker(_ picker: SCContentSharingPicker, didCancelFor stream: SCStream?) {
        DispatchQueue.main.async { [weak self] in
            let end = self?.onEnd
            self?.finish()
            end?(nil)
        }
    }

    nonisolated func contentSharingPickerStartDidFailWithError(_ error: Error) {
        DispatchQueue.main.async { [weak self] in self?.finish("Couldn’t open the screen capture picker.") }
    }

    nonisolated func contentSharingPicker(_ picker: SCContentSharingPicker,
                                          didUpdateWith filter: SCContentFilter, for stream: SCStream?) {
        DispatchQueue.main.async { [weak self] in
            guard let self, self.observing else { return }
            guard stream == nil, self.stream == nil else {
                self.finish("Screen capture settings changed.")
                return
            }
            self.start(filter)
        }
    }

    private func start(_ filter: SCContentFilter) {
        // A portrait display in the same point coordinate space is required.
        guard filter.style == .display, filter.contentRect == bounds,
              !filter.isMicrophoneEnabled, !filter.isCameraEnabled,
              UIApplication.shared.isProtectedDataAvailable else {
            finish("Couldn’t confirm the requested display area.")
            return
        }
        let config = SCStreamConfiguration()
        // Request a scaled portrait display. The iPhone SDK cannot crop it.
        // Do not register any audio, microphone or recording outputs.
        config.width = Int(bounds.width) * 2
        config.height = Int(bounds.height) * 2
        config.capturesAudio = false
        let candidate = SCStream(filter: filter, configuration: config, delegate: self)
        do {
            try candidate.addStreamOutput(self, type: .screen, sampleHandlerQueue: .main)
        } catch {
            finish("Couldn’t start screen sharing.")
            return
        }
        stream = candidate
        candidate.startCapture { [weak self] error in
            DispatchQueue.main.async { [weak self] in
                guard let self, self.observing, self.stream === candidate else {
                    if error == nil { candidate.stopCapture(completionHandler: nil) }
                    return
                }
                guard error == nil else {
                    self.finish("Couldn’t start screen capture.")
                    return
                }
                self.ready = true
                let ready = self.onReady
                self.onReady = nil
                ready?()
            }
        }
    }

    nonisolated func stream(_ stream: SCStream, didStopWithError error: Error) {
        DispatchQueue.main.async { [weak self] in self?.finish("iOS stopped the screen stream.") }
    }

    nonisolated func streamDidBecomeInactive(_ stream: SCStream) {
        DispatchQueue.main.async { [weak self] in self?.finish("The screen stream became inactive.") }
    }

    nonisolated func stream(_ stream: SCStream, didOutputSampleBuffer buffer: CMSampleBuffer,
                            of type: SCStreamOutputType) {
        // The output queue above is main. Finish reading before the callback
        // returns, without passing a buffer to a task or another queue.
        MainActor.assumeIsolated {
            guard observing, self.stream === stream, type == .screen else { return }
            receive(buffer)
        }
    }

    private func receive(_ buffer: CMSampleBuffer) {
        guard UIApplication.shared.isProtectedDataAvailable else {
            finish("The iPhone was locked.")
            return
        }
        guard let attachments = CMSampleBufferGetSampleAttachmentsArray(buffer, createIfNecessary: false)
                as? [[SCStreamFrameInfo: Any]],
              let frame = attachments.first, let raw = frame[.status] as? Int,
              let status = SCFrameStatus(rawValue: raw) else {
            finish("iOS didn’t provide the screen frame status.")
            return
        }
        switch status {
        case .idle:
            // No display changes. This is a heartbeat, not another detection.
            if ready { onIdle?() }
            return
        case .started: return
        case .complete: break
        case .blank, .suspended:
            // Apple can obscure frames while presenting its own controls.
            if ready, shouldScan?() == true {
                finish(status == .blank ? "iOS reported a blank screen." : "iOS suspended screen updates.")
            }
            return
        default:
            finish("iOS stopped sending screen frames.")
            return
        }
        let now = ContinuousClock.now
        guard ready, !analyzing, now >= nextRead, shouldScan?() == true, observing else { return }
        nextRead = now.advanced(by: .milliseconds(334))
        let orientation = frame[.videoOrientation] as? NSNumber
        // A phone lying flat can still display portrait content. The frame
        // orientation takes precedence and readRegions verifies portrait bounds.
        let device = UIDevice.current.orientation
        let upright = orientation.map { $0.uint32Value == CGImagePropertyOrientation.up.rawValue }
            ?? (!device.isLandscape && device != .portraitUpsideDown)
        guard upright else {
            finish("Screen capture stopped. Keep your iPhone upright.")
            return
        }
        // Small YouTube tab labels can survive a toolbar transition even
        // when there are too few intact icons to identify the application.
        let checkLabels = app == .youtube && now >= nextLabelRead
        if checkLabels { nextLabelRead = now.advanced(by: .seconds(1)) }
        guard let image = CMSampleBufferGetImageBuffer(buffer),
              let regions = readRegions(image, checkYouTubeLabels: checkLabels) else {
            finish("Screen capture stopped because the screen format changed.")
            return
        }
        // Never queue a second frame. Only cropped grayscale bands leave the
        // buffer callback. Drop late results when the session or app changes.
        analyzing = true
        Task { @MainActor [weak self] in
            let sample = await Task.detached(priority: .utility) {
                autoreleasepool {
                    BarSample.analyze(regions, checkYouTubeLabels: checkLabels, recognize: FeedTitleReader.read)
                }
            }.value
            guard let self else { return }
            self.analyzing = false
            guard self.observing, self.ready, self.shouldScan?() == true else { return }
            self.onSample?(sample)
        }
    }

    private func readRegions(_ image: CVPixelBuffer, checkYouTubeLabels: Bool) -> FeedRegions? {
        let w = CVPixelBufferGetWidth(image)
        let h = CVPixelBufferGetHeight(image)
        guard CVPixelBufferLockBaseAddress(image, .readOnly) == kCVReturnSuccess else { return nil }
        defer { CVPixelBufferUnlockBaseAddress(image, .readOnly) }
        switch CVPixelBufferGetPixelFormatType(image) {
        case kCVPixelFormatType_32BGRA:
            let stride = CVPixelBufferGetBytesPerRow(image)
            guard stride >= w * 4,
                  let bytes = CVPixelBufferGetBaseAddress(image)?.assumingMemoryBound(to: UInt8.self)
            else { return nil }
            return FeedRegions.read(width: w, height: h, bounds: bounds, checkYouTubeLabels: checkYouTubeLabels) { x, y in
                let p = bytes.advanced(by: y * stride + x * 4)
                let value = 29 * Int(p[0]) + 150 * Int(p[1]) + 77 * Int(p[2])
                return UInt8(value >> 8)
            }
        case kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange,
             kCVPixelFormatType_420YpCbCr8BiPlanarFullRange,
             kCVPixelFormatType_420YpCbCr10BiPlanarVideoRange,
             kCVPixelFormatType_420YpCbCr10BiPlanarFullRange:
            let format = CVPixelBufferGetPixelFormatType(image)
            let tenBit = format == kCVPixelFormatType_420YpCbCr10BiPlanarVideoRange ||
                         format == kCVPixelFormatType_420YpCbCr10BiPlanarFullRange
            let videoRange = format == kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange ||
                             format == kCVPixelFormatType_420YpCbCr10BiPlanarVideoRange
            guard CVPixelBufferGetPlaneCount(image) >= 1,
                  CVPixelBufferGetWidthOfPlane(image, 0) == w,
                  CVPixelBufferGetHeightOfPlane(image, 0) == h,
                  let bytes = CVPixelBufferGetBaseAddressOfPlane(image, 0)?.assumingMemoryBound(to: UInt8.self)
            else { return nil }
            let stride = CVPixelBufferGetBytesPerRowOfPlane(image, 0)
            guard stride >= w * (tenBit ? 2 : 1) else { return nil }
            return FeedRegions.read(width: w, height: h, bounds: bounds, checkYouTubeLabels: checkYouTubeLabels) { x, y in
                let value = bytes[y * stride + (tenBit ? 2 * x + 1 : x)]
                return videoRange ? FeedRegions.expandVideoLuma(value) : value
            }
        default: return nil
        }
    }
}
#endif
