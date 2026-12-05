package com.cronorep.mobile

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cronorep.RestPlan
import com.cronorep.RestPlanResult
import com.cronorep.RestTimer
import com.cronorep.WorkoutMath
import com.cronorep.Workouts
import com.cronorep.formatTime

private const val PREFS = "cronorep"
private const val KEY_EXERCISES = "plan_exercises"
private const val KEY_SETS = "plan_sets"
private const val KEY_MINUTES = "plan_minutes"
private const val KEY_WORK = "plan_work_seconds"

private const val MAX_EXERCISES = 20
private const val MAX_SETS = 10
private const val MIN_MINUTES = 10
private const val MAX_MINUTES = 180
private const val MINUTES_STEP = 5
private const val MAX_WORK_SECONDS = 300

/** The usual session times, for one tap. */
private val MINUTES_CHOICES = listOf(30, 45, 60, 90)

/**
 * The user gives the workout and the session time. The page gives the rest
 * times that make the workout fit. "Use these times" saves them as the rest
 * time and the long rest time.
 */
@Composable
fun PlanScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    // The usual time of one set comes from the log, when the log has work times.
    val logWork = remember { RestPlan.averageWorkSeconds(Workouts.history) }
    val step = RestTimer.STEP_SECONDS

    var exercises by rememberSaveable { mutableIntStateOf(prefs.getInt(KEY_EXERCISES, 5).coerceIn(1, MAX_EXERCISES)) }
    var sets by rememberSaveable { mutableIntStateOf(prefs.getInt(KEY_SETS, 3).coerceIn(1, MAX_SETS)) }
    var minutes by rememberSaveable {
        mutableIntStateOf(prefs.getInt(KEY_MINUTES, 60).coerceIn(MIN_MINUTES, MAX_MINUTES))
    }
    var work by rememberSaveable {
        mutableIntStateOf(
            prefs.getInt(KEY_WORK, logWork ?: RestPlan.DEFAULT_WORK_SECONDS).coerceIn(step, MAX_WORK_SECONDS)
        )
    }

    // The plan is there again at the next visit.
    DisposableEffect(Unit) {
        onDispose {
            prefs.edit()
                .putInt(KEY_EXERCISES, exercises)
                .putInt(KEY_SETS, sets)
                .putInt(KEY_MINUTES, minutes)
                .putInt(KEY_WORK, work)
                .apply()
        }
    }

    val plan = RestPlan.recommend(exercises, sets, minutes * 60, work)

    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { PageHeader("Plan", "Back", onDone) }
            item {
                Text(
                    "Say what you plan to do. You get the rest times that fit your session.",
                    color = Dim,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            item { SectionTitle("Your workout") }
            item {
                Card(padding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                    NumberRow(
                        title = "Exercises",
                        value = exercises.toString(),
                        canLess = exercises > 1,
                        canMore = exercises < MAX_EXERCISES,
                        onLess = { exercises-- },
                        onMore = { exercises++ },
                    )
                    HorizontalDivider(color = Line)
                    NumberRow(
                        title = "Sets for each exercise",
                        value = sets.toString(),
                        canLess = sets > 1,
                        canMore = sets < MAX_SETS,
                        onLess = { sets-- },
                        onMore = { sets++ },
                    )
                    HorizontalDivider(color = Line)
                    NumberRow(
                        title = "Time for one set",
                        note = logWork?.let { "Your log says ${formatTime(it.toLong())}." },
                        value = formatTime(work.toLong()),
                        canLess = work > step,
                        canMore = work < MAX_WORK_SECONDS,
                        onLess = { work -= step },
                        onMore = { work += step },
                    )
                }
            }

            item { SectionTitle("Your session") }
            item {
                Card(padding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MINUTES_CHOICES.forEach { choice ->
                            ChoicePill("$choice min", selected = choice == minutes, modifier = Modifier.weight(1f)) {
                                minutes = choice
                            }
                        }
                    }
                    NumberRow(
                        title = "Session time",
                        note = "Minutes in the gym.",
                        value = minutes.toString(),
                        canLess = minutes > MIN_MINUTES,
                        canMore = minutes < MAX_MINUTES,
                        onLess = { minutes -= MINUTES_STEP },
                        onMore = { minutes += MINUTES_STEP },
                    )
                }
            }
        }

        // The answer always stays on screen, so each change shows at once.
        Card(Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp)) {
            if (plan == null) {
                Text(
                    if (exercises * sets < 2) {
                        "One set needs no rest."
                    } else {
                        "This plan does not fit in the session. Add time or take out sets."
                    },
                    color = Orange,
                    fontSize = 15.sp,
                )
            } else {
                PlanResult(plan, exercises, sets, work)
                PrimaryButton(
                    "Use these times",
                    onClick = {
                        RestTimer.setRest(context, plan.restSeconds)
                        RestTimer.setLongRest(context, plan.longRestSeconds)
                        onDone()
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                )
            }
        }
    }
}

/** The two rest times, and how the session divides in work, rest and long rest. */
@Composable
private fun PlanResult(plan: RestPlanResult, exercises: Int, sets: Int, work: Int) {
    val workTotal = exercises * sets * work
    val longTotal = (exercises - 1) * plan.longRestSeconds
    val restTotal = plan.totalSeconds - workTotal - longTotal
    Row(Modifier.fillMaxWidth()) {
        Metric(formatTime(plan.restSeconds.toLong()), "Rest", Modifier.weight(1f), Green, size = 44)
        Metric(formatTime(plan.longRestSeconds.toLong()), "Long rest", Modifier.weight(1f), Orange, size = 44)
    }
    SplitBar(
        listOf(workTotal.toLong() to Paper, restTotal.toLong() to Green, longTotal.toLong() to Orange),
        Modifier.padding(top = 12.dp, bottom = 8.dp),
    )
    Text(
        "Planned session ${WorkoutMath.formatDuration(plan.totalSeconds * 1000L)}. " +
            "Work ${WorkoutMath.formatDuration(workTotal * 1000L)}. " +
            "Rest ${WorkoutMath.formatDuration((restTotal + longTotal) * 1000L)}." +
            if (plan.capped) " The rest times are at the limit of the timer." else "",
        color = Dim,
        fontSize = 13.sp,
    )
}

/** A number with a minus button and a plus button. */
@Composable
private fun NumberRow(
    title: String,
    value: String,
    canLess: Boolean,
    canMore: Boolean,
    onLess: () -> Unit,
    onMore: () -> Unit,
    note: String? = null,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = Paper, fontSize = 17.sp)
            if (note != null) Text(note, color = Dim, fontSize = 13.sp)
        }
        RoundIconButton(R.drawable.ic_minus, "Less: $title", onLess, enabled = canLess, size = 44.dp)
        Text(
            value,
            color = Paper,
            style = digitStyle(28),
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.width(76.dp),
        )
        RoundIconButton(R.drawable.ic_plus, "More: $title", onMore, enabled = canMore, size = 44.dp)
    }
}
