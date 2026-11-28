# Workout Log and Stats Page Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** The apps keep a log of each gym session (sets, work time, rest time) and show it on a stats page. A Long rest button and an End button make the log accurate.

**Architecture:** Pure rules live in `shared/WorkoutLog.kt` (`WorkoutMath`), with JVM unit tests. `shared/Workouts.kt` holds the Compose state and saves to SharedPreferences. The Wear OS app and the phone app each get a button row on the timer screen and a stats page. The Apple Watch app gets the same rules in Swift (`Workouts.swift`) and SwiftUI views.

**Tech Stack:** Kotlin, Jetpack Compose (Wear Compose Material 1.4.1, Material 3), JUnit 4, SharedPreferences. Swift 5, SwiftUI (watchOS 10), Codable, UserDefaults.

Spec: `docs/superpowers/specs/2026-11-28-workout-stats-design.md`

## Global Constraints

- A tap anywhere still means "set done, start the rest". No extra tap per set.
- Stale gap: 30 minutes after the rest end (`GAP_MS = 1_800_000`, Swift `gap = 1800`).
- The log keeps the newest 100 workouts. Newest first.
- Default long rest: 180 s. Limits and step: the same as the rest time (10 s to 600 s, 5 s steps).
- SharedPreferences file: `cronorep`. Keys: `workout_history`, `workout_active`, `long_rest_seconds`. The same key names in `UserDefaults` on Apple Watch.
- No new library on any platform. No network call. The log never leaves the device.
- The trial, the paywall and the version numbers do not change.
- Minimalist mode hides the button row on the timer screen.
- Code comments use the project's plain, short English style (see the existing files).
- Git: work on the branch `feat/workout-stats`. Conventional Commits. Stage files by path (never `git add .`). End each commit message with `Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>`. Do not push.
- Build tools: this is Windows with Git Bash. `JAVA_HOME` is set. Use `./gradlew`. There is no Swift compiler here: Swift code cannot be built in this workspace.
- Do not run any release build (`assembleRelease`, `bundleRelease`). Debug builds only.

## File Map

| File | Job |
| --- | --- |
| `shared/src/main/java/com/cronorep/WorkoutLog.kt` (new) | Data classes and `WorkoutMath`: the rules, the text codec, the formats. Pure Kotlin. |
| `shared/src/test/java/com/cronorep/WorkoutMathTest.kt` (new) | Unit tests of the rules. |
| `shared/src/main/java/com/cronorep/Workouts.kt` (new) | Compose state (`history`, `active`), load and save. |
| `shared/src/main/java/com/cronorep/RestTimer.kt` | Long rest time. |
| `app/src/main/java/com/cronorep/WorkoutScreens.kt` (new) | Wear OS: button row, stats page, sets list, settings page. |
| `app/src/main/java/com/cronorep/MainActivity.kt` | Wear OS: wiring. |
| `mobile/src/main/java/com/cronorep/mobile/StatsScreen.kt` (new) | Phone: stats page and sets list. |
| `mobile/src/main/java/com/cronorep/mobile/MainActivity.kt`, `TimerScreen.kt`, `SettingsScreen.kt` | Phone: wiring, buttons, long rest time. |
| `apple/Watch/Workouts.swift` (new) | Apple Watch: model, rules, store. |
| `apple/Watch/StatsViews.swift` (new) | Apple Watch: stats page and sets list. |
| `apple/Watch/RestTimer.swift`, `Views.swift`, `CronoRepApp.swift` | Apple Watch: long rest, stop, buttons, wiring. |
| `README.md`, `README.es.md`, `docs/store/privacy-policy.html` | True text. |

---

### Task 1: Shared rules, tests and store

**Files:**
- Create: `shared/src/main/java/com/cronorep/WorkoutLog.kt`
- Create: `shared/src/test/java/com/cronorep/WorkoutMathTest.kt`
- Create: `shared/src/main/java/com/cronorep/Workouts.kt`
- Modify: `shared/src/main/java/com/cronorep/RestTimer.kt`

**Interfaces:**
- Consumes: nothing.
- Produces (all in package `com.cronorep`):
  - `data class SetEntry(val workMs: Long, val restMs: Long, val longRest: Boolean)`
  - `data class Workout(val startMs: Long, val endMs: Long, val sets: List<SetEntry>)` with `durationMs: Long`, `workMs: Long`, `restMs: Long`, `exercises: Int`
  - `data class ActiveWorkout(...)` with `restEndMs: Long`, `setNumber: Int`
  - `data class Totals(val workouts: Int, val workMs: Long, val restMs: Long)`
  - `object WorkoutMath`: `GAP_MS`, `MAX_WORKOUTS`, `WEEK_MS`, `start`, `tap`, `isStale`, `finish`, `append`, `totalsSince(history, sinceMs): Totals`, `formatDuration(ms: Long): String`, `plural(count: Int, word: String): String`, `encodeHistory`, `decodeHistory`, `encodeActive`, `decodeActive`
  - `object Workouts`: `history: List<Workout>`, `active: ActiveWorkout?`, `load(context)`, `onRestTap(context, restMs: Long, long: Boolean)`, `preview(nowMs): Workout?`, `finish(context)`, `closeIfStale(context)`
  - `fun formatWorkoutStart(startMs: Long): String`
  - `RestTimer.longRestSeconds: Int`, `RestTimer.changeLongRest(context, deltaSeconds: Int)`, `RestTimer.setLongRest(context, seconds: Int)`

- [ ] **Step 1: Write the failing tests**

Create `shared/src/test/java/com/cronorep/WorkoutMathTest.kt`:

