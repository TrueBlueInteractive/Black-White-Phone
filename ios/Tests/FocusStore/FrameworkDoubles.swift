/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

#if os(Linux)
import Foundation

// Only the Apple framework boundary is replaced. The stores use real files,
// locking, Codable, registration order, rollback, and callback dispatch.
extension FileManager {
    static let testGroup = FileManager.default.temporaryDirectory
        .appendingPathComponent("bw-focus-tests-\(UUID().uuidString)")

    func containerURL(forSecurityApplicationGroupIdentifier identifier: String) -> URL? {
        identifier == "group.dev.blackwhite.phone" ? Self.testGroup : nil
    }
}

typealias ApplicationToken = String
typealias ActivityCategoryToken = String
typealias WebDomainToken = String
enum Application {}
enum WebDomain {}

struct FamilyActivitySelection: Codable, Equatable {
    let includeEntireCategory: Bool
    var applicationTokens: Set<ApplicationToken> = []
    var categoryTokens: Set<ActivityCategoryToken> = []
    var webDomainTokens: Set<WebDomainToken> = []
}

enum AuthorizationStatus {
    case approved, approvedWithDataAccess, notDetermined, denied
}

final class AuthorizationCenter {
    enum Member { case individual }
    static let shared = AuthorizationCenter()
    @Published var authorizationStatus: AuthorizationStatus = .notDetermined

    func requestAuthorization(for member: Member) async throws {
        authorizationStatus = .approved
    }
}

struct ShieldSettings {
    enum ActivityCategoryPolicy<T>: Equatable {
        case specific(Set<ActivityCategoryToken>, except: Set<String> = [])
    }

    var applications: Set<ApplicationToken>?
    var webDomains: Set<WebDomainToken>?
    var applicationCategories: ActivityCategoryPolicy<Application>?
    var webDomainCategories: ActivityCategoryPolicy<WebDomain>?
}

final class ManagedSettingsStore {
    private static var all: [String: ShieldSettings] = [:]
    private let name: String

    init(named name: String) { self.name = name }

    var shield: ShieldSettings {
        get { Self.all[name] ?? ShieldSettings() }
        set { Self.all[name] = newValue }
    }

    func clearAllSettings() { Self.all[name] = nil }
}

struct DeviceActivityName: Hashable {
    let rawValue: String
    init(_ raw: String) { rawValue = raw }
}

struct DeviceActivitySchedule {
    let intervalStart: DateComponents
    let intervalEnd: DateComponents
    let repeats: Bool

    // In these tests the current interval is always in progress.
    var nextInterval: DateInterval? {
        DateInterval(start: Date.now.addingTimeInterval(-15), duration: 60)
    }
}

struct DeviceActivityEvent {
    typealias Name = DeviceActivityName
    let applications: Set<ApplicationToken>
    let categories: Set<ActivityCategoryToken>
    let webDomains: Set<WebDomainToken>
    let threshold: DateComponents
    let includesPastActivity: Bool
}

struct DeviceActivityCenter {
    enum MonitoringError: Error { case excessiveActivities }
    static var monitors: Set<DeviceActivityName> = []
    static var failNext = false
    static var immediateThreshold = false
    var activities: [DeviceActivityName] { Array(Self.monitors) }

    func startMonitoring(_ name: DeviceActivityName, during: DeviceActivitySchedule,
                         events: [DeviceActivityEvent.Name: DeviceActivityEvent]) throws {
        if Self.failNext {
            Self.failNext = false
            throw MonitoringError.excessiveActivities
        }
        Self.monitors.insert(name)
        if let event = events[FocusRule.threshold] {
            precondition(event.includesPastActivity)
            if Self.immediateThreshold {
                // Screen Time can deliver an event before registration returns.
                FocusRuleStore.reachedAllowance(name, event: FocusRule.threshold)
            }
        }
    }

    func stopMonitoring(_ ids: [DeviceActivityName]) {
        precondition(!ids.isEmpty, "An empty list can stop unrelated activities")
        Self.monitors.subtract(ids)
    }
}

// Tests send explicit authorization transitions and check the widget JSON.
// No Combine delivery or actual widget rendering happens on Linux.
final class AnyCancellable {}
protocol ObservableObject {}
@propertyWrapper struct Published<T> {
    var wrappedValue: T
    var projectedValue: Self { self }
    func removeDuplicates() -> Self { self }
    func receive(on: DispatchQueue) -> Self { self }
    func sink(receiveValue: @escaping (T) -> Void) -> AnyCancellable { AnyCancellable() }
}

struct WidgetCenter {
    static let shared = WidgetCenter()
    func reloadTimelines(ofKind kind: String) {}
}

struct ControlCenter {
    static let shared = ControlCenter()
    func reloadControls(ofKind kind: String) {}
}
#endif
