package com.cronorep.mobile

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cronorep.RestTimer
import com.cronorep.SetEntry
import com.cronorep.Workout
import com.cronorep.WorkoutExport
import com.cronorep.WorkoutMath
import com.cronorep.Workouts
import com.cronorep.formatWorkoutStart
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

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
    // Today and the 6 days before it. The chart and the totals use the same days.
    val days = remember(now) { lastDays(now, 7) }
    val week = WorkoutMath.totalsSince(Workouts.history, days.first().startMs)
    val dayTotals = WorkoutMath.durationByDay(Workouts.history, days.map { it.startMs })

    // Declared here, so the list keeps its place when the user comes back from a sets list.
    val listState = rememberLazyListState()

    if (shown != null) {
        SetsList(shown) { detail = null }
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),
            contentPadding = PagePadding,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { PageHeader("Stats", "Done", onDone) }

            if (preview != null) {
                item { SectionTitle("Now") }
                item {
                    Card {
                        WorkoutNumbers(preview)
                        PrimaryButton(
                            "Finish workout",
                            onClick = onFinish,
                            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        )
                    }
                }
            }

            item { SectionTitle("Last 7 days") }
            item {
                Card {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Metric(
                            week.workouts.toString(),
                            if (week.workouts == 1) "workout" else "workouts",
                            modifier = Modifier.width(96.dp),
                            size = 56,
                        )
                        DayBars(days, dayTotals, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        Metric(WorkoutMath.formatDuration(week.workMs), "Work", Modifier.weight(1f), size = 26)
                        Metric(WorkoutMath.formatDuration(week.restMs), "Rest", Modifier.weight(1f), Green, size = 26)
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.weight(1f)) { SectionTitle("Workouts") }
                    if (Workouts.history.isNotEmpty()) {
                        QuietButton("Export", onClick = { shareLog(context) }, container = Panel)
                    }
                }
            }
            if (Workouts.history.isEmpty()) {
                item {
                    if (preview == null) {
                        NoWorkouts("No workouts yet", "Tap after each set. Press End when you finish.")
                    } else {
                        NoWorkouts("No finished workouts yet", "This workout shows here after you finish it.")
                    }
                }
            }
            items(Workouts.history) { workout ->
                Card(onClick = { detail = workout }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                formatWorkoutStart(workout.startMs),
                                color = Paper,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "${WorkoutMath.plural(workout.sets.size, "set")} · " +
                                    WorkoutMath.plural(workout.exercises, "exercise"),
                                color = Dim,
                                fontSize = 14.sp,
                            )
                            Text(
                                "Work ${WorkoutMath.formatDuration(workout.workMs)} · " +
                                    "Rest ${WorkoutMath.formatDuration(workout.restMs)}",
                                color = Dim,
                                style = TextStyle(fontSize = 14.sp, fontFeatureSettings = TABULAR),
                            )
                        }
                        Text(
                            WorkoutMath.formatDuration(workout.durationMs),
                            color = Paper,
                            style = digitStyle(26),
                            modifier = Modifier.padding(start = 12.dp),
                        )
                        Icon(
                            painterResource(R.drawable.ic_caret_right),
                            contentDescription = null,
                            tint = Dim,
                            modifier = Modifier.padding(start = 6.dp).size(18.dp),
                        )
                    }
                }
            }
            if (Workouts.history.isNotEmpty()) {
                item {
                    Text(
                        "Export gives your log as text. Send it to an AI chat app to get tips for your training.",
                        color = Dim,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

/**
 * Opens the Android share sheet with the log as text. The user chooses the app,
 * for example an AI assistant. The app itself sends nothing.
 */
private fun shareLog(context: Context) {
    // English dates: the rest of the text is English too.
    val date = SimpleDateFormat("EEE d MMM yyyy HH:mm", Locale.US)
    val text = WorkoutExport.text(Workouts.history, RestTimer.restSeconds, RestTimer.longRestSeconds) {
        date.format(Date(it))
    }
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "CronoRep workout log")
        .putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Send your workout log"))
}

private val PagePadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 24.dp)

/** The sets of one workout. A long rest ends an exercise, so the sets are in one card for each exercise. */
@Composable
private fun SetsList(workout: Workout, onBack: () -> Unit) {
    val groups = remember(workout) { exerciseGroups(workout.sets) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),
        contentPadding = PagePadding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIconButton(R.drawable.ic_arrow_left, "Back", onBack, container = Panel)
                Text(
                    formatWorkoutStart(workout.startMs),
                    color = Paper,
                    style = labelStyle(30, spacing = 0f),
                    maxLines = 1,
                    modifier = Modifier.padding(start = 12.dp).semantics { heading() },
                )
            }
        }
        item { Card(Modifier.padding(top = 6.dp)) { WorkoutNumbers(workout) } }

        itemsIndexed(groups) { index, group ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionTitle("Exercise ${index + 1}")
                Card(padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                    SetRow("Set", "Work", "Rest", Dim, Dim, header = true)
                    group.forEach { (number, entry) ->
                        SetRow(
                            number = "$number",
                            work = if (entry.workMs > 0L) WorkoutMath.formatDuration(entry.workMs) else "-",
                            rest = if (entry.restMs > 0L) WorkoutMath.formatDuration(entry.restMs) else "-",
                            workColor = Paper,
                            // A long rest is orange.
                            restColor = if (entry.longRest) Orange else Green,
                            note = if (entry.longRest) "long rest" else null,
                        )
                    }
                }
            }
        }
    }
}

