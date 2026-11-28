import SwiftUI
import UserNotifications
import WatchKit
import os

/// Timer state, haptics and the free trial clock.
@MainActor
final class RestTimer: NSObject, ObservableObject, UNUserNotificationCenterDelegate,
    WKExtendedRuntimeSessionDelegate {
    static let presets = [30, 60, 90, 120]
    static let step = 5
    static let minRest = 10
    static let maxRest = 600
    static let trialLimit: TimeInterval = 10 * 60 * 60

    private enum Keys {
        static let rest = "rest_seconds"
        static let longRest = "long_rest_seconds"
        static let trialUsed = "trial_used_seconds"
    }

    private static let notificationID = "rest-end"

    /// Configured rest time.
    @Published private(set) var restSeconds: Int
    /// Configured time of the Long rest button.
    @Published private(set) var longRestSeconds: Int
    /// Time of the last tap. Nil = not started.
    @Published private(set) var startedAt: Date?
    /// Rest time of the current run. A settings change applies on the next tap.
    @Published private(set) var runSeconds: Int
    /// Free trial time used. It counts only with the app on screen and a started timer.
    @Published private(set) var trialUsed: TimeInterval

    private let defaults = UserDefaults.standard
    private var hapticTasks: [Task<Void, Never>] = []
    private var session: WKExtendedRuntimeSession?
    /// True when a new session must start as soon as the old one ends.
    private var sessionWanted = false
    /// Read by the notification delegate, which does not run on the main actor.
    nonisolated(unsafe) private var sceneActive = true
    nonisolated private static let log = Logger(subsystem: "com.cronorep.watchkitapp", category: "timer")
    private var countingSince: Date?
    private var askedForNotifications = false

    override init() {
        let saved = UserDefaults.standard.integer(forKey: Keys.rest)
        let rest = saved == 0 ? 90 : min(max(saved, Self.minRest), Self.maxRest)
        restSeconds = rest
        runSeconds = rest
        let savedLong = UserDefaults.standard.integer(forKey: Keys.longRest)
        longRestSeconds = savedLong == 0 ? 180 : min(max(savedLong, Self.minRest), Self.maxRest)
        // The bigger value wins: the Keychain survives a new install, and old
        // versions saved only to UserDefaults.
        let used = max(TrialKeychain.read() ?? 0, UserDefaults.standard.double(forKey: Keys.trialUsed))
        trialUsed = used
        TrialKeychain.write(used)
        super.init()
        UNUserNotificationCenter.current().delegate = self
    }

    var trialExpired: Bool { trialUsed >= Self.trialLimit }

    /// Example: "9 h 58 min" or "42 min".
    var trialRemainingText: String {
        let minutes = Int((max(Self.trialLimit - trialUsed, 0) / 60).rounded(.up))
        return minutes >= 60 ? "\(minutes / 60) h \(minutes % 60) min" : "\(minutes) min"
    }

    // MARK: Settings

    func setRest(_ seconds: Int) {
        restSeconds = min(max(seconds, Self.minRest), Self.maxRest)
        defaults.set(restSeconds, forKey: Keys.rest)
    }

    func changeRest(by delta: Int) {
        setRest(restSeconds + delta)
    }

    func setLongRest(_ seconds: Int) {
        longRestSeconds = min(max(seconds, Self.minRest), Self.maxRest)
        defaults.set(longRestSeconds, forKey: Keys.longRest)
    }

    func changeLongRest(by delta: Int) {
        setLongRest(longRestSeconds + delta)
    }

    // MARK: Timer

    /// `long` true: the rest uses the long rest time.
    func restart(long: Bool = false) {
        let now = Date()
        runSeconds = long ? longRestSeconds : restSeconds
        startedAt = now
        startCounting()

        // Short tick: the tap worked.
        WKInterfaceDevice.current().play(.click)

        let total = TimeInterval(runSeconds)
        scheduleHaptics(end: now.addingTimeInterval(total))
        scheduleNotification(after: total)
        startSession(until: now.addingTimeInterval(total))
    }

    /// Finish workout: back to the idle screen. No haptic and no notification come after this.
    func stop() {
        flushTrial()
        countingSince = nil
        startedAt = nil
        hapticTasks.forEach { $0.cancel() }
        hapticTasks = []
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [Self.notificationID])
        sessionWanted = false
        session?.invalidate()
    }

    /// Soft ticks at 5, 3, 2 and 1 seconds before the end (4 is skipped). Then the strong haptic.
    private func scheduleHaptics(end: Date) {
        hapticTasks.forEach { $0.cancel() }
        hapticTasks = []
        for secondsLeft in [5, 3, 2, 1, 0] {
            let delay = end.addingTimeInterval(-TimeInterval(secondsLeft)).timeIntervalSinceNow
            guard delay > 0 else { continue }
            let task = Task { [weak self] in
                try? await Task.sleep(nanoseconds: UInt64(delay * 1_000_000_000))
                guard !Task.isCancelled else { return }
                self?.playHaptic(isEnd: secondsLeft == 0)
            }
            hapticTasks.append(task)
        }
    }

    private func playHaptic(isEnd: Bool) {
        WKInterfaceDevice.current().play(isEnd ? .notification : .click)
        if isEnd {
            sessionWanted = false
            session?.invalidate()
        }
    }

    /// The session keeps the app running when the wrist is down.
    /// Only one session can run. A new one can start only after the old one ends,
    /// so the delegate starts it when the old one reports that it is invalid.
    private func startSession(until end: Date) {
        if let current = session {
            if current.state == .running {
                // The running session lasts long enough: keep it.
                if let expires = current.expirationDate, expires > end.addingTimeInterval(2) { return }
                sessionWanted = true
                current.invalidate()
                return
            }
            current.delegate = nil
            current.invalidate()
            session = nil
        }
        sessionWanted = false
        let newSession = WKExtendedRuntimeSession()
        newSession.delegate = self
        newSession.start()
        session = newSession
    }

    /// Backup for the end haptic: the system delivers it when the app is not running.
    private func scheduleNotification(after seconds: TimeInterval) {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [Self.notificationID])

        let content = UNMutableNotificationContent()
        content.title = "Rest is over"
        content.body = "Start your next set."
        content.sound = .default
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: max(seconds, 1), repeats: false)
        let request = UNNotificationRequest(identifier: Self.notificationID, content: content, trigger: trigger)

        if askedForNotifications {
            center.add(request)
        } else {
            askedForNotifications = true
            center.requestAuthorization(options: [.alert, .sound]) { granted, _ in
                if granted { center.add(request) }
            }
        }
    }

    /// App active on screen: the app plays its own haptic, so the banner stays hidden.
    /// Wrist down (app inactive): the app haptic can fail, so the system plays
    /// the notification sound and haptic.
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler(sceneActive ? [] : [.sound, .banner])
    }

    // MARK: Extended runtime session

    nonisolated func extendedRuntimeSessionDidStart(_ extendedRuntimeSession: WKExtendedRuntimeSession) {
        Self.log.info("session started")
    }

    nonisolated func extendedRuntimeSessionWillExpire(_ extendedRuntimeSession: WKExtendedRuntimeSession) {
        Self.log.info("session will expire")
    }

    nonisolated func extendedRuntimeSession(
        _ extendedRuntimeSession: WKExtendedRuntimeSession,
        didInvalidateWith reason: WKExtendedRuntimeSessionInvalidationReason,
        error: Error?
    ) {
        Self.log.error("session ended, reason \(reason.rawValue), error \(String(describing: error))")
        let ended = ObjectIdentifier(extendedRuntimeSession)
        Task { @MainActor in
            guard let current = self.session, ObjectIdentifier(current) == ended else { return }
            self.session = nil
            // A new rest started while this session was running: start its session now.
            if self.sessionWanted, let startedAt = self.startedAt {
                self.startSession(until: startedAt.addingTimeInterval(TimeInterval(self.runSeconds)))
            }
        }
    }

    // MARK: Free trial clock

    func sceneChanged(isActive: Bool) {
        sceneActive = isActive
        if isActive {
            if startedAt != nil { startCounting() }
        } else {
            flushTrial()
            countingSince = nil
        }
    }

    private func startCounting() {
        if countingSince == nil { countingSince = Date() }
    }

    /// Adds the time since the last flush to the total and saves it.
    func flushTrial() {
        guard let since = countingSince else { return }
        let now = Date()
        trialUsed += now.timeIntervalSince(since)
        countingSince = now
        defaults.set(trialUsed, forKey: Keys.trialUsed)
        TrialKeychain.write(trialUsed)
    }
}
