package com.cronorep.mobile

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.cronorep.BackgroundKind
import com.cronorep.Billing
import com.cronorep.Gradient
import com.cronorep.Look
import com.cronorep.LookSettings
import com.cronorep.RestTimer
import com.cronorep.Trial
import com.cronorep.Workouts
import com.cronorep.formatTime
import kotlinx.coroutines.delay

/** The rest timer. It works the same as the watch timer: tap anywhere to start or restart. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TimerScreen(onTap: () -> Unit, onLongRest: () -> Unit, onOpenSettings: () -> Unit, onStats: () -> Unit) {
    val startedAt = RestTimer.startedAt
    val look = Look.settings
    val workout = Workouts.active
    // Long rest and End show while a workout is open. Minimalist mode hides them.
    val showButtons = workout != null && !look.minimalist
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    LaunchedEffect(startedAt, look.saveBattery) {
        while (startedAt != 0L) {
            now = SystemClock.elapsedRealtime()
            // Dim mode: one screen update each second, on the whole second since the tap,
            // so "REST 0:01" never stays on screen after the end vibration.
            delay(if (look.saveBattery) 1000L - (SystemClock.elapsedRealtime() - startedAt) % 1000L else 100L)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Start rest timer",
                onLongClickLabel = "Open settings",
                onClick = onTap,
                onLongClick = onOpenSettings,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // The ring is as wide as the screen. On a short or wide screen the height sets the limit.
        val ring = minOf(maxWidth, maxHeight * 0.62f)
        // Sizes come from the ring. Dividing by the font scale (toSp) keeps the drawn size fixed in dp,
        // so the digits always fit inside the ring.
        val timeSize = with(LocalDensity.current) { (ring * 0.34f).toSp() }
        val overtimeSize = with(LocalDensity.current) { (ring * 0.28f).toSp() }
        val longOvertimeSize = with(LocalDensity.current) { (ring * 0.21f).toSp() }

        val running = startedAt != 0L
        val totalMs = RestTimer.runSeconds * 1000L
        val elapsedMs = if (running) (now - startedAt).coerceAtLeast(0L) else 0L
        val resting = !running || elapsedMs < totalMs
        // Green changes to orange at the rest end.
        val stateColor by animateColorAsState(if (resting) Green else Orange, label = "state")

        LookBackground(look)

        // A new install, before any trial use: say at once that the trial time goes to our server.
        // The buttons use the same place, so the note shows only without them.
        if (!Billing.unlocked && Trial.usedMs == 0L && !showButtons) {
            Text(
                Trial.SERVER_NOTE,
                color = Dim,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding()
                    .padding(horizontal = 28.dp, vertical = 20.dp),
            )
        }

        if (!look.minimalist) {
            ProgressRing(
                // The idle screen shows the empty ring, so nothing moves at the first tap.
                progress = when {
                    !running -> 0f
                    resting -> 1f - elapsedMs.toFloat() / totalMs
                    else -> 1f
                },
                color = stateColor,
                modifier = Modifier.size(ring).padding(24.dp),
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (!running) {
                Text("TAP TO START", color = Green, style = labelStyle(24, spacing = 3f))
                BigTime(formatTime(RestTimer.restSeconds.toLong()), Paper, timeSize)
                Text("Hold to set time", color = Dim, fontSize = 15.sp)
            } else {
                if (resting) {
                    val remainingSeconds = (totalMs - elapsedMs + 999) / 1000
                    Text("REST", color = stateColor, style = labelStyle(26, spacing = 4f))
                    BigTime(formatTime(remainingSeconds), Paper, timeSize)
                } else {
                    val overtime = "+" + formatTime((elapsedMs - totalMs) / 1000)
                    Text("GO", color = stateColor, style = labelStyle(26, spacing = 4f))
                    // More than 99 minutes: smaller digits, so the time stays inside the ring.
                    BigTime(overtime, stateColor, if (overtime.length <= 6) overtimeSize else longOvertimeSize)
                }
                if (!look.minimalist) {
                    // During the rest: the set that is done. After the rest end: the next set.
                    val setNumber = workout?.let { if (resting) it.setNumber else it.setNumber + 1 }
                    Text(
                        buildAnnotatedString {
                            if (setNumber != null) {
                                withStyle(SpanStyle(color = Paper, fontWeight = FontWeight.SemiBold)) {
                                    append("Set $setNumber")
                                }
                                append("  ·  ")
                            }
                            append("total " + formatTime(elapsedMs / 1000))
                        },
                        color = Dim,
                        style = TextStyle(fontSize = 17.sp, fontFeatureSettings = TABULAR),
                    )
                }
            }
        }

        RoundIconButton(
            icon = R.drawable.ic_chart_bar,
            description = "Stats",
            onClick = onStats,
            modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(12.dp),
            container = OverlayPanel,
        )

        RoundIconButton(
            icon = R.drawable.ic_gear_six,
            description = "Settings",
            onClick = onOpenSettings,
            modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(12.dp),
            container = OverlayPanel,
        )

        if (showButtons) {
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().fillMaxWidth()
                    .padding(horizontal = 20.dp).padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                QuietButton(
                    "Long rest " + formatTime(RestTimer.longRestSeconds.toLong()),
                    onClick = onLongRest,
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                    container = OverlayPanel,
                )
                // End opens the stats page. The "Finish workout" button is there.
                QuietButton(
                    "End",
                    onClick = onStats,
                    modifier = Modifier.widthIn(min = 104.dp).heightIn(min = 56.dp),
                    container = OverlayPanel,
                )
            }
        }
    }
}

/** A control on the timer. It must be easy to see on black, on a gradient and on a GIF. */
private val OverlayPanel = PanelHigh.copy(alpha = 0.85f)

/** The time in the middle of the ring. */
@Composable
private fun BigTime(text: String, color: Color, size: TextUnit) {
    Text(
        text,
        color = color,
        fontSize = size,
        fontFamily = Display,
        fontWeight = FontWeight.SemiBold,
        style = TextStyle(fontFeatureSettings = TABULAR),
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun ProgressRing(progress: Float, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val stroke = 12.dp.toPx()
        val topLeft = Offset(stroke / 2, stroke / 2)
        val arcSize = Size(size.width - stroke, size.height - stroke)
        // White with low alpha: the track shows on each background.
        drawArc(Color.White.copy(alpha = 0.12f), -90f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
        if (progress > 0f) {
            drawArc(color, -90f, 360f * progress, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}

/** Behind the idle screen and the running timer. */
@Composable
private fun LookBackground(look: LookSettings) {
    when (look.effectiveBackground) {
        BackgroundKind.GRADIENT -> GradientBackground(look.gradient)
        BackgroundKind.GIF_RANDOM, BackgroundKind.GIF_FIXED -> Look.gifUrl?.let { GifBackground(it) }
        BackgroundKind.BLACK -> Unit
    }
}

@Composable
private fun GradientBackground(gradient: Gradient) {
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(gradient.top), Color(gradient.bottom))))
    )
    DarkLayer()
}

@Composable
private fun GifBackground(url: String) {
    // The app-wide loader from CronoRepApp plays the GIF.
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
    DarkLayer()
}

/** The timer text must stay easy to read on each background. */
@Composable
private fun DarkLayer() {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
}
