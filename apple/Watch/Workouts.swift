import Foundation
import SwiftUI

/// One set: the work before the tap and the rest after it.
struct SetEntry: Codable, Equatable {
    /// Time from the end of the last rest to the tap. 0 = not known (the first set).
    var work: TimeInterval
    var rest: TimeInterval
    /// The rest after this set was a long rest: the last set of an exercise.
    var longRest: Bool
}

/// A finished gym session.
struct Workout: Codable, Equatable, Identifiable {
    var start: Date
    var end: Date
    var sets: [SetEntry]

    var id: Date { start }
    var duration: TimeInterval { max(end.timeIntervalSince(start), 0) }
    var work: TimeInterval { sets.reduce(0) { $0 + $1.work } }
    var rest: TimeInterval { sets.reduce(0) { $0 + $1.rest } }

    /// The number of groups when the set list is cut after each long rest.
    var exercises: Int {
        guard let last = sets.last else { return 0 }
        let cuts = sets.filter { $0.longRest }.count
        return last.longRest ? cuts : cuts + 1
    }
}

/// The workout that is open now. Its last set is "open": the rest of that set
/// runs or is over, and the next tap closes the set.
struct ActiveWorkout: Codable, Equatable {
    /// Time of the first tap.
    var start: Date
    /// The closed sets. The open set is not in this list.
    var sets: [SetEntry]
    var openWork: TimeInterval
    var openLong: Bool
    /// Rest time of the open set from rests that the user started again.
    var openRest: TimeInterval
    /// Time of the last tap.
    var restStart: Date
    /// Rest time of the last tap.
    var restPlanned: TimeInterval

    var restEnd: Date { restStart.addingTimeInterval(restPlanned) }
    /// Number of the open set, from 1.
    var setNumber: Int { sets.count + 1 }
}

/// Pure rules of the workout log. The same rules as the Android apps
/// (shared/WorkoutLog.kt), which has the unit tests.
enum WorkoutMath {
    /// No tap for this long after the rest end: the workout is over.
    static let gap: TimeInterval = 30 * 60
    static let maxWorkouts = 100
    static let week: TimeInterval = 7 * 24 * 60 * 60

    /// The first tap: set 1 is done. Its work time is not known.
    static func start(now: Date, rest: TimeInterval, long: Bool) -> ActiveWorkout {
        ActiveWorkout(
            start: now,
            sets: [],
            openWork: 0,
            openLong: long,
            openRest: 0,
            restStart: now,
            restPlanned: rest
        )
    }

    /// A tap during a rest starts the rest again and adds no set. A tap after
    /// the rest end closes the open set and opens the next one. The last tap
    /// decides the long rest mark.
    static func tap(_ active: ActiveWorkout, now: Date, rest: TimeInterval, long: Bool) -> ActiveWorkout {
        var next = active
        if now < active.restEnd {
            next.openRest = active.openRest + max(now.timeIntervalSince(active.restStart), 0)
        } else {
            next.sets.append(closedSet(active))
            next.openWork = now.timeIntervalSince(active.restEnd)
            next.openRest = 0
        }
        next.openLong = long
        next.restStart = now
        next.restPlanned = rest
        return next
    }

    static func isStale(_ active: ActiveWorkout, now: Date) -> Bool {
        now.timeIntervalSince(active.restEnd) > gap
    }

    /// Closes the workout. `countLastSet` true (manual finish): the time after the
    /// rest end is one last set. False (stale workout): that time is dropped and
    /// the workout ends at the rest end.
    static func finish(_ active: ActiveWorkout, now: Date, countLastSet: Bool) -> Workout {
        var sets = active.sets
        if now < active.restEnd {
            let rest = active.openRest + max(now.timeIntervalSince(active.restStart), 0)
            sets.append(SetEntry(work: active.openWork, rest: rest, longRest: active.openLong))
            return Workout(start: active.start, end: max(now, active.start), sets: sets)
        }
        sets.append(closedSet(active))
        if countLastSet && now > active.restEnd {
            sets.append(SetEntry(work: now.timeIntervalSince(active.restEnd), rest: 0, longRest: false))
            return Workout(start: active.start, end: now, sets: sets)
        }
        return Workout(start: active.start, end: active.restEnd, sets: sets)
    }

