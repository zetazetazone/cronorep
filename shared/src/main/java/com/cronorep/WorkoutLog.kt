package com.cronorep

/** One set: the work before the tap and the rest after it. */
data class SetEntry(
    /** Time from the end of the last rest to the tap. 0 = not known (the first set). */
    val workMs: Long,
    val restMs: Long,
    /** The rest after this set was a long rest: the last set of an exercise. */
    val longRest: Boolean,
)

/** A finished gym session. */
data class Workout(val startMs: Long, val endMs: Long, val sets: List<SetEntry>) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
    val workMs: Long get() = sets.sumOf { it.workMs }
    val restMs: Long get() = sets.sumOf { it.restMs }

    /** The number of groups when the set list is cut after each long rest. */
    val exercises: Int
        get() {
            if (sets.isEmpty()) return 0
            val cuts = sets.count { it.longRest }
            return if (sets.last().longRest) cuts else cuts + 1
        }
}

/**
 * The workout that is open now. Its last set is "open": the rest of that set
 * runs or is over, and the next tap closes the set.
 */
data class ActiveWorkout(
    /** Wall clock time of the first tap. */
    val startMs: Long,
    /** The closed sets. The open set is not in this list. */
    val sets: List<SetEntry>,
    val openWorkMs: Long,
    val openLong: Boolean,
    /** Rest time of the open set from rests that the user started again. */
    val openRestMs: Long,
    /** Wall clock time of the last tap. */
    val restStartMs: Long,
    /** Rest time of the last tap. */
    val restPlannedMs: Long,
) {
    val restEndMs: Long get() = restStartMs + restPlannedMs

    /** Number of the open set, from 1. */
    val setNumber: Int get() = sets.size + 1
}

data class Totals(val workouts: Int, val workMs: Long, val restMs: Long)

/**
 * Pure rules of the workout log. No Android code here, so unit tests run on
 * the JVM. All times are wall clock milliseconds.
 */
object WorkoutMath {
    /** No tap for this long after the rest end: the workout is over. */
    const val GAP_MS = 30 * 60 * 1000L
    const val MAX_WORKOUTS = 100
    const val WEEK_MS = 7 * 24 * 60 * 60 * 1000L

    /** The first tap: set 1 is done. Its work time is not known. */
    fun start(nowMs: Long, restMs: Long, long: Boolean) = ActiveWorkout(
        startMs = nowMs,
        sets = emptyList(),
        openWorkMs = 0L,
        openLong = long,
        openRestMs = 0L,
        restStartMs = nowMs,
        restPlannedMs = restMs,
    )

    /**
     * A tap during a rest starts the rest again and adds no set. A tap after
     * the rest end closes the open set and opens the next one. The last tap
     * decides the long rest mark.
     */
    fun tap(active: ActiveWorkout, nowMs: Long, restMs: Long, long: Boolean): ActiveWorkout =
        if (nowMs < active.restEndMs) {
            active.copy(
                openLong = long,
                openRestMs = active.openRestMs + (nowMs - active.restStartMs).coerceAtLeast(0L),
                restStartMs = nowMs,
                restPlannedMs = restMs,
            )
        } else {
            active.copy(
                sets = active.sets + closedSet(active),
                openWorkMs = nowMs - active.restEndMs,
                openLong = long,
                openRestMs = 0L,
                restStartMs = nowMs,
                restPlannedMs = restMs,
            )
        }

    fun isStale(active: ActiveWorkout, nowMs: Long): Boolean = nowMs - active.restEndMs > GAP_MS

    /**
     * Closes the workout. [countLastSet] true (manual finish): the time after the
     * rest end is one last set. False (stale workout): that time is dropped and
     * the workout ends at the rest end.
     */
    fun finish(active: ActiveWorkout, nowMs: Long, countLastSet: Boolean): Workout {
        if (nowMs < active.restEndMs) {
            val restMs = active.openRestMs + (nowMs - active.restStartMs).coerceAtLeast(0L)
            return Workout(
                active.startMs,
                maxOf(nowMs, active.startMs),
                active.sets + SetEntry(active.openWorkMs, restMs, active.openLong),
            )
        }
        val closed = active.sets + closedSet(active)
        return if (countLastSet && nowMs > active.restEndMs) {
            Workout(active.startMs, nowMs, closed + SetEntry(nowMs - active.restEndMs, 0L, false))
        } else {
            Workout(active.startMs, active.restEndMs, closed)
        }
    }

