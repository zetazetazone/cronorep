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
    fun aStaleWorkoutIsClosedAtTheRestEnd() {
        var active = WorkoutMath.start(0L, rest, false)
        active = WorkoutMath.tap(active, 130_000L, rest, false)
        assertEquals(
            Workout(0L, 220_000L, listOf(SetEntry(0L, 90_000L, false), SetEntry(40_000L, 90_000L, false))),
            WorkoutMath.closeStale(active, 220_000L + WorkoutMath.GAP_MS + 1),
        )
    }

    @Test
    fun aStaleWorkoutWithOneSetIsNotSaved() {
        val active = WorkoutMath.start(0L, rest, false)
        assertNull(WorkoutMath.closeStale(active, 90_000L + WorkoutMath.GAP_MS + 1))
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
    fun durationByDayPutsEachWorkoutInTheDayItStartedIn() {
        val sets = listOf(set())
        val history = listOf(
            // Before the first day: not counted.
            Workout(50L, 90L, sets),
            // Day 1: two workouts.
            Workout(100L, 130L, sets),
            Workout(150L, 199L, sets),
            // Day 3: starts in the day and ends after it.
            Workout(390L, 450L, sets),
        )
        assertEquals(listOf(79L, 0L, 60L), WorkoutMath.durationByDay(history, listOf(100L, 200L, 300L)))
        assertEquals(emptyList<Long>(), WorkoutMath.durationByDay(history, emptyList()))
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
