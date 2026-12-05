package com.cronorep.mobile

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.cronorep.RestTimer
import com.cronorep.Workout
import com.cronorep.WorkoutExport
import com.cronorep.WorkoutMath
import com.cronorep.Workouts
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/** How far back the export goes. [days] null = the whole log. */
private enum class TimeFrame(val label: String, val days: Int?) {
    WEEK("7 days", 7),
    MONTH("30 days", 30),
    ALL("All", null),
}

/**
 * The workout log as text, for an AI chat app. The user sees what goes out,
 * then shares it or copies it. The app itself sends nothing.
 */
@Composable
fun ExportScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    var frameIndex by rememberSaveable { mutableIntStateOf(TimeFrame.MONTH.ordinal) }
    val frame = TimeFrame.entries[frameIndex]
    val now = remember { System.currentTimeMillis() }
    val workouts = remember(frame, Workouts.history) {
        val days = frame.days
        if (days == null) {
            Workouts.history
        } else {
            // Today and the days before it, the same rule as "Last 7 days" on the stats page.
            val since = startOfDay(now, daysAgo = days - 1)
            Workouts.history.filter { it.startMs >= since }
        }
    }
    val text = remember(workouts) { exportText(workouts) }
    val canExport = workouts.isNotEmpty()

    // "Copied" shows for a short time on the button.
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2000)
            copied = false
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { PageHeader("Export", "Back", onDone) }
            item {
                Text(
                    "Get your log as text. Send it to an AI chat app and ask for training tips.",
                    color = Dim,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            item { SectionTitle("Time frame") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeFrame.entries.forEach { choice ->
                        ChoicePill(choice.label, selected = choice == frame, modifier = Modifier.weight(1f)) {
                            frameIndex = choice.ordinal
                        }
                    }
                }
            }

            item { SectionTitle("What goes in the text") }
            item {
                Card {
                    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                        Metric(
                            workouts.size.toString(),
                            if (workouts.size == 1) "Workout" else "Workouts",
                            Modifier.weight(1f),
                        )
                        val sets = workouts.sumOf { it.sets.size }
                        Metric(sets.toString(), if (sets == 1) "Set" else "Sets", Modifier.weight(1f))
                        Metric(
                            WorkoutMath.formatDuration(workouts.sumOf { it.durationMs }),
                            "Gym time",
                            Modifier.weight(1.4f),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Included("The work time and the rest time of each set.")
                        Included("Your rest time settings.")
                        Included("A question for the AI. You can change it before you send.")
                    }
                }
            }

            item { SectionTitle("Preview") }
            item {
                Card {
                    Text(
                        if (canExport) text else "No workouts in this time frame.",
                        color = Dim,
                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 1.45.em),
                        maxLines = 12,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // The two actions always stay on screen.
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            QuietButton(
                if (copied) "Copied" else "Copy text",
                onClick = {
                    copyText(context, text)
                    copied = true
                },
                enabled = canExport,
                modifier = Modifier.weight(1f).heightIn(min = 56.dp),
            )
            PrimaryButton(
                "Share",
                onClick = { shareText(context, text) },
                enabled = canExport,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun Included(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Green, modifier = Modifier.size(18.dp))
        Text(text, color = Paper, fontSize = 15.sp, modifier = Modifier.padding(start = 12.dp))
    }
}

private fun exportText(workouts: List<Workout>): String {
    // English dates: the rest of the text is English too.
    val date = SimpleDateFormat("EEE d MMM yyyy HH:mm", Locale.US)
    return WorkoutExport.text(workouts, RestTimer.restSeconds, RestTimer.longRestSeconds) {
        date.format(Date(it))
    }
}

/** Opens the Android share sheet. The user chooses the app. */
private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "CronoRep workout log")
        .putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Send your workout log"))
}

private fun copyText(context: Context, text: String) {
    context.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("CronoRep workout log", text))
}

/** Midnight, local time, [daysAgo] days before [nowMs]. */
private fun startOfDay(nowMs: Long, daysAgo: Int): Long = Calendar.getInstance().apply {
    timeInMillis = nowMs
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    add(Calendar.DAY_OF_YEAR, -daysAgo)
}.timeInMillis
