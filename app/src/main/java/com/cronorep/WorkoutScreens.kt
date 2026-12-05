package com.cronorep

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

/** The dark surface of a stats card. The screen behind it stays black to save power. */
private val CardColor = Color(0xFF141A24)
private val WorkColor = Color(0xFFE5E7EB)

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
    val listState = rememberScalingLazyListState()

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item { Text("Stats", color = Dim, fontSize = 13.sp) }
            if (preview != null) {
                item {
                    StatCard(
                        label = "NOW",
                        value = shortDuration(preview.durationMs),
                        unit = null,
                        caption = WorkoutMath.plural(preview.sets.size, "set") + " \u00B7 " +
                            WorkoutMath.plural(preview.exercises, "exercise"),
                        workMs = preview.workMs,
                        restMs = preview.restMs,
                    )
                }
                item {
                    Button(
                        onClick = onFinish,
                        modifier = Modifier.fillMaxWidth(0.82f).height(38.dp),
                        colors = ButtonDefaults.buttonColors(backgroundColor = Orange, contentColor = Color.Black),
                    ) { Text("Finish workout", fontSize = 13.sp, fontWeight = FontWeight.Bold) }
                }
            }
            item {
                StatCard(
                    label = "LAST 7 DAYS",
                    value = week.workouts.toString(),
                    unit = if (week.workouts == 1) "workout" else "workouts",
                    caption = null,
                    workMs = week.workMs,
                    restMs = week.restMs,
                )
            }
            if (recent.isEmpty() && preview == null) {
                item {
                    Text(
                        "No workouts yet. Tap after each set. Press End when you finish.",
                        color = Dim,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 18.dp),
                    )
                }
            }
            items(recent.size) { index ->
                val workout = recent[index]
                WorkoutRow(workout) { detail = workout }
            }
            item { DoneButton(onDone) }
        }
        PositionIndicator(scalingLazyListState = listState)
    }
}

/**
 * One block of numbers: a small label, one big value, then the work time and
 * the rest time. The bar shows the share of each at a glance.
 */
@Composable
private fun StatCard(label: String, value: String, unit: String?, caption: String?, workMs: Long, restMs: Long) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(CardColor)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = Green, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Row {
            Text(
                value,
                color = Color.White,
                fontSize = 28.sp,
                lineHeight = 32.sp,
                modifier = Modifier.alignByBaseline(),
            )
            if (unit != null) {
                Text(
                    " $unit",
                    color = Dim,
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        if (caption != null) Text(caption, color = Dim, fontSize = 11.sp, lineHeight = 14.sp)
        if (workMs > 0L || restMs > 0L) {
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth().height(4.dp)) {
                if (workMs > 0L) {
                    Box(Modifier.weight(workMs.toFloat()).fillMaxHeight().clip(CircleShape).background(WorkColor))
                }
                if (workMs > 0L && restMs > 0L) Spacer(Modifier.width(2.dp))
                if (restMs > 0L) {
                    Box(Modifier.weight(restMs.toFloat()).fillMaxHeight().clip(CircleShape).background(Green))
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth()) {
                LabeledTime("WORK", workMs, WorkColor, Alignment.Start)
                Spacer(Modifier.weight(1f))
                LabeledTime("REST", restMs, Green, Alignment.End)
            }
        }
    }
}

@Composable
private fun LabeledTime(label: String, ms: Long, color: Color, alignment: Alignment.Horizontal) {
    Column(horizontalAlignment = alignment) {
        Text(label, color = Dim, fontSize = 9.sp, lineHeight = 11.sp, letterSpacing = 0.5.sp)
        Text(shortDuration(ms), color = color, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
    }
}

/** One finished workout in the list. The day is at the left and the duration is at the right. */
@Composable
private fun WorkoutRow(workout: Workout, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(CardColor)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                formatDate("EEE d MMM", workout.startMs),
                color = Color.White,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            Text(
                formatDate("HH:mm", workout.startMs) + " \u00B7 " + WorkoutMath.plural(workout.sets.size, "set"),
                color = Dim,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                maxLines = 1,
            )
        }
        Text(shortDuration(workout.durationMs), color = Color.White, fontSize = 15.sp, maxLines = 1)
    }
}

/** The sets of one workout: number, work time, rest time. A long rest is orange. */
@Composable
private fun SetsScreen(workout: Workout, onDone: () -> Unit) {
    val listState = rememberScalingLazyListState()
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        formatDate("EEE d MMM", workout.startMs),
                        color = Color.White,
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        shortDuration(workout.durationMs) + " \u00B7 " + WorkoutMath.plural(workout.exercises, "exercise"),
                        color = Dim,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                    )
                }
            }
            item { SetRow("SET", "WORK", "REST", Dim, Dim, header = true) }
            items(workout.sets.size) { index ->
                val entry = workout.sets[index]
                SetRow(
                    number = "${index + 1}",
                    work = if (entry.workMs > 0L) shortDuration(entry.workMs) else "-",
                    rest = if (entry.restMs > 0L) shortDuration(entry.restMs) else "-",
                    workColor = WorkColor,
                    restColor = if (entry.longRest) Orange else Green,
                )
            }
            item { DoneButton(onDone) }
        }
        PositionIndicator(scalingLazyListState = listState)
    }
}

/** Three columns with fixed places, so the numbers of all rows are in line. */
@Composable
private fun SetRow(
    number: String,
    work: String,
    rest: String,
    workColor: Color,
    restColor: Color,
    header: Boolean = false,
) {
    val size = if (header) 9.sp else 14.sp
    val spacing = if (header) 0.5.sp else 0.sp
    Row(Modifier.fillMaxWidth(0.68f), verticalAlignment = Alignment.CenterVertically) {
        Text(number, color = Dim, fontSize = size, letterSpacing = spacing, modifier = Modifier.width(34.dp))
        Text(work, color = workColor, fontSize = size, letterSpacing = spacing, modifier = Modifier.weight(1f))
        Text(rest, color = restColor, fontSize = size, letterSpacing = spacing, textAlign = TextAlign.End)
    }
}

@Composable
private fun DoneButton(onDone: () -> Unit) {
    Button(
        onClick = onDone,
        modifier = Modifier.width(90.dp).height(38.dp),
        colors = ButtonDefaults.buttonColors(backgroundColor = Green, contentColor = Color.Black),
    ) { Text("Done", fontWeight = FontWeight.Bold) }
}

/** Short enough for a watch. Under 1 hour: "12:34". Longer: "1h 05m". */
private fun shortDuration(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000
    return if (seconds < 3600) {
        "%d:%02d".format(seconds / 60, seconds % 60)
    } else {
        "%dh %02dm".format(seconds / 3600, seconds % 3600 / 60)
    }
}

private fun formatDate(pattern: String, ms: Long): String =
    SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