```kotlin
package com.cronorep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutMathTest {

    private val rest = 90_000L
    private val longRest = 180_000L

    private fun set(long: Boolean = false) = SetEntry(10_000L, 90_000L, long)

    @Test
    fun firstTapStartsAWorkoutWithAnOpenFirstSet() {
        val active = WorkoutMath.start(1_000L, rest, false)
        assertEquals(1_000L, active.startMs)
        assertEquals(1, active.setNumber)
        assertEquals(0L, active.openWorkMs)
        assertEquals(91_000L, active.restEndMs)
        assertTrue(active.sets.isEmpty())
    }

    @Test
    fun tapAfterTheRestEndClosesTheSetAndCountsTheWork() {
        var active = WorkoutMath.start(0L, rest, false)
        // 40 s after the rest end.
        active = WorkoutMath.tap(active, 130_000L, rest, false)
        assertEquals(listOf(SetEntry(0L, 90_000L, false)), active.sets)
        assertEquals(40_000L, active.openWorkMs)
        assertEquals(2, active.setNumber)
        assertEquals(220_000L, active.restEndMs)
    }

    @Test
    fun tapDuringARestStartsTheRestAgainAndAddsNoSet() {
        var active = WorkoutMath.start(0L, rest, false)
        active = WorkoutMath.tap(active, 30_000L, rest, false)
        assertTrue(active.sets.isEmpty())
        assertEquals(30_000L, active.openRestMs)
        assertEquals(120_000L, active.restEndMs)
        // The next tap after the rest end: the set has both rest parts.
        active = WorkoutMath.tap(active, 150_000L, rest, false)
        assertEquals(listOf(SetEntry(0L, 120_000L, false)), active.sets)
        assertEquals(30_000L, active.openWorkMs)
    }

    @Test
    fun theLastTapDecidesTheLongRestMark() {
        var active = WorkoutMath.start(0L, rest, false)
        active = WorkoutMath.tap(active, 10_000L, longRest, true)
        assertTrue(active.openLong)
        assertEquals(190_000L, active.restEndMs)
        active = WorkoutMath.tap(active, 20_000L, rest, false)
        assertFalse(active.openLong)
        assertEquals(110_000L, active.restEndMs)
    }

    @Test
    fun aLongRestTapAfterTheRestEndMarksTheNewSet() {
        var active = WorkoutMath.start(0L, rest, false)
        active = WorkoutMath.tap(active, 100_000L, longRest, true)
        assertEquals(listOf(SetEntry(0L, 90_000L, false)), active.sets)
        assertTrue(active.openLong)
        val workout = WorkoutMath.finish(active, 100_000L + longRest, countLastSet = true)
        assertEquals(SetEntry(10_000L, 180_000L, true), workout.sets[1])
    }

    @Test
    fun manualFinishDuringARestKeepsTheRestThatPassed() {
        val active = WorkoutMath.start(0L, rest, false)
        assertEquals(
            Workout(0L, 20_000L, listOf(SetEntry(0L, 20_000L, false))),
            WorkoutMath.finish(active, 20_000L, countLastSet = true),
        )
    }

    @Test
    fun manualFinishAfterTheRestEndAddsTheLastSet() {
        val active = WorkoutMath.start(0L, rest, false)
        assertEquals(
            Workout(0L, 150_000L, listOf(SetEntry(0L, 90_000L, false), SetEntry(60_000L, 0L, false))),
            WorkoutMath.finish(active, 150_000L, countLastSet = true),
        )
    }

    @Test
    fun automaticFinishDropsTheTimeAfterTheRestEnd() {
        val active = WorkoutMath.start(0L, rest, false)
        assertEquals(
            Workout(0L, 90_000L, listOf(SetEntry(0L, 90_000L, false))),
            WorkoutMath.finish(active, 150_000L, countLastSet = false),
        )
    }

    @Test
    fun staleAfterThirtyMinutesPastTheRestEnd() {
        val active = WorkoutMath.start(0L, rest, false)
        assertFalse(WorkoutMath.isStale(active, 90_000L + WorkoutMath.GAP_MS))
        assertTrue(WorkoutMath.isStale(active, 90_000L + WorkoutMath.GAP_MS + 1))
    }

    @Test
    fun aClockThatJumpsBackGivesZero() {
        val active = WorkoutMath.start(100_000L, rest, false)
        assertEquals(0L, WorkoutMath.tap(active, 50_000L, rest, false).openRestMs)
        val workout = WorkoutMath.finish(active, 50_000L, countLastSet = true)
        assertEquals(0L, workout.sets[0].restMs)
        assertEquals(0L, workout.durationMs)
    }

    @Test
    fun exercisesAreTheGroupsBetweenLongRests() {
        assertEquals(0, Workout(0L, 1L, emptyList()).exercises)
        assertEquals(1, Workout(0L, 1L, listOf(set(), set())).exercises)
        assertEquals(1, Workout(0L, 1L, listOf(set(), set(long = true))).exercises)
        assertEquals(2, Workout(0L, 1L, listOf(set(), set(long = true), set(), set())).exercises)
        assertEquals(3, Workout(0L, 1L, listOf(set(long = true), set(long = true), set())).exercises)
    }

    @Test
    fun aWorkoutAddsUpItsSets() {
        val workout = Workout(1_000L, 301_000L, listOf(SetEntry(0L, 90_000L, false), SetEntry(40_000L, 90_000L, false)))
        assertEquals(300_000L, workout.durationMs)
        assertEquals(40_000L, workout.workMs)
        assertEquals(180_000L, workout.restMs)
    }

    @Test
    fun appendPutsTheNewestFirstAndKeepsOneHundred() {
        var history = emptyList<Workout>()
        for (i in 1..105) history = WorkoutMath.append(history, Workout(i.toLong(), i + 1L, listOf(set())))
        assertEquals(WorkoutMath.MAX_WORKOUTS, history.size)
        assertEquals(105L, history.first().startMs)
        assertEquals(6L, history.last().startMs)
    }

    @Test
    fun totalsSinceCountsOnlyNewerWorkouts() {
        val history = listOf(
            Workout(5_000L, 6_000L, listOf(SetEntry(1_000L, 2_000L, false))),
            Workout(3_000L, 4_000L, listOf(SetEntry(10L, 20L, false), SetEntry(30L, 40L, false))),
            Workout(1_000L, 2_000L, listOf(SetEntry(7L, 7L, false))),
        )
        assertEquals(Totals(2, 1_040L, 2_060L), WorkoutMath.totalsSince(history, 3_000L))
        assertEquals(Totals(0, 0L, 0L), WorkoutMath.totalsSince(history, 9_000L))
    }

    @Test
    fun formatDurationUsesMinutesThenHours() {
        assertEquals("0:00", WorkoutMath.formatDuration(0L))
        assertEquals("0:00", WorkoutMath.formatDuration(-5L))
        assertEquals("0:59", WorkoutMath.formatDuration(59_999L))
        assertEquals("12:34", WorkoutMath.formatDuration(754_000L))
        assertEquals("59:59", WorkoutMath.formatDuration(3_599_000L))
        assertEquals("1 h 00 min", WorkoutMath.formatDuration(3_600_000L))
        assertEquals("1 h 05 min", WorkoutMath.formatDuration(3_900_000L))
    }

    @Test
    fun pluralAddsAnSForEveryCountButOne() {
        assertEquals("0 sets", WorkoutMath.plural(0, "set"))
        assertEquals("1 set", WorkoutMath.plural(1, "set"))
        assertEquals("2 workouts", WorkoutMath.plural(2, "workout"))
    }

    @Test
    fun historyCodecGivesTheSameListBack() {
        val history = listOf(
            Workout(5_000L, 6_000L, listOf(SetEntry(0L, 90_000L, false), SetEntry(40_000L, 180_000L, true))),
            Workout(1_000L, 2_000L, listOf(SetEntry(7L, 8L, false))),
        )
        assertEquals("5000,6000|0,90000,0|40000,180000,1\n1000,2000|7,8,0", WorkoutMath.encodeHistory(history))
        assertEquals(history, WorkoutMath.decodeHistory(WorkoutMath.encodeHistory(history)))
        assertEquals(emptyList<Workout>(), WorkoutMath.decodeHistory(""))
    }

    @Test
    fun historyCodecSkipsLinesItCannotRead() {
        val decoded = WorkoutMath.decodeHistory("junk\n5,9|1,2,0\n\n7,8\n1,2|x,2,0\n3,4|1,2")
        assertEquals(listOf(Workout(5L, 9L, listOf(SetEntry(1L, 2L, false)))), decoded)
    }

    @Test
    fun activeCodecGivesTheSameWorkoutBack() {
        var active = WorkoutMath.start(1_000L, rest, false)
        active = WorkoutMath.tap(active, 200_000L, longRest, true)
        active = WorkoutMath.tap(active, 210_000L, longRest, true)
        assertEquals(active, WorkoutMath.decodeActive(WorkoutMath.encodeActive(active)))
        val first = WorkoutMath.start(7L, rest, false)
        assertEquals("7,0,0,0,7,90000", WorkoutMath.encodeActive(first))
        assertEquals(first, WorkoutMath.decodeActive("7,0,0,0,7,90000"))
    }

    @Test
    fun activeCodecRejectsJunk() {
        assertNull(WorkoutMath.decodeActive(""))
        assertNull(WorkoutMath.decodeActive("junk"))
        assertNull(WorkoutMath.decodeActive("1,2,3"))
        assertNull(WorkoutMath.decodeActive("7,0,0,0,7,90000|1,2"))
    }
}
```

- [ ] **Step 2: Run the tests to verify they fail**

Run: `./gradlew :shared:testDebugUnitTest --tests "com.cronorep.WorkoutMathTest"`
Expected: the build FAILS at `compileDebugUnitTestKotlin` with "Unresolved reference" for `WorkoutMath`, `SetEntry`, `Workout`, `Totals`.

- [ ] **Step 3: Write the rules**

Create `shared/src/main/java/com/cronorep/WorkoutLog.kt`:

```kotlin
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
```

- [ ] **Step 4: Run the tests to verify they pass**

Run: `./gradlew :shared:testDebugUnitTest --tests "com.cronorep.WorkoutMathTest"`
Expected: BUILD SUCCESSFUL, 20 tests pass.

If a test fails, fix `WorkoutLog.kt`. Do not change a test, unless the test contradicts the spec rules (then report it).

- [ ] **Step 5: Add the long rest time to `RestTimer.kt`**

In `shared/src/main/java/com/cronorep/RestTimer.kt`:

Add after `const val DEFAULT_REST_SECONDS = 90`:

```kotlin
    const val DEFAULT_LONG_REST_SECONDS = 180
```

Add after `private const val KEY_REST = "rest_seconds"`:

```kotlin
    private const val KEY_LONG_REST = "long_rest_seconds"
```

Add after the `restSeconds` property (after its `private set` line):

```kotlin

    /** Configured time of the Long rest button. */
    var longRestSeconds by mutableIntStateOf(DEFAULT_LONG_REST_SECONDS)
        private set
```

Replace the `load` function with:

```kotlin
    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        restSeconds = prefs.getInt(KEY_REST, DEFAULT_REST_SECONDS)
            .coerceIn(MIN_REST_SECONDS, MAX_REST_SECONDS)
        longRestSeconds = prefs.getInt(KEY_LONG_REST, DEFAULT_LONG_REST_SECONDS)
            .coerceIn(MIN_REST_SECONDS, MAX_REST_SECONDS)
    }
```

Add after the `setRest` function (inside the object):

```kotlin

    fun changeLongRest(context: Context, deltaSeconds: Int) = setLongRest(context, longRestSeconds + deltaSeconds)

    fun setLongRest(context: Context, seconds: Int) {
        longRestSeconds = seconds.coerceIn(MIN_REST_SECONDS, MAX_REST_SECONDS)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_LONG_REST, longRestSeconds).apply()
    }
```

- [ ] **Step 6: Write the store**

Create `shared/src/main/java/com/cronorep/Workouts.kt`:

```kotlin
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
 * The rules are in [WorkoutMath]. The log never leaves the device.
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
        save(context)
    }

    /** The open workout as it would be saved now. For the stats page. */
    fun preview(nowMs: Long = System.currentTimeMillis()): Workout? =
        active?.let { WorkoutMath.finish(it, nowMs, countLastSet = true) }

    /** Manual finish: the time after the rest end is the last set. */
    fun finish(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val open = active ?: return
        history = WorkoutMath.append(history, WorkoutMath.finish(open, nowMs, countLastSet = true))
        active = null
        save(context)
    }

    /** Closes a workout that had no tap for 30 minutes after its rest end. */
    fun closeIfStale(context: Context, nowMs: Long = System.currentTimeMillis()) {
        val open = active ?: return
        if (!WorkoutMath.isStale(open, nowMs)) return
        val workout = WorkoutMath.finish(open, nowMs, countLastSet = false)
        // One tap and nothing more is not a workout.
        if (workout.sets.size >= 2) history = WorkoutMath.append(history, workout)
        active = null
        save(context)
    }

    private fun save(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_HISTORY, WorkoutMath.encodeHistory(history))
            .putString(KEY_ACTIVE, active?.let { WorkoutMath.encodeActive(it) })
            .apply()
    }
}

/** Example: "Sat 28 Nov 18:05". */
fun formatWorkoutStart(startMs: Long): String =
    SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault()).format(Date(startMs))
```

- [ ] **Step 7: Run all shared tests and build both apps**

Run: `./gradlew :shared:testDebugUnitTest :app:assembleDebug :mobile:assembleDebug`
Expected: BUILD SUCCESSFUL. All tests of `LookSettingsTest`, `LookSyncTest`, `TrialMathTest` and `WorkoutMathTest` pass.

- [ ] **Step 8: Commit**

```bash
git add shared/src/main/java/com/cronorep/WorkoutLog.kt shared/src/test/java/com/cronorep/WorkoutMathTest.kt shared/src/main/java/com/cronorep/Workouts.kt shared/src/main/java/com/cronorep/RestTimer.kt
git commit -m "feat: add the workout log rules, store and long rest time

Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>"
```

---

### Task 2: Wear OS app

**Files:**
- Create: `app/src/main/java/com/cronorep/WorkoutScreens.kt`
- Modify: `app/src/main/java/com/cronorep/MainActivity.kt`

**Interfaces:**
- Consumes (from Task 1, package `com.cronorep`): `Workouts.history`, `Workouts.active`, `Workouts.load(context)`, `Workouts.onRestTap(context, restMs, long)`, `Workouts.preview(nowMs)`, `Workouts.finish(context)`, `Workouts.closeIfStale(context)`, `WorkoutMath.totalsSince`, `WorkoutMath.WEEK_MS`, `WorkoutMath.formatDuration`, `WorkoutMath.plural`, `formatWorkoutStart(startMs)`, `Workout`, `ActiveWorkout.setNumber`, `RestTimer.longRestSeconds`, `RestTimer.changeLongRest(context, delta)`.
- Produces: nothing for other tasks.

- [ ] **Step 1: Create the watch screens**

Create `app/src/main/java/com/cronorep/WorkoutScreens.kt`:

```kotlin
package com.cronorep

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Text

/** The watch list shows the newest workouts only, so it stays short. */
private const val WATCH_LIST_SIZE = 20

/**
 * The small buttons at the bottom of the timer screen.
 * Workout open: LONG and END. No workout: STATS.
 */
@Composable
internal fun WorkoutButtons(
    workoutOpen: Boolean,
    onLongRest: () -> Unit,
    onStats: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier) {
        if (workoutOpen) {
            PillButton("LONG", onLongRest)
            PillButton("END", onStats)
        } else {
            PillButton("STATS", onStats)
        }
    }
}

/** The pill is small, so it fits on a round screen. The touch area around it is bigger. */
@Composable
private fun PillButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 54.dp, height = 36.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 48.dp, height = 24.dp)
                .clip(CircleShape)
                .background(Color(0xE61F2937)),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Settings page: the long rest time and the way to the stats page. */
@Composable
internal fun WorkoutPage(onStats: () -> Unit) {
    val context = LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Long rest", color = Dim, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { RestTimer.changeLongRest(context, -RestTimer.STEP_SECONDS) },
                colors = ButtonDefaults.secondaryButtonColors(),
            ) { Text("-", fontSize = 26.sp) }
            Text(
                formatTime(RestTimer.longRestSeconds.toLong()),
                color = Color.White,
                fontSize = 34.sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
            Button(
                onClick = { RestTimer.changeLongRest(context, RestTimer.STEP_SECONDS) },
                colors = ButtonDefaults.secondaryButtonColors(),
            ) { Text("+", fontSize = 26.sp) }
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onStats,
            modifier = Modifier.width(90.dp).height(38.dp),
            colors = ButtonDefaults.buttonColors(backgroundColor = Green, contentColor = Color.Black),
        ) { Text("Stats", fontWeight = FontWeight.Bold) }
    }
}

/** The workout log: the open workout, the last 7 days and the list. A tap on a workout shows its sets. */
@Composable
internal fun StatsScreen(onFinish: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Workouts.closeIfStale(context) }

    var detail by remember { mutableStateOf<Workout?>(null) }
    val shown = detail
    if (shown != null) {
        BackHandler { detail = null }
        SetsScreen(shown, onDone = { detail = null })
        return
    }

    // A new time only when the open workout changes, so the numbers do not jump on each redraw.
    val now = remember(Workouts.active) { System.currentTimeMillis() }
    val preview = Workouts.preview(now)
    val week = WorkoutMath.totalsSince(Workouts.history, now - WorkoutMath.WEEK_MS)
    val recent = Workouts.history.take(WATCH_LIST_SIZE)

    ScalingLazyColumn(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item { Text("Stats", color = Dim, fontSize = 13.sp) }
        if (preview != null) {
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("NOW", color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    WorkoutNumbers(preview)
                }
            }
            item {
                Button(
                    onClick = onFinish,
                    modifier = Modifier.width(130.dp).height(36.dp),
                    colors = ButtonDefaults.buttonColors(backgroundColor = Orange, contentColor = Color.Black),
                ) { Text("Finish workout", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
        }
        item {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("LAST 7 DAYS", color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(WorkoutMath.plural(week.workouts, "workout"), color = Color.White, fontSize = 13.sp)
                Text(
                    "work ${WorkoutMath.formatDuration(week.workMs)} · rest ${WorkoutMath.formatDuration(week.restMs)}",
                    color = Dim,
                    fontSize = 11.sp,
                )
            }
        }
        if (recent.isEmpty() && preview == null) {
            item {
                Text(
                    "No workouts yet. Tap after each set. Press End when you finish.",
                    color = Dim,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 18.dp),
                )
            }
        }
        items(recent.size) { index ->
            val workout = recent[index]
            Column(
                modifier = Modifier.fillMaxWidth().clickable { detail = workout }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(formatWorkoutStart(workout.startMs), color = Color.White, fontSize = 13.sp)
                WorkoutNumbers(workout)
            }
        }
        item { DoneButton(onDone) }
    }
}

/** The sets of one workout: number, work time, rest time. A long rest is orange. */
@Composable
private fun SetsScreen(workout: Workout, onDone: () -> Unit) {
    ScalingLazyColumn(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item { Text(formatWorkoutStart(workout.startMs), color = Dim, fontSize = 13.sp) }
        item { SetRow("set", "work", "rest", Dim, Dim) }
        items(workout.sets.size) { index ->
            val entry = workout.sets[index]
            SetRow(
                number = "${index + 1}",
                work = if (entry.workMs > 0L) WorkoutMath.formatDuration(entry.workMs) else "–",
                rest = WorkoutMath.formatDuration(entry.restMs),
                workColor = Color.White,
                restColor = if (entry.longRest) Orange else Green,
            )
        }
        item { DoneButton(onDone) }
    }
}

@Composable
private fun SetRow(number: String, work: String, rest: String, workColor: Color, restColor: Color) {
    Row(Modifier.width(130.dp)) {
        Text(number, color = Dim, fontSize = 13.sp, modifier = Modifier.width(30.dp))
        Text(work, color = workColor, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(rest, color = restColor, fontSize = 13.sp)
    }
}

/** Duration, sets, exercises, work time and rest time of one workout. */
@Composable
private fun WorkoutNumbers(workout: Workout) {
    Text(
        "${WorkoutMath.formatDuration(workout.durationMs)} · ${WorkoutMath.plural(workout.sets.size, "set")} · ${workout.exercises} ex",
        color = Dim,
        fontSize = 11.sp,
    )
    Text(
        "work ${WorkoutMath.formatDuration(workout.workMs)} · rest ${WorkoutMath.formatDuration(workout.restMs)}",
        color = Dim,
        fontSize = 11.sp,
    )
}

@Composable
private fun DoneButton(onDone: () -> Unit) {
    Button(
        onClick = onDone,
        modifier = Modifier.width(90.dp).height(38.dp),
        colors = ButtonDefaults.buttonColors(backgroundColor = Green, contentColor = Color.Black),
    ) { Text("Done", fontWeight = FontWeight.Bold) }
}
```