    /// A stale workout as it is saved: closed at the rest end, the time after it dropped.
    /// Nil = fewer than 2 sets. One tap and nothing more is not a workout.
    static func closeStale(_ active: ActiveWorkout, now: Date) -> Workout? {
        let workout = finish(active, now: now, countLastSet: false)
        return workout.sets.count >= 2 ? workout : nil
    }

    /// The open set with its full rest time.
    private static func closedSet(_ active: ActiveWorkout) -> SetEntry {
        SetEntry(work: active.openWork, rest: active.openRest + active.restPlanned, longRest: active.openLong)
    }

    /// Newest first. Keeps the newest `maxWorkouts`.
    static func append(_ history: [Workout], _ workout: Workout) -> [Workout] {
        Array(([workout] + history).prefix(maxWorkouts))
    }

    /// The workouts that started at `since` or later.
    static func totals(_ history: [Workout], since: Date) -> (workouts: Int, work: TimeInterval, rest: TimeInterval) {
        let recent = history.filter { $0.start >= since }
        return (recent.count, recent.reduce(0) { $0 + $1.work }, recent.reduce(0) { $0 + $1.rest })
    }

    /// Under 1 hour: "12:34". Longer: "1 h 05 min".
    static func formatDuration(_ seconds: TimeInterval) -> String {
        let total = Int(max(seconds, 0))
        if total < 3600 { return formatTime(total) }
        return String(format: "%d h %02d min", total / 3600, total % 3600 / 60)
    }

    /// "1 set", "2 sets".
    static func plural(_ count: Int, _ word: String) -> String {
        count == 1 ? "\(count) \(word)" : "\(count) \(word)s"
    }
}

/// The workout log of this watch and the workout that is open now.
/// The log never leaves the watch.
@MainActor
final class Workouts: ObservableObject {
    private enum Keys {
        static let history = "workout_history"
        static let active = "workout_active"
    }

    /// Finished workouts, newest first.
    @Published private(set) var history: [Workout]
    /// Nil = no workout is open.
    @Published private(set) var active: ActiveWorkout?

    private let defaults = UserDefaults.standard

    init() {
        history = Self.read([Workout].self, key: Keys.history) ?? []
        active = Self.read(ActiveWorkout.self, key: Keys.active)
        closeIfStale()
    }

    /// Call at each rest start. `rest` is the rest time of this tap, in seconds.
    func restTap(rest: Int, long: Bool, now: Date = Date()) {
        closeIfStale(now: now)
        let seconds = TimeInterval(rest)
        if let open = active {
            active = WorkoutMath.tap(open, now: now, rest: seconds, long: long)
        } else {
            active = WorkoutMath.start(now: now, rest: seconds, long: long)
        }
        saveActive()
    }

    /// The open workout as it would be saved now. For the stats page.
    func preview(now: Date = Date()) -> Workout? {
        guard let open = active else { return nil }
        return WorkoutMath.finish(open, now: now, countLastSet: true)
    }

    /// Manual finish: the time after the rest end is the last set.
    func finish(now: Date = Date()) {
        // A workout that is already stale is closed at its rest end.
        closeIfStale(now: now)
        guard let open = active else { return }
        history = WorkoutMath.append(history, WorkoutMath.finish(open, now: now, countLastSet: true))
        active = nil
        saveAll()
    }

    /// Closes a workout that had no tap for 30 minutes after its rest end.
    func closeIfStale(now: Date = Date()) {
        guard let open = active, WorkoutMath.isStale(open, now: now) else { return }
        if let workout = WorkoutMath.closeStale(open, now: now) {
            history = WorkoutMath.append(history, workout)
        }
        active = nil
        saveAll()
    }

    /// Writes the history and the open workout.
    private func saveAll() {
        if let data = try? JSONEncoder().encode(history) {
            defaults.set(data, forKey: Keys.history)
        }
        saveActive()
    }

    /// Writes only the open workout.
    private func saveActive() {
        if let open = active, let data = try? JSONEncoder().encode(open) {
            defaults.set(data, forKey: Keys.active)
        } else {
            defaults.removeObject(forKey: Keys.active)
        }
    }

    /// Data that cannot be read gives nil.
    private static func read<T: Decodable>(_ type: T.Type, key: String) -> T? {
        guard let data = UserDefaults.standard.data(forKey: key) else { return nil }
        return try? JSONDecoder().decode(type, from: data)
    }
}
