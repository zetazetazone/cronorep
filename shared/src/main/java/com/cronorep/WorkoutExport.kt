package com.cronorep

/**
 * The workout log as plain text, for the user to share with an AI assistant.
 * Pure text rules: no Android code here, so unit tests run on the JVM.
 */
object WorkoutExport {
    /** The first lines of the text. The user can change them before sending. */
    const val QUESTION =
        "This is my gym log from CronoRep, a rest timer app. Look at my work times and my rest times. " +
            "Tell me what you see and how I can train better."

    /** [history] is newest first. [formatStart] makes the date of a workout from its start time. */
    fun text(
        history: List<Workout>,
        restSeconds: Int,
        longRestSeconds: Int,
        formatStart: (Long) -> String,
    ): String = buildString {
        appendLine(QUESTION)
        appendLine()
        appendLine("How to read the log:")
        appendLine("- One line for each set: set number, work seconds, rest seconds.")
        appendLine("- \"long\" marks a long rest. It comes after the last set of an exercise.")
        appendLine("- Work is the time from the end of a rest to my next tap. \"-\" means not known.")
        appendLine("- The app does not know the exercise names or the weights.")
        appendLine()
        appendLine("Rest setting: $restSeconds s. Long rest setting: $longRestSeconds s.")
        appendLine("Workouts: ${history.size}, newest first.")
        for (workout in history) {
            appendLine()
            appendLine("Workout: ${formatStart(workout.startMs)}")
            appendLine(
                "Duration ${WorkoutMath.formatDuration(workout.durationMs)}. " +
                    "${WorkoutMath.plural(workout.sets.size, "set")}. " +
                    "${WorkoutMath.plural(workout.exercises, "exercise")}. " +
                    "Work ${WorkoutMath.formatDuration(workout.workMs)}. " +
                    "Rest ${WorkoutMath.formatDuration(workout.restMs)}."
            )
            workout.sets.forEachIndexed { index, set ->
                appendLine("${index + 1}, ${seconds(set.workMs)}, ${seconds(set.restMs)}" + if (set.longRest) ", long" else "")
            }
        }
    }.trimEnd()

    /** Whole seconds. 0 = not known. */
    private fun seconds(ms: Long): String = if (ms > 0L) ((ms + 500) / 1000).toString() else "-"
}