- [ ] **Step 2: Share the colours in `MainActivity.kt`**

In `app/src/main/java/com/cronorep/MainActivity.kt`, replace:

```kotlin
private val Green = Color(0xFF4ADE80)
private val Orange = Color(0xFFFB923C)
private val Dim = Color(0xFF9CA3AF)
```

with:

```kotlin
internal val Green = Color(0xFF4ADE80)
internal val Orange = Color(0xFFFB923C)
internal val Dim = Color(0xFF9CA3AF)
```

- [ ] **Step 3: Load the log and wire the screens in `MainActivity.onCreate`**

Replace `RestTimer.load(this)` with:

```kotlin
        RestTimer.load(this)
        Workouts.load(this)
```

Replace the whole `setContent { ... }` block with:

```kotlin
        setContent {
            SideEffect { applyDim(Look.settings.saveBattery) }
            MaterialTheme {
                var showSettings by rememberSaveable { mutableStateOf(false) }
                var showStats by rememberSaveable { mutableStateOf(false) }
                var showPaywall by rememberSaveable { mutableStateOf(previewPaywall) }
                val startRest: (Boolean) -> Unit = { long ->
                    Trial.flush(this)
                    if (isLocked()) showPaywall = true else restartTimer(long)
                }
                if (showPaywall && !Billing.unlocked) {
                    BackHandler { showPaywall = false }
                    PaywallScreen(onUnlock = { Billing.buy(this) })
                } else if (showStats) {
                    // Opened from the timer screen or from the settings. Back goes to that screen.
                    BackHandler { showStats = false }
                    StatsScreen(onFinish = { finishWorkout() }, onDone = { showStats = false })
                } else if (showSettings) {
                    BackHandler { showSettings = false }
                    SettingsScreen(onDone = { showSettings = false }, onStats = { showStats = true })
                } else {
                    TimerScreen(
                        onTap = { startRest(false) },
                        onLongRest = { startRest(true) },
                        onLongPress = {
                            Trial.flush(this)
                            showSettings = true
                        },
                        onStats = { showStats = true },
                    )
                }
            }
        }
```

- [ ] **Step 4: Start a long rest and finish a workout**

Replace the whole `restartTimer` function with:

```kotlin
    private fun restartTimer(long: Boolean) {
        RestTimer.runSeconds = if (long) RestTimer.longRestSeconds else RestTimer.restSeconds
        RestTimer.startedAt = SystemClock.elapsedRealtime()
        RestTimerService.start(this, RestTimer.runSeconds * 1000L)
        Workouts.onRestTap(this, RestTimer.runSeconds * 1000L, long)
        Trial.startCounting()
        Look.onTimerStart()
        // Short tick: the tap worked.
        getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    /** Saves the open workout and goes back to the idle timer. */
    private fun finishWorkout() {
        Workouts.finish(this)
        RestTimerService.stop(this)
        RestTimer.startedAt = 0L
        Trial.stopCounting(this)
    }
```

- [ ] **Step 5: Add the buttons and the set number to `TimerScreen`**

Replace the whole `TimerScreen` function (from `@OptIn(ExperimentalFoundationApi::class)` above it to its closing brace) with:

```kotlin
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimerScreen(
    onTap: () -> Unit,
    onLongRest: () -> Unit,
    onLongPress: () -> Unit,
    onStats: () -> Unit,
) {
    val startedAt = RestTimer.startedAt
    val look = Look.settings
    val workout = Workouts.active
    // LONG and END while a workout is open. STATS when there is a log to show.
    val showButtons = !look.minimalist && (workout != null || Workouts.history.isNotEmpty())
    // The text moves up, so the buttons fit under it on a round screen.
    val textShift = if (showButtons) 34.dp else 0.dp
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    LaunchedEffect(startedAt, look.saveBattery) {
        while (startedAt != 0L) {
            now = SystemClock.elapsedRealtime()
            // Dim mode: one screen update each second, on the whole second since the tap,
            // so "REST 0:01" never stays on screen after the end vibration.
            delay(if (look.saveBattery) 1000L - (SystemClock.elapsedRealtime() - startedAt) % 1000L else 100L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap,
                onLongClick = onLongPress,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Behind the idle screen and the running timer.
        when (look.effectiveBackground) {
            BackgroundKind.GRADIENT -> GradientBackground(look.gradient)
            BackgroundKind.GIF_RANDOM, BackgroundKind.GIF_FIXED -> Look.gifUrl?.let { GifBackground(it) }
            BackgroundKind.BLACK -> Unit
        }

        // A new install, before any trial use: say at once that the trial time goes to our server.
        // The buttons use the same place, so the note shows only without them.
        if (!Billing.unlocked && Trial.usedMs == 0L && !showButtons) {
            Text(
                Trial.SERVER_NOTE,
                color = Dim,
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 28.dp, end = 28.dp, bottom = 14.dp),
            )
        }

        if (startedAt == 0L) {
            Column(
                modifier = Modifier.padding(bottom = textShift),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("TAP TO START", color = Green, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(formatTime(RestTimer.restSeconds.toLong()), color = Color.White, fontSize = 44.sp)
                Spacer(Modifier.height(6.dp))
                Text("Hold to set time", color = Dim, fontSize = 12.sp)
            }
        } else {
            val totalMs = RestTimer.runSeconds * 1000L
            val elapsedMs = (now - startedAt).coerceAtLeast(0L)
            val resting = elapsedMs < totalMs

            if (!look.minimalist) {
                CircularProgressIndicator(
                    progress = if (resting) 1f - elapsedMs.toFloat() / totalMs else 1f,
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                    indicatorColor = if (resting) Green else Orange,
                    trackColor = Color(0xFF1F2937),
                    strokeWidth = 6.dp,
                )
            }

            Column(
                modifier = Modifier.padding(bottom = textShift),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (resting) {
                    val remainingSeconds = (totalMs - elapsedMs + 999) / 1000
                    Text("REST", color = Green, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(formatTime(remainingSeconds), color = Color.White, fontSize = 60.sp)
                } else {
                    Text("GO", color = Orange, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("+" + formatTime((elapsedMs - totalMs) / 1000), color = Orange, fontSize = 52.sp)
                }
                if (!look.minimalist) {
                    // During the rest: the set that is done. After the rest end: the next set.
                    val set = workout?.let { "set ${if (resting) it.setNumber else it.setNumber + 1} · " } ?: ""
                    Text(set + "total " + formatTime(elapsedMs / 1000), color = Dim, fontSize = 13.sp)
                }
            }
        }

        if (showButtons) {
            WorkoutButtons(
                workoutOpen = workout != null,
                onLongRest = onLongRest,
                onStats = onStats,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp),
            )
        }
    }
}
```

