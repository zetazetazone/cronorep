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
import androidx.compose.foundation.lazy.rememberLazyListState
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

    // Declared here, so the list keeps its place when the user comes back from a sets list.
    val listState = rememberLazyListState()

    if (shown != null) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { StatsHeader("Sets", "Back") { detail = null } }
            item { Text(formatWorkoutStart(shown.startMs), color = Dim, fontSize = 14.sp) }
            item { SetRow("Set", "Work", "Rest", Dim, Dim) }
            itemsIndexed(shown.sets) { index, entry ->
                SetRow(
                    number = "${index + 1}",
                    work = if (entry.workMs > 0L) WorkoutMath.formatDuration(entry.workMs) else "–",
                    rest = if (entry.restMs > 0L) WorkoutMath.formatDuration(entry.restMs) else "–",
                    workColor = Color.White,
                    // A long rest is orange.
                    restColor = if (entry.longRest) Orange else Green,
                )
            }
        }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { StatsHeader("Stats", "Done", onDone) }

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

/** The title and the green button at the top of both lists. */
@Composable
private fun StatsHeader(title: String, button: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.weight(1f))
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Color.Black),
        ) { Text(button, fontWeight = FontWeight.Bold) }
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