/** The sets with their numbers from 1, cut after each long rest. */
private fun exerciseGroups(sets: List<SetEntry>): List<List<Pair<Int, SetEntry>>> {
    val groups = mutableListOf<MutableList<Pair<Int, SetEntry>>>()
    var current: MutableList<Pair<Int, SetEntry>>? = null
    sets.forEachIndexed { index, entry ->
        val group = current ?: mutableListOf<Pair<Int, SetEntry>>().also { groups.add(it) }
        group.add(index + 1 to entry)
        current = if (entry.longRest) null else group
    }
    return groups
}

/** Duration, sets, exercises, work time and rest time of one workout. */
@Composable
private fun WorkoutNumbers(workout: Workout) {
    Row(Modifier.fillMaxWidth()) {
        Metric(WorkoutMath.formatDuration(workout.durationMs), "Duration", Modifier.weight(1.4f))
        Metric(workout.sets.size.toString(), if (workout.sets.size == 1) "Set" else "Sets", Modifier.weight(1f))
        Metric(workout.exercises.toString(), if (workout.exercises == 1) "Exercise" else "Exercises", Modifier.weight(1f))
    }
    WorkRestBar(workout.workMs, workout.restMs, Modifier.padding(top = 16.dp, bottom = 12.dp))
    Row(Modifier.fillMaxWidth()) {
        Metric(WorkoutMath.formatDuration(workout.workMs), "Work", Modifier.weight(1f), size = 26)
        Metric(WorkoutMath.formatDuration(workout.restMs), "Rest", Modifier.weight(1f), Green, size = 26)
    }
}

@Composable
private fun SetRow(
    number: String,
    work: String,
    rest: String,
    workColor: Color,
    restColor: Color,
    header: Boolean = false,
    note: String? = null,
) {
    val style = if (header) TextStyle(fontSize = 13.sp) else digitStyle(22)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(number, color = Dim, style = style, modifier = Modifier.width(52.dp))
        Text(work, color = workColor, style = style, modifier = Modifier.weight(1f))
        // The colour is not the only sign of a long rest.
        if (note != null) Text(note, color = Dim, fontSize = 13.sp, modifier = Modifier.padding(end = 10.dp))
        Text(rest, color = restColor, style = style, textAlign = TextAlign.End)
    }
}

@Composable
private fun NoWorkouts(title: String, note: String) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(R.drawable.ic_barbell), contentDescription = null, tint = Dim, modifier = Modifier.size(36.dp))
        Text(title, color = Paper, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
        Text(note, color = Dim, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

/** One day of the chart. [letter] is the first letter of the weekday name. */
private class Day(val startMs: Long, val letter: String, val name: String)

/** The last [count] days, oldest first. The last one is today. Each starts at midnight, local time. */
private fun lastDays(nowMs: Long, count: Int): List<Day> {
    val calendar = Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        // The calendar steps by days, so a clock change does not move the start of a day.
        add(Calendar.DAY_OF_YEAR, -(count - 1))
    }
    val shortName = SimpleDateFormat("EEE", Locale.getDefault())
    val fullName = SimpleDateFormat("EEEE", Locale.getDefault())
    return List(count) {
        val date = Date(calendar.timeInMillis)
        val day = Day(date.time, shortName.format(date).take(1).uppercase(), fullName.format(date))
        calendar.add(Calendar.DAY_OF_YEAR, 1)
        day
    }
}

/** One bar for each day: the workout time of that day. The last bar is today. */
@Composable
private fun DayBars(days: List<Day>, totalsMs: List<Long>, modifier: Modifier = Modifier) {
    val maxMs = totalsMs.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val barShape = RoundedCornerShape(5.dp)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        days.forEachIndexed { index, day ->
            val ms = totalsMs.getOrElse(index) { 0L }
            val today = index == days.lastIndex
            Column(
                modifier = Modifier.weight(1f).clearAndSetSemantics {
                    contentDescription = day.name + ": " +
                        if (ms > 0L) WorkoutMath.formatDuration(ms) else "no workout"
                },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.height(56.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            // A day with no workout keeps a short mark, so the 7 days always show.
                            .height(if (ms > 0L) (8f + 48f * ms / maxMs).dp else 4.dp)
                            .clip(barShape)
                            .background(if (ms > 0L) Green else PanelHigh)
                    )
                }
                Text(
                    day.letter,
                    color = if (today) Paper else Dim,
                    fontSize = 12.sp,
                    fontWeight = if (today) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}
