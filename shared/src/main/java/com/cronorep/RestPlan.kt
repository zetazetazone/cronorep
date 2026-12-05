package com.cronorep

/** Rest times that make a planned workout fit in a session. [totalSeconds] is the planned session with these times. */
data class RestPlanResult(
    val restSeconds: Int,
    val longRestSeconds: Int,
    val totalSeconds: Int,
    /** The rest times are at the limit of the timer, so the session is shorter than asked. */
    val capped: Boolean,
)

/**
 * Pure rules of the session plan: the user gives the workout and the session
 * time, and gets the rest times. No Android code here, so unit tests run on the JVM.
 */
object RestPlan {
    /** Used when the log has no work times yet. */
    const val DEFAULT_WORK_SECONDS = 40

    /** One long rest is this many normal rests. The default times 3:00 and 1:30 have the same ratio. */
    const val LONG_FACTOR = 2

    /**
     * There is a normal rest between the sets of an exercise and a long rest
     * between exercises. The time that the sets do not use is divided over the
     * rests. Null = the plan does not fit, or it has no rest at all.
     */
    fun recommend(exercises: Int, setsPerExercise: Int, sessionSeconds: Int, workSeconds: Int): RestPlanResult? {
        if (exercises < 1 || setsPerExercise < 1) return null
        val sets = exercises * setsPerExercise
        val rests = exercises * (setsPerExercise - 1)
        val longRests = exercises - 1
        val parts = rests + LONG_FACTOR * longRests
        if (parts == 0) return null

        val free = sessionSeconds - sets * workSeconds
        val step = RestTimer.STEP_SECONDS
        // The long rest must also stay in the range of the timer.
        val longest = RestTimer.MAX_REST_SECONDS / LONG_FACTOR
        val exact = free / parts / step * step
        if (free < 0 || exact < RestTimer.MIN_REST_SECONDS) return null

        val rest = minOf(exact, longest)
        val longRest = rest * LONG_FACTOR
        return RestPlanResult(
            restSeconds = rest,
            longRestSeconds = longRest,
            totalSeconds = sets * workSeconds + rests * rest + longRests * longRest,
            capped = exact > longest,
        )
    }

    /** The usual time of one set in the log, to the nearest timer step. Null = the log has no work times. */
    fun averageWorkSeconds(history: List<Workout>): Int? {
        val works = history.flatMap { it.sets }.map { it.workMs }.filter { it > 0L }
        if (works.isEmpty()) return null
        val step = RestTimer.STEP_SECONDS
        val average = works.average() / 1000.0
        return (Math.round(average / step).toInt() * step).coerceAtLeast(step)
    }
}