- [ ] **Step 6: Add the 4th settings page**

In `SettingsScreen` of the same file:

Replace `private fun SettingsScreen(onDone: () -> Unit) {` with:

```kotlin
private fun SettingsScreen(onDone: () -> Unit, onStats: () -> Unit) {
```

Replace:

```kotlin
    // Page 0: the +/- control. Page 1 (swipe): the preset bubbles. Page 2: the look.
    // Each page fills the screen, so its content is always in the center.
    VerticalPager(
        state = rememberPagerState(pageCount = { 3 }),
```

with:

```kotlin
    // Page 0: the +/- control. Page 1 (swipe): the preset bubbles. Page 2: the look.
    // Page 3: the long rest time and the stats.
    // Each page fills the screen, so its content is always in the center.
    VerticalPager(
        state = rememberPagerState(pageCount = { 4 }),
```

Replace:

```kotlin
            } else {
                LookPage()
            }
```

with:

```kotlin
            } else if (page == 2) {
                LookPage()
            } else {
                WorkoutPage(onStats)
            }
```

- [ ] **Step 7: Build**

Run: `./gradlew :app:assembleDebug`
Expected: BUILD SUCCESSFUL. A deprecation warning is acceptable. Fix every compile error (for example a missing import) without changing the behaviour.

- [ ] **Step 8: Check on a watch or emulator, if one is connected**

Run: `adb devices`
If a Wear OS device or emulator is listed: `./gradlew :app:installDebug`, then start the app and check: tap starts the rest and LONG and END show; LONG starts 3:00; END opens Stats; "Finish workout" saves and the workout shows in the list; a tap on it shows the sets. Take a screenshot with `adb exec-out screencap -p > <scratch file>.png` and look at it: the buttons must not cover the text.
If no device is listed, write "not checked on a device" in the report. Do not start an emulator.

- [ ] **Step 9: Commit**

```bash
git add app/src/main/java/com/cronorep/WorkoutScreens.kt app/src/main/java/com/cronorep/MainActivity.kt
git commit -m "feat: add Long rest, End and the stats page to the Wear OS app

Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>"
```

---

### Task 3: Android phone app

**Files:**
- Create: `mobile/src/main/java/com/cronorep/mobile/StatsScreen.kt`
- Modify: `mobile/src/main/java/com/cronorep/mobile/MainActivity.kt`
- Modify: `mobile/src/main/java/com/cronorep/mobile/TimerScreen.kt`
- Modify: `mobile/src/main/java/com/cronorep/mobile/SettingsScreen.kt`

**Interfaces:**
- Consumes (from Task 1, package `com.cronorep`): the same list as Task 2.
- Consumes (existing, package `com.cronorep.mobile`): `Green`, `Orange`, `Dim`, `Panel` in `Ui.kt`.
- Produces: nothing for other tasks.

- [ ] **Step 1: Make `SectionTitle` usable from the stats page**

In `mobile/src/main/java/com/cronorep/mobile/SettingsScreen.kt`, replace:

```kotlin
@Composable
private fun SectionTitle(text: String) {
```

with:

```kotlin
@Composable
internal fun SectionTitle(text: String) {
```

- [ ] **Step 2: Create the stats page**

Create `mobile/src/main/java/com/cronorep/mobile/StatsScreen.kt`:

```kotlin
package com.cronorep.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cronorep.Workout
import com.cronorep.WorkoutMath
import com.cronorep.Workouts
import com.cronorep.formatWorkoutStart

/** The workout log: the open workout, the last 7 days and the list. A tap on a workout shows its sets. */
@Composable
fun StatsScreen(onFinish: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Workouts.closeIfStale(context) }

    var detail by remember { mutableStateOf<Workout?>(null) }
    BackHandler(enabled = detail != null) { detail = null }
    val shown = detail

    // A new time only when the open workout changes, so the numbers do not jump on each redraw.
    val now = remember(Workouts.active) { System.currentTimeMillis() }
    val preview = Workouts.preview(now)
    val week = WorkoutMath.totalsSince(Workouts.history, now - WorkoutMath.WEEK_MS)

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (shown == null) "Stats" else "Sets",
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
                Box(Modifier.weight(1f))
                Button(
                    onClick = { if (shown == null) onDone() else detail = null },
                    colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.Black),
                ) { Text(if (shown == null) "Done" else "Back", fontWeight = FontWeight.Bold) }
            }
        }

        if (shown != null) {
            item { Text(formatWorkoutStart(shown.startMs), color = Dim, fontSize = 14.sp) }
            item { SetRow("Set", "Work", "Rest", Dim, Dim) }
            itemsIndexed(shown.sets) { index, entry ->
                SetRow(
                    number = "${index + 1}",
                    work = if (entry.workMs > 0L) WorkoutMath.formatDuration(entry.workMs) else "–",
                    rest = WorkoutMath.formatDuration(entry.restMs),
                    workColor = Color.White,
                    // A long rest is orange.
                    restColor = if (entry.longRest) Orange else Green,
                )
            }
        } else {
            if (preview != null) {
                item { SectionTitle("Now") }
                item {
                    StatCard {
                        WorkoutNumbers(preview)
                        Button(
                            onClick = onFinish,
                            modifier = Modifier.padding(top = 8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Color.Black),
                        ) { Text("Finish workout", fontWeight = FontWeight.Bold) }
                    }
                }
            }

            item { SectionTitle("Last 7 days") }
            item {
                StatCard {
                    Text(WorkoutMath.plural(week.workouts, "workout"), color = Color.White, fontSize = 17.sp)
                    Text(
                        "Work ${WorkoutMath.formatDuration(week.workMs)} · Rest ${WorkoutMath.formatDuration(week.restMs)}",
                        color = Dim,
                        fontSize = 14.sp,
                    )
                }
            }

            item { SectionTitle("Workouts") }
            if (Workouts.history.isEmpty() && preview == null) {
                item {
                    Text(
                        "No workouts yet. Tap after each set. Press End when you finish.",
                        color = Dim,
                        fontSize = 14.sp,
                    )
                }
            }
            items(Workouts.history) { workout ->
                StatCard(onClick = { detail = workout }) {
                    Text(formatWorkoutStart(workout.startMs), color = Color.White, fontSize = 17.sp)
                    WorkoutNumbers(workout)
                }
            }
        }
    }
}

@Composable
private fun StatCard(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Panel)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        content = content,
    )
}

/** Duration, sets, exercises, work time and rest time of one workout. */
@Composable
private fun WorkoutNumbers(workout: Workout) {
    Text(
        "${WorkoutMath.formatDuration(workout.durationMs)} · ${WorkoutMath.plural(workout.sets.size, "set")} · " +
            WorkoutMath.plural(workout.exercises, "exercise"),
        color = Dim,
        fontSize = 14.sp,
    )
    Text(
        "Work ${WorkoutMath.formatDuration(workout.workMs)} · Rest ${WorkoutMath.formatDuration(workout.restMs)}",
        color = Dim,
        fontSize = 14.sp,
    )
}

@Composable
private fun SetRow(number: String, work: String, rest: String, workColor: Color, restColor: Color) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
        Text(number, color = Dim, fontSize = 16.sp, modifier = Modifier.width(56.dp))
        Text(work, color = workColor, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text(rest, color = restColor, fontSize = 16.sp)
    }
}
```

