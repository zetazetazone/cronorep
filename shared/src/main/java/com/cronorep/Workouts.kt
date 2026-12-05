package com.cronorep

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The workout log of this device and the workout that is open now.
 * The rules are in [WorkoutMath]. The app never sends the log. On the phone the
 * user can share it as text ([WorkoutExport]).
 */
object Workouts {
    private const val PREFS = "cronorep"
    private const val KEY_HISTORY = "workout_history"
    private const val KEY_ACTIVE = "workout_active"

    /** Finished workouts, newest first. */
    var history by mutableStateOf<List<Workout>>(emptyList())
        private set

    /** Null = no workout is open. */
    var active by mutableStateOf<ActiveWorkout?>(null)
        private set

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        history = WorkoutMath.decodeHistory(prefs.getString(KEY_HISTORY, null) ?: "")
        active = WorkoutMath.decodeActive(prefs.getString(KEY_ACTIVE, null) ?: "")
        closeIfStale(context)
    }

    /** Call at each rest start. [restMs] is the rest time of this tap. */
    fun onRestTap(context: Context, restMs: Long, long: Boolean, nowMs: Long = System.currentTimeMillis()) {
        closeIfStale(context, nowMs)
        val open = active
        active = if (open == null) WorkoutMath.start(nowMs, restMs, long) else WorkoutMath.tap(open, nowMs, restMs, long)
        saveActive(context)
    }

    /** The open workout as it would be saved now. For the stats page. */
    fun preview(nowMs: Long = System.currentTimeMillis()): Workout? =
        active?.let { WorkoutMath.finish(it, nowMs, countLastSet = true) }

    /** Manual finish: the time after the rest end is the last set. */
    fun finish(context: Context, nowMs: Long = System.currentTimeMillis()) {
        // A workout that is already stale is closed at its rest end.
        closeIfStale(context, nowMs)
        val open = active ?: return
        history = WorkoutMath.append(history, WorkoutMath.finish(open, nowMs, countLastSet = true))
        active = null
        saveAll(context)
    }

    /** Closes a workout that had no tap for 30 minutes after its rest end. */
    fun closeIfStale(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val open = active ?: return
        if (!WorkoutMath.isStale(open, nowMs)) return
        WorkoutMath.closeStale(open, nowMs)?.let { history = WorkoutMath.append(history, it) }
        active = null
        saveAll(context)
    }

    /** Writes only the open workout. */
    private fun saveActive(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ACTIVE, active?.let { WorkoutMath.encodeActive(it) })
            .apply()
    }

    /** Writes the history and the open workout. */
    private fun saveAll(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_HISTORY, WorkoutMath.encodeHistory(history))
            .putString(KEY_ACTIVE, active?.let { WorkoutMath.encodeActive(it) })
            .apply()
    }
}

/** Example: "Sat 28 Nov 18:05". */
fun formatWorkoutStart(startMs: Long): String =
    SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault()).format(Date(startMs))
