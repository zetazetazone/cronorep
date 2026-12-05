package com.cronorep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RestPlanTest {

    @Test
    fun restTimesFillTheSessionAndRoundDownToTheStep() {
        // 12 sets of 40 s = 480 s of work. 2220 s are left for 8 short rests and 3 long rests.
        // A long rest counts as 2 short rests: 2220 / 14 = 158, rounded down to 155.
        val plan = RestPlan.recommend(exercises = 4, setsPerExercise = 3, sessionSeconds = 45 * 60, workSeconds = 40)
        assertEquals(RestPlanResult(restSeconds = 155, longRestSeconds = 310, totalSeconds = 2650, capped = false), plan)
    }

    @Test
    fun aPlanThatDoesNotFitGivesNull() {
        // 120 s are left for the rests: less than the shortest rest for each of them.
        assertNull(RestPlan.recommend(exercises = 4, setsPerExercise = 3, sessionSeconds = 600, workSeconds = 40))
        // The sets alone are longer than the session.
        assertNull(RestPlan.recommend(exercises = 4, setsPerExercise = 3, sessionSeconds = 300, workSeconds = 40))
    }

    @Test
    fun restTimesStopAtTheLongestRestOfTheTimer() {
        val plan = RestPlan.recommend(exercises = 1, setsPerExercise = 2, sessionSeconds = 3600, workSeconds = 40)
        assertEquals(RestPlanResult(restSeconds = 300, longRestSeconds = 600, totalSeconds = 380, capped = true), plan)
    }

    @Test
    fun oneSetNeedsNoRest() {
        assertNull(RestPlan.recommend(exercises = 1, setsPerExercise = 1, sessionSeconds = 3600, workSeconds = 40))
    }

    @Test
    fun oneSetForEachExerciseUsesOnlyLongRests() {
        // 3 sets of 30 s = 90 s. 510 s are left for 2 long rests: 510 / 4 = 127, rounded down to 125.
        val plan = RestPlan.recommend(exercises = 3, setsPerExercise = 1, sessionSeconds = 600, workSeconds = 30)
        assertEquals(RestPlanResult(restSeconds = 125, longRestSeconds = 250, totalSeconds = 590, capped = false), plan)
    }

    @Test
    fun averageWorkUsesOnlySetsWithAKnownWorkTime() {
        val history = listOf(
            Workout(0L, 1L, listOf(SetEntry(0L, 90_000L, false), SetEntry(41_000L, 90_000L, false))),
            Workout(0L, 1L, listOf(SetEntry(52_000L, 90_000L, true))),
        )
        // (41 + 52) / 2 = 46.5 s, to the nearest step of 5 s.
        assertEquals(45, RestPlan.averageWorkSeconds(history))
        assertNull(RestPlan.averageWorkSeconds(emptyList()))
        assertNull(RestPlan.averageWorkSeconds(listOf(Workout(0L, 1L, listOf(SetEntry(0L, 90_000L, false))))))
    }
}
