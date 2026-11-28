import SwiftUI

/// The workout log: the open workout, the last 7 days and the list.
/// A tap on a workout shows its sets.
struct StatsView: View {
    @EnvironmentObject private var workouts: Workouts
    @EnvironmentObject private var timer: RestTimer

    var body: some View {
        NavigationStack {
            List {
                if let now = workouts.preview() {
                    Section("Now") {
                        WorkoutNumbers(workout: now)
                        Button("Finish workout") {
                            workouts.finish()
                            timer.stop()
                        }
                        .tint(Color.goOrange)
                    }
                }

                Section("Last 7 days") {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(WorkoutMath.plural(week.workouts, "workout"))
                            .font(.system(size: 14))
                        Text("work \(WorkoutMath.formatDuration(week.work)) · rest \(WorkoutMath.formatDuration(week.rest))")
                            .font(.system(size: 12))
                            .foregroundStyle(Color.dim)
                    }
                }

                Section("Workouts") {
                    if workouts.history.isEmpty && workouts.active == nil {
                        Text("No workouts yet. Tap after each set. Press End when you finish.")
                            .font(.system(size: 12))
                            .foregroundStyle(Color.dim)
                    }
                    ForEach(workouts.history) { workout in
                        NavigationLink {
                            SetsView(workout: workout)
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(workout.start.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).hour().minute()))
                                    .font(.system(size: 14))
                                WorkoutNumbers(workout: workout)
                            }
                        }
                    }
                }
            }
            .navigationTitle("Stats")
        }
        .onAppear { workouts.closeIfStale() }
    }

    private var week: (workouts: Int, work: TimeInterval, rest: TimeInterval) {
        WorkoutMath.totals(workouts.history, since: Date().addingTimeInterval(-WorkoutMath.week))
    }
}

/// Duration, sets, exercises, work time and rest time of one workout.
private struct WorkoutNumbers: View {
    let workout: Workout

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text("\(WorkoutMath.formatDuration(workout.duration)) · \(WorkoutMath.plural(workout.sets.count, "set")) · \(workout.exercises) ex")
            Text("work \(WorkoutMath.formatDuration(workout.work)) · rest \(WorkoutMath.formatDuration(workout.rest))")
        }
        .font(.system(size: 12))
        .foregroundStyle(Color.dim)
    }
}

/// The sets of one workout: number, work time, rest time. A long rest is orange.
struct SetsView: View {
    let workout: Workout

    var body: some View {
        List {
            Section("Set · Work · Rest") {
                ForEach(Array(workout.sets.enumerated()), id: \.offset) { index, entry in
                    HStack {
                        Text("\(index + 1)")
                            .foregroundStyle(Color.dim)
                            .frame(width: 26, alignment: .leading)
                        Text(entry.work > 0 ? WorkoutMath.formatDuration(entry.work) : "–")
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Text(entry.rest > 0 ? WorkoutMath.formatDuration(entry.rest) : "–")
                            .foregroundStyle(entry.longRest ? Color.goOrange : Color.restGreen)
                    }
                    .font(.system(size: 14))
                    .monospacedDigit()
                }
            }
        }
        .navigationTitle("Sets")
    }
}