    /**
     * A stale workout as it is saved: closed at the rest end, the time after it dropped.
     * Null = fewer than 2 sets. One tap and nothing more is not a workout.
     */
    fun closeStale(active: ActiveWorkout, nowMs: Long): Workout? =
        finish(active, nowMs, countLastSet = false).takeIf { it.sets.size >= 2 }

    /** The open set with its full rest time. */
    private fun closedSet(active: ActiveWorkout) =
        SetEntry(active.openWorkMs, active.openRestMs + active.restPlannedMs, active.openLong)

    /** Newest first. Keeps the newest [MAX_WORKOUTS]. */
    fun append(history: List<Workout>, workout: Workout): List<Workout> =
        (listOf(workout) + history).take(MAX_WORKOUTS)

    /** The workouts that started at [sinceMs] or later. */
    fun totalsSince(history: List<Workout>, sinceMs: Long): Totals {
        val recent = history.filter { it.startMs >= sinceMs }
        return Totals(recent.size, recent.sumOf { it.workMs }, recent.sumOf { it.restMs })
    }

    /**
     * The workout time of each day, for a bar chart. [dayStarts] are the starts of
     * the days, oldest first. A workout counts for the day that it started in.
     * The last day has no end.
     */
    fun durationByDay(history: List<Workout>, dayStarts: List<Long>): List<Long> {
        val totals = LongArray(dayStarts.size)
        for (workout in history) {
            val day = dayStarts.indexOfLast { it <= workout.startMs }
            if (day >= 0) totals[day] += workout.durationMs
        }
        return totals.toList()
    }

    /** Under 1 hour: "12:34". Longer: "1 h 05 min". */
    fun formatDuration(ms: Long): String {
        val seconds = ms.coerceAtLeast(0L) / 1000
        return if (seconds < 3600) {
            "%d:%02d".format(seconds / 60, seconds % 60)
        } else {
            "%d h %02d min".format(seconds / 3600, seconds % 3600 / 60)
        }
    }

    /** "1 set", "2 sets". */
    fun plural(count: Int, word: String): String = if (count == 1) "$count $word" else "$count ${word}s"

    // Text codec. org.json is not used: it is a stub in local unit tests.
    // A workout is one line: "start,end|work,rest,long|work,rest,long".
    // The open workout: "start,openWork,openLong,openRest,restStart,restPlanned|work,rest,long".

    fun encodeHistory(history: List<Workout>): String =
        history.joinToString("\n") { "${it.startMs},${it.endMs}" + encodeSets(it.sets) }

    /** A line that cannot be read is skipped. */
    fun decodeHistory(text: String): List<Workout> = text.lines().mapNotNull { decodeWorkout(it) }

    fun encodeActive(active: ActiveWorkout): String =
        "${active.startMs},${active.openWorkMs},${flag(active.openLong)},${active.openRestMs}," +
            "${active.restStartMs},${active.restPlannedMs}" + encodeSets(active.sets)

    fun decodeActive(text: String): ActiveWorkout? {
        val parts = text.split("|")
        val head = parts[0].split(",")
        if (head.size != 6) return null
        return ActiveWorkout(
            startMs = head[0].toLongOrNull() ?: return null,
            sets = decodeSets(parts.drop(1)) ?: return null,
            openWorkMs = head[1].toLongOrNull() ?: return null,
            openLong = head[2] == "1",
            openRestMs = head[3].toLongOrNull() ?: return null,
            restStartMs = head[4].toLongOrNull() ?: return null,
            restPlannedMs = head[5].toLongOrNull() ?: return null,
        )
    }

    private fun decodeWorkout(line: String): Workout? {
        val parts = line.split("|")
        val head = parts[0].split(",")
        if (head.size != 2) return null
        val sets = decodeSets(parts.drop(1)) ?: return null
        if (sets.isEmpty()) return null
        return Workout(head[0].toLongOrNull() ?: return null, head[1].toLongOrNull() ?: return null, sets)
    }

    private fun flag(value: Boolean) = if (value) 1 else 0

    private fun encodeSets(sets: List<SetEntry>): String =
        sets.joinToString("") { "|${it.workMs},${it.restMs},${flag(it.longRest)}" }

    /** Null = one of the parts cannot be read. */
    private fun decodeSets(parts: List<String>): List<SetEntry>? = parts.map { part ->
        val fields = part.split(",")
        if (fields.size != 3) return null
        SetEntry(fields[0].toLongOrNull() ?: return null, fields[1].toLongOrNull() ?: return null, fields[2] == "1")
    }
}
