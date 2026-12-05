package com.cronorep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutExportTest {

    private val history = listOf(
        Workout(
            startMs = 1_000_000L,
            endMs = 1_000_000L + 400_000L,
            sets = listOf(
                SetEntry(0L, 90_000L, false),
                SetEntry(40_000L, 180_000L, true),
                SetEntry(45_500L, 0L, false),
            ),
        ),
    )

    private val text = WorkoutExport.text(history, restSeconds = 90, longRestSeconds = 180) { "day $it" }

    @Test
    fun eachSetIsOneLineWithSecondsAndTheLongRestMark() {
        val lines = text.lines()
        val start = lines.indexOf("Workout: day 1000000")
        assertTrue(start >= 0)
        assertEquals("Duration 6:40. 3 sets. 2 exercises. Work 1:25. Rest 4:30.", lines[start + 1])
        assertEquals("1, -, 90", lines[start + 2])
        assertEquals("2, 40, 180, long", lines[start + 3])
        assertEquals("3, 46, -", lines[start + 4])
    }

    @Test
    fun theTextSaysHowToReadItAndGivesTheSettings() {
        assertTrue(text.startsWith(WorkoutExport.QUESTION))
        assertTrue(text.contains("Rest setting: 90 s. Long rest setting: 180 s."))
        assertTrue(text.contains("Workouts: 1, newest first."))
    }
}