- [ ] **Step 3: Wire the screens in `mobile/.../MainActivity.kt`**

Add the import (keep the imports sorted with the other `com.cronorep` imports):

```kotlin
import com.cronorep.Workouts
```

Replace `RestTimer.load(this)` with:

```kotlin
        RestTimer.load(this)
        Workouts.load(this)
```

Replace this block:

```kotlin
                var showSettings by rememberSaveable { mutableStateOf(false) }
                var showPaywall by rememberSaveable { mutableStateOf(previewPaywall) }
                if (showPaywall && !Billing.unlocked) {
                    BackHandler { showPaywall = false }
                    PaywallScreen(onUnlock = { Billing.buy(this) })
                } else if (showSettings) {
                    BackHandler { showSettings = false }
                    SettingsScreen(onDone = { showSettings = false })
                } else {
                    // Android 8 to 11 finish the activity on Back, and that stops a running timer.
                    BackHandler(enabled = RestTimer.startedAt != 0L) { moveTaskToBack(true) }
                    TimerScreen(
                        onTap = {
                            Trial.flush(this)
                            if (isLocked()) showPaywall = true else restartTimer()
                        },
                        onOpenSettings = {
                            Trial.flush(this)
                            showSettings = true
                        },
                    )
                }
```

with:

```kotlin
                var showSettings by rememberSaveable { mutableStateOf(false) }
                var showStats by rememberSaveable { mutableStateOf(false) }
                var showPaywall by rememberSaveable { mutableStateOf(previewPaywall) }
                val startRest: (Boolean) -> Unit = { long ->
                    Trial.flush(this)
                    if (isLocked()) showPaywall = true else restartTimer(long)
                }
                if (showPaywall && !Billing.unlocked) {
                    BackHandler { showPaywall = false }
                    PaywallScreen(onUnlock = { Billing.buy(this) })
                } else if (showStats) {
                    BackHandler { showStats = false }
                    StatsScreen(onFinish = { finishWorkout() }, onDone = { showStats = false })
                } else if (showSettings) {
                    BackHandler { showSettings = false }
                    SettingsScreen(onDone = { showSettings = false })
                } else {
                    // Android 8 to 11 finish the activity on Back, and that stops a running timer.
                    BackHandler(enabled = RestTimer.startedAt != 0L) { moveTaskToBack(true) }
                    TimerScreen(
                        onTap = { startRest(false) },
                        onLongRest = { startRest(true) },
                        onOpenSettings = {
                            Trial.flush(this)
                            showSettings = true
                        },
                        onStats = { showStats = true },
                    )
                }
```

Replace the whole `restartTimer` function with:

```kotlin
    private fun restartTimer(long: Boolean) {
        RestTimer.runSeconds = if (long) RestTimer.longRestSeconds else RestTimer.restSeconds
        RestTimer.startedAt = SystemClock.elapsedRealtime()
        RestTimerService.start(this, RestTimer.runSeconds * 1000L)
        Workouts.onRestTap(this, RestTimer.runSeconds * 1000L, long)
        Trial.startCounting()
        Look.onTimerStart()
        // Short tick: the tap worked.
        getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
        askForNotificationsOnce()
    }

    /** Saves the open workout and goes back to the idle timer. */
    private fun finishWorkout() {
        Workouts.finish(this)
        RestTimerService.stop(this)
        RestTimer.startedAt = 0L
        Trial.stopCounting(this)
    }
```

- [ ] **Step 4: Add the buttons and the set number to `mobile/.../TimerScreen.kt`**

Add these imports (sorted with the others):

```kotlin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import com.cronorep.Workouts
```

Replace:

```kotlin
fun TimerScreen(onTap: () -> Unit, onOpenSettings: () -> Unit) {
    val startedAt = RestTimer.startedAt
    val look = Look.settings
```

with:

```kotlin
fun TimerScreen(onTap: () -> Unit, onLongRest: () -> Unit, onOpenSettings: () -> Unit, onStats: () -> Unit) {
    val startedAt = RestTimer.startedAt
    val look = Look.settings
    val workout = Workouts.active
    // Long rest and End show while a workout is open. Minimalist mode hides them.
    val showButtons = workout != null && !look.minimalist
```

Replace:

```kotlin
        // A new install, before any trial use: say at once that the trial time goes to our server.
        if (!Billing.unlocked && Trial.usedMs == 0L) {
```

with:

```kotlin
        // A new install, before any trial use: say at once that the trial time goes to our server.
        // The buttons use the same place, so the note shows only without them.
        if (!Billing.unlocked && Trial.usedMs == 0L && !showButtons) {
```

Replace:

```kotlin
                if (!look.minimalist) {
                    Text("total " + formatTime(elapsedMs / 1000), color = Dim, fontSize = 18.sp)
                }
```

with:

```kotlin
                if (!look.minimalist) {
                    // During the rest: the set that is done. After the rest end: the next set.
                    val set = workout?.let { "set ${if (resting) it.setNumber else it.setNumber + 1} · " } ?: ""
                    Text(set + "total " + formatTime(elapsedMs / 1000), color = Dim, fontSize = 18.sp)
                }
```

Replace:

```kotlin
        TextButton(
            onClick = onOpenSettings,
            modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(8.dp),
        ) { Text("Settings", color = Dim, fontSize = 16.sp) }
```

with:

```kotlin
        TextButton(
            onClick = onStats,
            modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(8.dp),
        ) { Text("Stats", color = Dim, fontSize = 16.sp) }

        TextButton(
            onClick = onOpenSettings,
            modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(8.dp),
        ) { Text("Settings", color = Dim, fontSize = 16.sp) }

        if (showButtons) {
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = onLongRest,
                    colors = ButtonDefaults.buttonColors(containerColor = Panel, contentColor = Color.White),
                ) { Text("Long rest " + formatTime(RestTimer.longRestSeconds.toLong()), fontSize = 16.sp) }
                // End opens the stats page. The "Finish workout" button is there.
                Button(
                    onClick = onStats,
                    colors = ButtonDefaults.buttonColors(containerColor = Panel, contentColor = Color.White),
                ) { Text("End", fontSize = 16.sp) }
            }
        }
```

- [ ] **Step 5: Add the long rest time to `mobile/.../SettingsScreen.kt`**

Replace this block (the rest time row):

```kotlin
        fullRow { SectionTitle("Rest time") }
        fullRow {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { RestTimer.changeRest(context, -RestTimer.STEP_SECONDS) },
                    colors = ButtonDefaults.buttonColors(containerColor = Panel, contentColor = Color.White),
                ) { Text("-", fontSize = 26.sp) }
                Text(
                    formatTime(RestTimer.restSeconds.toLong()),
                    color = Color.White,
                    fontSize = 44.sp,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Button(
                    onClick = { RestTimer.changeRest(context, RestTimer.STEP_SECONDS) },
                    colors = ButtonDefaults.buttonColors(containerColor = Panel, contentColor = Color.White),
                ) { Text("+", fontSize = 26.sp) }
            }
        }
```

with:

```kotlin
        fullRow { SectionTitle("Rest time") }
        fullRow {
            TimeStepper(RestTimer.restSeconds) { RestTimer.changeRest(context, it) }
        }
```

Then add this block after the presets `fullRow` (the one with `RestTimer.PRESETS_SECONDS.forEach`) and before `fullRow { SectionTitle("Look") }`:

```kotlin

        fullRow { SectionTitle("Long rest time") }
        fullRow {
            TimeStepper(RestTimer.longRestSeconds) { RestTimer.changeLongRest(context, it) }
        }
        fullRow {
            Text(
                "The Long rest button uses this time. It also marks a new exercise in the stats.",
                color = Dim,
                fontSize = 13.sp,
            )
        }
```

Add this function at the end of the file:

```kotlin

/** A time with a minus button and a plus button. [onChange] gets the step in seconds. */
@Composable
private fun TimeStepper(seconds: Int, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = { onChange(-RestTimer.STEP_SECONDS) },
            colors = ButtonDefaults.buttonColors(containerColor = Panel, contentColor = Color.White),
        ) { Text("-", fontSize = 26.sp) }
        Text(
            formatTime(seconds.toLong()),
            color = Color.White,
            fontSize = 44.sp,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Button(
            onClick = { onChange(RestTimer.STEP_SECONDS) },
            colors = ButtonDefaults.buttonColors(containerColor = Panel, contentColor = Color.White),
        ) { Text("+", fontSize = 26.sp) }
    }
}
```

