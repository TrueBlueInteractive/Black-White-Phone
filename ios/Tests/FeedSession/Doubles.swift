/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

// Stand-ins for Screen Time, app activation and the capture callbacks on Linux.
import Foundation

protocol ObservableObject {}
@propertyWrapper struct Published<T> { var wrappedValue: T }
struct ApplicationToken: Hashable, Codable {
  let value: String
  init(_ s: String) { value = s }
}
struct ActivityCategoryToken: Hashable {}
struct WebDomainToken: Hashable {}
enum ShieldAction {
  case primaryButtonPressed, secondaryButtonPressed, firstSecondarySubmenuItemPressed
}
enum ShieldActionResponse { case close, openParentalControlsApp }
class ShieldActionDelegate {
  func handle(
    action: ShieldAction, for a: ApplicationToken,
    completionHandler: @escaping (ShieldActionResponse) -> Void
  ) {}
  func handle(
    action: ShieldAction, for a: ActivityCategoryToken,
    completionHandler: @escaping (ShieldActionResponse) -> Void
  ) {}
  func handle(
    action: ShieldAction, for a: WebDomainToken,
    completionHandler: @escaping (ShieldActionResponse) -> Void
  ) {}
}
class Shield {
  var applications: Set<ApplicationToken>?
  var active = true
}
class ManagedSettingsStore {
  struct Name: Hashable {
    let rawValue: String
    init(_ s: String) { self.rawValue = s }
  }
  static var all: [Name: Shield] = [:]
  static var stores: Set<Name> { Set(all.keys) }
  let shield: Shield
  var isActive: Bool {
    get { shield.active }
    set { shield.active = newValue }
  }
  init(named n: Name) {
    shield = Self.all[n] ?? Shield()
    Self.all[n] = shield
  }
  func clearAllSettings() { shield.applications = nil }
}
enum AuthorizationStatus {
  case approved, denied, notDetermined
  var canManageScreenTime: Bool { self == .approved }
}
class AuthorizationCenter {
  static let shared = AuthorizationCenter()
  var authorizationStatus: AuthorizationStatus = .approved
}
enum ScenePhase { case active, background, inactive }
class UIWindowScene {
  enum Activation { case foregroundActive }
  struct Window { let isKeyWindow = true }
  let activationState = Activation.foregroundActive
  let windows = [Window()]
}
class UIApplication {
  static let shared = UIApplication()
  var applicationState: ScenePhase = .active
  var connectedScenes: [Any] = [UIWindowScene()]
  var urls = [URL]()
  var canOpen = true
  func open(_ url: URL) async -> Bool {
    urls.append(url)
    return canOpen
  }
}
class BarCapture {
  static var latest: BarCapture!
  init() { Self.latest = self }
  private(set) var app: FeedTarget?
  var ready: (() -> Void)!
  var scan: (() -> Bool)!
  var idle: (() -> Void)!
  var sample: ((BarSample?) -> Void)!
  var finish: ((String?) -> Void)!
  var requests = 0
  var stopped = true
  func request(
    app: FeedTarget, onReady: @escaping () -> Void,
    shouldScan: @escaping () -> Bool, onIdle: @escaping () -> Void,
    onSample: @escaping (BarSample?) -> Void,
    onEnd: @escaping (String?) -> Void
  ) {
    requests += 1
    self.app = app
    stopped = false
    ready = onReady
    scan = shouldScan
    idle = onIdle
    sample = onSample
    finish = onEnd
  }
  func stop() { stopped = true }
}
