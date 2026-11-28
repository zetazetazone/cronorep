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
import androidx.compose.ui.semantics.Role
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
                role = Role.Button,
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
                rest = if (entry.restMs > 0L) WorkoutMath.formatDuration(entry.restMs) else "–",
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