- [ ] **Step 6: Build**

Run: `./gradlew :mobile:assembleDebug`
Expected: BUILD SUCCESSFUL. Fix every compile error (for example a missing or unused import) without changing the behaviour.

- [ ] **Step 7: Check on a phone or emulator, if one is connected**

Run: `adb devices`
If a phone or phone emulator is listed: `./gradlew :mobile:installDebug`, start the app and check: tap starts the rest and "Long rest 3:00" and "End" show at the bottom; "Stats" shows at the top left; End opens Stats with "Finish workout"; the finished workout shows in the list; a tap on it shows the sets; Settings has "Long rest time". Take a screenshot with `adb exec-out screencap -p > <scratch file>.png` and look at it.
If no device is listed, write "not checked on a device" in the report. Do not start an emulator.

- [ ] **Step 8: Commit**

```bash
git add mobile/src/main/java/com/cronorep/mobile/StatsScreen.kt mobile/src/main/java/com/cronorep/mobile/MainActivity.kt mobile/src/main/java/com/cronorep/mobile/TimerScreen.kt mobile/src/main/java/com/cronorep/mobile/SettingsScreen.kt
git commit -m "feat: add Long rest, End and the stats page to the phone app

Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>"
```

---

### Task 4: Apple Watch app

There is no Swift compiler in this workspace. Write the code with care: read each edited file again after the edit and check every name against this task. The first real build is the next Codemagic run.

**Files:**
- Create: `apple/Watch/Workouts.swift`
- Create: `apple/Watch/StatsViews.swift`
- Modify: `apple/Watch/RestTimer.swift`
- Modify: `apple/Watch/Views.swift`
- Modify: `apple/Watch/CronoRepApp.swift`

**Interfaces:**
- Consumes (existing): `formatTime(_:)`, `Color.restGreen`, `Color.goOrange`, `Color.dim` in `CronoRepApp.swift`; `RestTimer`, `Store`, `Look`.
- Produces: `Workouts` (environment object), `StatsView`, `RestTimer.restart(long:)`, `RestTimer.stop()`, `RestTimer.longRestSeconds`, `RestTimer.changeLongRest(by:)`.

The XcodeGen spec `apple/project.yml` takes every file in `apple/Watch/`, so new files need no project change.

- [ ] **Step 1: Create the model, the rules and the store**

Create `apple/Watch/Workouts.swift`:

```swift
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
        save()
    }

    /// The open workout as it would be saved now. For the stats page.
    func preview(now: Date = Date()) -> Workout? {
        guard let open = active else { return nil }
        return WorkoutMath.finish(open, now: now, countLastSet: true)
    }

    /// Manual finish: the time after the rest end is the last set.
    func finish(now: Date = Date()) {
        guard let open = active else { return }
        history = WorkoutMath.append(history, WorkoutMath.finish(open, now: now, countLastSet: true))
        active = nil
        save()
    }

    /// Closes a workout that had no tap for 30 minutes after its rest end.
    func closeIfStale(now: Date = Date()) {
        guard let open = active, WorkoutMath.isStale(open, now: now) else { return }
        let workout = WorkoutMath.finish(open, now: now, countLastSet: false)
        // One tap and nothing more is not a workout.
        if workout.sets.count >= 2 { history = WorkoutMath.append(history, workout) }
        active = nil
        save()
    }

    private func save() {
        let encoder = JSONEncoder()
        if let data = try? encoder.encode(history) {
            defaults.set(data, forKey: Keys.history)
        }
        if let open = active, let data = try? encoder.encode(open) {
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
```

- [ ] **Step 2: Create the stats views**

Create `apple/Watch/StatsViews.swift`:

```swift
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
                                Text(workout.start.formatted(date: .abbreviated, time: .shortened))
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
                        Text(WorkoutMath.formatDuration(entry.rest))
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
```

- [ ] **Step 3: Add the long rest time and `stop()` to `RestTimer.swift`**

In `apple/Watch/RestTimer.swift`:

Replace:

```swift
    private enum Keys {
        static let rest = "rest_seconds"
        static let trialUsed = "trial_used_seconds"
    }
```

with:

```swift
    private enum Keys {
        static let rest = "rest_seconds"
        static let longRest = "long_rest_seconds"
        static let trialUsed = "trial_used_seconds"
    }
```

Replace:

```swift
    /// Configured rest time.
    @Published private(set) var restSeconds: Int
```

with:

```swift
    /// Configured rest time.
    @Published private(set) var restSeconds: Int
    /// Configured time of the Long rest button.
    @Published private(set) var longRestSeconds: Int
```

In `init()`, replace:

```swift
        restSeconds = rest
        runSeconds = rest
```

with:

```swift
        restSeconds = rest
        runSeconds = rest
        let savedLong = UserDefaults.standard.integer(forKey: Keys.longRest)
        longRestSeconds = savedLong == 0 ? 180 : min(max(savedLong, Self.minRest), Self.maxRest)
```

Replace:

```swift
    func changeRest(by delta: Int) {
        setRest(restSeconds + delta)
    }
```

with:

```swift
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
```

Replace:

```swift
    func restart() {
        let now = Date()
        runSeconds = restSeconds
```

with:

```swift
    /// `long` true: the rest uses the long rest time.
    func restart(long: Bool = false) {
        let now = Date()
        runSeconds = long ? longRestSeconds : restSeconds
```

Add this function directly after the closing brace of `restart(long:)` (before the `/// Soft ticks at 3, 2 and 1 seconds` comment):

```swift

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
```

- [ ] **Step 4: Make the `Workouts` object in `CronoRepApp.swift`**

Replace:

```swift
    @StateObject private var look = Look()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(timer)
                .environmentObject(store)
                .environmentObject(look)
        }
    }
```

with:

```swift
    @StateObject private var look = Look()
    @StateObject private var workouts = Workouts()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(timer)
                .environmentObject(store)
                .environmentObject(look)
                .environmentObject(workouts)
        }
    }
```

- [ ] **Step 5: Wire `RootView` in `Views.swift`**

Replace the whole `RootView` struct with:

```swift
struct RootView: View {
    @EnvironmentObject private var timer: RestTimer
    @EnvironmentObject private var store: Store
    @EnvironmentObject private var look: Look
    @EnvironmentObject private var workouts: Workouts
    @Environment(\.scenePhase) private var scenePhase

    @State private var showSettings = false
    @State private var showStats = false
    @State private var showPaywall = false
    @State private var showIntro = false
    /// The trial terms show one time, before the first rest starts.
    @AppStorage("trial_intro_seen") private var introSeen = false

    var body: some View {
        TimerView(onLongRest: { startRest(long: true) }, onStats: { showStats = true })
            .contentShape(Rectangle())
            .onTapGesture {
                startRest(long: false)
            }
            .onLongPressGesture(minimumDuration: 0.6) {
                timer.flushTrial()
                showSettings = true
            }
            .sheet(isPresented: $showSettings) {
                SettingsView()
            }
            .sheet(isPresented: $showStats) {
                StatsView()
            }
            .sheet(isPresented: $showPaywall) {
                PaywallView()
            }
            .sheet(isPresented: $showIntro, onDismiss: { introSeen = true }) {
                TrialIntroView()
            }
            .onAppear {
                if !introSeen && !store.unlocked { showIntro = true }
            }
            .onChange(of: scenePhase) { _, phase in
                timer.sceneChanged(isActive: phase == .active)
                if phase == .active { workouts.closeIfStale() }
            }
            .onChange(of: store.unlocked) { _, unlocked in
                if unlocked { showPaywall = false }
            }
    }

    /// A tap anywhere (normal rest) or the LONG button (long rest).
    private func startRest(long: Bool) {
        timer.flushTrial()
        if timer.trialExpired && !store.unlocked {
            showPaywall = true
        } else {
            timer.restart(long: long)
            workouts.restTap(rest: timer.runSeconds, long: long)
            look.timerStarted()
        }
    }
}
```

- [ ] **Step 6: Add the buttons and the set number to `TimerView` and `RunningView`**

Replace the whole `TimerView` struct with:

```swift
struct TimerView: View {
    @EnvironmentObject private var timer: RestTimer
    @EnvironmentObject private var look: Look
    @EnvironmentObject private var workouts: Workouts

    var onLongRest: () -> Void = {}
    var onStats: () -> Void = {}

    /// LONG and END while a workout is open. STATS when there is a log to show.
    /// Minimal mode hides the buttons.
    private var showButtons: Bool {
        !look.minimal && (workouts.active != nil || !workouts.history.isEmpty)
    }

    var body: some View {
        ZStack {
            LookBackground()
            content
                // The timer moves up, so the buttons fit under it.
                .padding(.bottom, showButtons ? 28 : 0)
                .opacity(look.dim ? Look.dimOpacity : 1)
        }
        .overlay(alignment: .bottom) {
            if showButtons {
                buttons
                    .opacity(look.dim ? Look.dimOpacity : 1)
            }
        }
    }

    private var buttons: some View {
        HStack(spacing: 6) {
            if workouts.active != nil {
                PillButton(title: "LONG", action: onLongRest)
                // END opens the stats page. The "Finish workout" button is there.
                PillButton(title: "END", action: onStats)
            } else {
                PillButton(title: "STATS", action: onStats)
            }
        }
    }

    @ViewBuilder
    private var content: some View {
        if let startedAt = timer.startedAt {
            // Dim mode: one screen update each second, on the whole second since the tap,
            // so "REST 0:01" never stays on screen after the end haptic.
            TimelineView(.periodic(from: startedAt, by: look.dim ? 1 : 0.1)) { context in
                RunningView(
                    elapsed: max(context.date.timeIntervalSince(startedAt), 0),
                    total: TimeInterval(timer.runSeconds),
                    minimal: look.minimal,
                    setsDone: workouts.active?.setNumber
                )
            }
        } else {
            VStack(spacing: 4) {
                Text("TAP TO START")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(Color.restGreen)
                Text(formatTime(timer.restSeconds))
                    .font(.system(size: 40))
                Text("Hold to set time")
                    .font(.system(size: 11))
                    .foregroundStyle(Color.dim)
            }
        }
    }
}

/// A small button on the timer screen. A tap on it does not start a rest.
private struct PillButton: View {
    let title: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 11, weight: .bold))
                .foregroundStyle(Color.white)
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(Capsule().fill(Color.white.opacity(0.18)))
        }
        .buttonStyle(.plain)
    }
}
```

In `RunningView`, replace:

```swift
    /// No progress ring and no "total" line.
    var minimal = false

    private var resting: Bool { elapsed < total }
```

with:

```swift
    /// No progress ring and no "total" line.
    var minimal = false
    /// Number of the set that is done. Nil = no workout is open.
    var setsDone: Int?

    private var resting: Bool { elapsed < total }

    /// During the rest: the set that is done. After the rest end: the next set.
    private var totalLine: String {
        let line = "total " + formatTime(Int(elapsed))
        guard let setsDone else { return line }
        return "set \(resting ? setsDone : setsDone + 1) · " + line
    }
```

and replace:

```swift
                    Text("total " + formatTime(Int(elapsed)))
```

with:

```swift
                    Text(totalLine)
```

- [ ] **Step 7: Add the long rest time and Stats to `SettingsView`**

In `SettingsView`, replace:

```swift
    @State private var showPaywall = false

    private let columns = [GridItem(.flexible()), GridItem(.flexible())]
```

with:

```swift
    @State private var showPaywall = false
    @State private var showStats = false

    private let columns = [GridItem(.flexible()), GridItem(.flexible())]
```

Replace:

```swift
                Text("Look")
                    .font(.system(size: 12))
                    .foregroundStyle(Color.dim)
                    .padding(.top, 6)
```

with:

```swift
                Text("Long rest")
                    .font(.system(size: 12))
                    .foregroundStyle(Color.dim)
                    .padding(.top, 6)

                HStack {
                    Button("-") { timer.changeLongRest(by: -RestTimer.step) }
                        .frame(width: 48)
                    Text(formatTime(timer.longRestSeconds))
                        .font(.system(size: 30))
                        .monospacedDigit()
                        .frame(maxWidth: .infinity)
                    Button("+") { timer.changeLongRest(by: RestTimer.step) }
                        .frame(width: 48)
                }

                Button("Stats") { showStats = true }

                Text("Look")
                    .font(.system(size: 12))
                    .foregroundStyle(Color.dim)
                    .padding(.top, 6)
```

Replace (in `SettingsView`, the first `.sheet` after the `ScrollView`):

```swift
        .sheet(isPresented: $showPaywall) {
            PaywallView()
        }
        .onChange(of: store.unlocked) { _, unlocked in
            if unlocked { showPaywall = false }
        }
    }

    private var trialText: String {
```

with:

```swift
        .sheet(isPresented: $showPaywall) {
            PaywallView()
        }
        .sheet(isPresented: $showStats) {
            StatsView()
        }
        .onChange(of: store.unlocked) { _, unlocked in
            if unlocked { showPaywall = false }
        }
    }

    private var trialText: String {
```

- [ ] **Step 8: Read the code again (no compiler here)**

Read the five Swift files from top to bottom. Check:
- Every call matches a definition: `timer.restart(long:)`, `timer.stop()`, `timer.longRestSeconds`, `timer.changeLongRest(by:)`, `workouts.restTap(rest:long:)`, `workouts.preview()`, `workouts.finish()`, `workouts.closeIfStale()`, `workouts.active`, `workouts.history`, `WorkoutMath.totals(_:since:)`, `WorkoutMath.formatDuration(_:)`, `WorkoutMath.plural(_:_:)`.
- `RestTimer.init()` sets `longRestSeconds` before `super.init()`.
- Every view that reads `Workouts` is inside `RootView` (which gets it from `CronoRepApp`), also the sheets. Sheets get the environment objects from the view that shows them.
- Braces are balanced in each file.

- [ ] **Step 9: Commit**

```bash
git add apple/Watch/Workouts.swift apple/Watch/StatsViews.swift apple/Watch/RestTimer.swift apple/Watch/Views.swift apple/Watch/CronoRepApp.swift
git commit -m "feat: add Long rest, End and the stats page to the Apple Watch app

Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>"
```

---

### Task 5: Docs

**Files:**
- Modify: `README.md`
- Modify: `README.es.md`
- Modify: `docs/store/privacy-policy.html`

**Interfaces:** none.

- [ ] **Step 1: Add the feature row to `README.md`**

After the line that starts with `| 🔢 **Presets** |`, add:

```markdown
| 📊 **Workout stats** | The app logs each session: sets, work time and rest time. **Long** starts a longer rest and marks a new exercise. **End** saves the workout. |
```

- [ ] **Step 2: Add the feature row to `README.es.md`**

After the line that starts with `| 🔢 **Tiempos fijos** |`, add:

```markdown
| 📊 **Estadísticas** | La app guarda cada sesión: series, tiempo de trabajo y tiempo de descanso. **Long** empieza un descanso más largo y marca un ejercicio nuevo. **End** guarda el entrenamiento. |
```

- [ ] **Step 3: Update the privacy policy**

In `docs/store/privacy-policy.html`:

Replace `<p>Last updated: 14 November 2026</p>` with `<p>Last updated: 28 November 2026</p>`.

Replace:

```html
<p>The app saves your rest time, your settings, the free trial time you have used and your unlock status on your devices.
```

with:

```html
<p>The app saves your rest time, your settings, your workout log (the times of your sets and rests), the free trial time you have used and your unlock status on your devices. The workout log stays on the device that recorded it. It is not sent to us and not sent to your other devices.
```

(The rest of that paragraph, from "On Apple Watch, the free trial time" on, stays as it is.)

- [ ] **Step 4: Commit**

```bash
git add README.md README.es.md docs/store/privacy-policy.html
git commit -m "docs: describe the workout stats and where the log is saved

Co-Authored-By: Claude Fable 5.2 <noreply@anthropic.com>"
```
