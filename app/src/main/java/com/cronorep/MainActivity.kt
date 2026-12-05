package com.cronorep

import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.PositionIndicatorState
import androidx.wear.compose.material.PositionIndicatorVisibility
import androidx.wear.compose.material.Text
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.ImageDecoderDecoder
import kotlinx.coroutines.delay

internal val Green = Color(0xFF4ADE80)
internal val Orange = Color(0xFFFB923C)
internal val Dim = Color(0xFF9CA3AF)

/** Shown on the paywall. The same address is in the Play Console listing. */
private const val privacyPolicyUrl = "enautomatico.online/cronorep/privacy"

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The screen stays on, so one tap always restarts the timer.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        RestTimer.load(this)
        Workouts.load(this)
        Trial.load(this)
        Billing.init(this)
        // A new install gets the used trial time back from the server. A paid user needs no guard.
        if (!Billing.unlocked) TrialSync.sync(this, "wear") { Trial.merge(this, it) }
        Look.load(this)
        // The phone may have sent a look while this app was not installed or not listening.
        LookSync.fetchLatest(this)
        // Debug only: adb shell am start -n com.cronorep/.MainActivity --ez paywall true
        val previewPaywall = BuildConfig.DEBUG && intent.getBooleanExtra("paywall", false)
        // The first open goes to the settings, so the user sets the rest time before the first tap.
        // The mark is saved when the user closes the settings, not before the user sees them.
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        val firstOpen = !prefs.getBoolean(KEY_SETTINGS_SEEN, false)
        val markSettingsSeen: () -> Unit = { prefs.edit().putBoolean(KEY_SETTINGS_SEEN, true).apply() }

        setContent {
            SideEffect { applyDim(Look.settings.saveBattery) }
            MaterialTheme {
                var showSettings by rememberSaveable { mutableStateOf(firstOpen) }
                var showStats by rememberSaveable { mutableStateOf(false) }
                var showPaywall by rememberSaveable { mutableStateOf(previewPaywall) }
                val startRest: (Boolean) -> Unit = { long ->
                    Trial.flush(this)
                    if (isLocked()) showPaywall = true else restartTimer(long)
                }
                if (showPaywall && !Billing.unlocked) {
                    BackHandler { showPaywall = false }
                    PaywallScreen(onUnlock = { Billing.buy(this) })
                } else if (showStats) {
                    // Opened from the timer screen or from the settings. Back goes to that screen.
                    BackHandler { showStats = false }
                    StatsScreen(onFinish = { finishWorkout() }, onDone = { showStats = false })
                } else if (showSettings) {
                    val onDone = {
                        markSettingsSeen()
                        showSettings = false
                    }
                    BackHandler(onBack = onDone)
                    SettingsScreen(onDone = onDone, onStats = { showStats = true })
                } else {
                    TimerScreen(
                        onTap = { startRest(false) },
                        onLongRest = { startRest(true) },
                        onLongPress = {
                            Trial.flush(this)
                            showSettings = true
                        },
                        onStats = { showStats = true },
                    )
                }
            }
        }
    }

    private companion object {
        const val PREFS = "cronorep"
        const val KEY_SETTINGS_SEEN = "settings_seen"
    }

    /** Test builds never lock, so development is not blocked. */
    private fun isLocked() = !Billing.unlocked && Trial.expired && !BuildConfig.DEBUG

    override fun onResume() {
        super.onResume()
        Billing.refresh()
        // The app can come back after hours with the same activity.
        Workouts.closeIfStale(this)
        if (RestTimer.startedAt != 0L) Trial.startCounting()
    }

    override fun onPause() {
        Trial.stopCounting(this)
        if (!Billing.unlocked) TrialSync.sync(this, "wear") { Trial.merge(this, it) }
        super.onPause()
    }

    override fun onDestroy() {
        if (isFinishing) {
            RestTimerService.stop(this)
            RestTimer.startedAt = 0L
        }
        super.onDestroy()
    }

    private fun restartTimer(long: Boolean) {
        RestTimer.runSeconds = if (long) RestTimer.longRestSeconds else RestTimer.restSeconds
        RestTimer.startedAt = SystemClock.elapsedRealtime()
        RestTimerService.start(this, RestTimer.runSeconds * 1000L)
        Workouts.onRestTap(this, RestTimer.runSeconds * 1000L, long)
        Trial.startCounting()
        Look.onTimerStart()
        // Short tick: the tap worked.
        getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    /** Saves the open workout and goes back to the idle timer. */
    private fun finishWorkout() {
        Workouts.finish(this)
        RestTimerService.stop(this)
        RestTimer.startedAt = 0L
        Trial.stopCounting(this)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimerScreen(
    onTap: () -> Unit,
    onLongRest: () -> Unit,
    onLongPress: () -> Unit,
    onStats: () -> Unit,
) {
    val startedAt = RestTimer.startedAt
    val look = Look.settings
    val workout = Workouts.active
    // LONG and END while a workout is open. STATS when there is a log to show.
    val showButtons = !look.minimalist && (workout != null || Workouts.history.isNotEmpty())
    // The text moves up, so the buttons fit under it on a round screen.
    val textShift = if (showButtons) 34.dp else 0.dp
    // A smaller time when the buttons show, so the text and the buttons never touch.
    val restTimeSize = if (showButtons) 54.sp else 60.sp
    val overTimeSize = if (showButtons) 48.sp else 52.sp
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }

    LaunchedEffect(startedAt, look.saveBattery) {
        while (startedAt != 0L) {
            now = SystemClock.elapsedRealtime()
            // Dim mode: one screen update each second, on the whole second since the tap,
            // so "REST 0:01" never stays on screen after the end vibration.
            delay(if (look.saveBattery) 1000L - (SystemClock.elapsedRealtime() - startedAt) % 1000L else 100L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap,
                onLongClick = onLongPress,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // Behind the idle screen and the running timer.
        when (look.effectiveBackground) {
            BackgroundKind.GRADIENT -> GradientBackground(look.gradient)
            BackgroundKind.GIF_RANDOM, BackgroundKind.GIF_FIXED -> Look.gifUrl?.let { GifBackground(it) }
            BackgroundKind.BLACK -> Unit
        }

        if (startedAt == 0L) {
            Column(
                modifier = Modifier.padding(bottom = textShift),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("TAP TO START", color = Green, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(formatTime(RestTimer.restSeconds.toLong()), color = Color.White, fontSize = 44.sp)
                Spacer(Modifier.height(6.dp))
                Text("Hold to set time", color = Dim, fontSize = 12.sp)
            }
        } else {
            val totalMs = RestTimer.runSeconds * 1000L
            val elapsedMs = (now - startedAt).coerceAtLeast(0L)
            val resting = elapsedMs < totalMs

            if (!look.minimalist) {
                CircularProgressIndicator(
                    progress = if (resting) 1f - elapsedMs.toFloat() / totalMs else 1f,
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                    indicatorColor = if (resting) Green else Orange,
                    trackColor = Color(0xFF1F2937),
                    strokeWidth = 6.dp,
                )
            }

            Column(
                modifier = Modifier.padding(bottom = textShift),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (resting) {
                    val remainingSeconds = (totalMs - elapsedMs + 999) / 1000
                    Text("REST", color = Green, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(formatTime(remainingSeconds), color = Color.White, fontSize = restTimeSize)
                } else {
                    Text("GO", color = Orange, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("+" + formatTime((elapsedMs - totalMs) / 1000), color = Orange, fontSize = overTimeSize)
                }
                if (!look.minimalist) {
                    // During the rest: the set that is done. After the rest end: the next set.
                    val set = workout?.let { "set ${if (resting) it.setNumber else it.setNumber + 1} · " } ?: ""
                    Text(set + "total " + formatTime(elapsedMs / 1000), color = Dim, fontSize = 13.sp)
                }
            }
        }

        if (showButtons) {
            WorkoutButtons(
                workoutOpen = workout != null,
                onLongRest = onLongRest,
                onStats = onStats,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp),
            )
        }
    }
}

@Composable
private fun GifBackground(url: String) {
    val context = LocalContext.current
    val imageLoader = remember {
        ImageLoader.Builder(context)
            .components { add(ImageDecoderDecoder.Factory()) }
            .crossfade(true)
            .build()
    }
    AsyncImage(
        model = url,
        contentDescription = null,
        imageLoader = imageLoader,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
    DarkLayer()
}

@Composable
private fun GradientBackground(gradient: Gradient) {
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(gradient.top), Color(gradient.bottom))))
    )
    DarkLayer()
}

/** The timer text must stay easy to read on each background. */
@Composable
private fun DarkLayer() {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
}

/** 1.0 on the smallest round screen (192 dp). A bigger watch gets bigger controls. */
@Composable
internal fun screenScale(): Float = (LocalConfiguration.current.screenWidthDp / 192f).coerceIn(1f, 1.2f)

/** The bar at the screen edge shows which settings page is open and that more pages follow. */
private class PagerIndicatorState(private val pager: PagerState) : PositionIndicatorState {
    override val positionFraction: Float
        get() = if (pager.pageCount <= 1) {
            0f
        } else {
            ((pager.currentPage + pager.currentPageOffsetFraction) / (pager.pageCount - 1)).coerceIn(0f, 1f)
        }

    override fun sizeFraction(scrollableContainerSizePx: Float) = 1f / pager.pageCount.coerceAtLeast(1)

    override fun visibility(scrollableContainerSizePx: Float) = PositionIndicatorVisibility.Show
}

@Composable
private fun SettingsScreen(onDone: () -> Unit, onStats: () -> Unit) {
    val context = LocalContext.current
    // Page 0: the rest time. Page 1 (swipe up): the long rest time. Page 2: the settings.
    // Page 3, only before the unlock: the privacy note of the trial.
    // Each page fills the screen, so its content is always in the center.
    val pagerState = rememberPagerState(pageCount = { if (Billing.unlocked) 3 else 4 })
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (page) {
                    0 -> RestTimePage(
                        title = "Rest time",
                        seconds = RestTimer.restSeconds,
                        presets = RestTimer.PRESETS_SECONDS,
                        onStep = { RestTimer.changeRest(context, it) },
                        onPreset = { RestTimer.setRest(context, it) },
                        onDone = onDone,
                    )
                    1 -> RestTimePage(
                        title = "Long rest",
                        seconds = RestTimer.longRestSeconds,
                        presets = RestTimer.LONG_PRESETS_SECONDS,
                        onStep = { RestTimer.changeLongRest(context, it) },
                        onPreset = { RestTimer.setLongRest(context, it) },
                        onDone = onDone,
                    )
                    2 -> SettingsPage(onStats)
                    else -> PrivacyPage()
                }
            }
        }
        PositionIndicator(
            state = remember(pagerState) { PagerIndicatorState(pagerState) },
            indicatorHeight = 50.dp,
            indicatorWidth = 4.dp,
            paddingHorizontal = 5.dp,
        )
    }
}

/** One time with - and + at its sides, four preset times under it, then Done. */
@Composable
private fun RestTimePage(
    title: String,
    seconds: Int,
    presets: List<Int>,
    onStep: (Int) -> Unit,
    onPreset: (Int) -> Unit,
    onDone: () -> Unit,
) {
    val scale = screenScale()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Dim, fontSize = (13 * scale).sp)
        Spacer(Modifier.height((2 * scale).dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepButton("-", scale) { onStep(-RestTimer.STEP_SECONDS) }
            // A fixed width: the buttons do not move when the digits change.
            Text(
                formatTime(seconds.toLong()),
                color = Color.White,
                fontSize = (30 * scale).sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.width((80 * scale).dp),
            )
            StepButton("+", scale) { onStep(RestTimer.STEP_SECONDS) }
        }
        Spacer(Modifier.height((6 * scale).dp))
        Row(horizontalArrangement = Arrangement.spacedBy((4 * scale).dp)) {
            presets.forEach { preset ->
                PresetPill(preset, selected = preset == seconds, scale = scale) { onPreset(preset) }
            }
        }
        Spacer(Modifier.height((6 * scale).dp))
        Button(
            onClick = onDone,
            modifier = Modifier.width((90 * scale).dp).height((34 * scale).dp),
            colors = ButtonDefaults.buttonColors(backgroundColor = Green, contentColor = Color.Black),
        ) { Text("Done", fontSize = (14 * scale).sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun StepButton(label: String, scale: Float, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.size((44 * scale).dp),
        colors = ButtonDefaults.secondaryButtonColors(),
    ) { Text(label, fontSize = (24 * scale).sp) }
}

@Composable
private fun PresetPill(seconds: Int, selected: Boolean, scale: Float, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.width((38 * scale).dp).height((32 * scale).dp),
        colors = if (selected) {
            ButtonDefaults.buttonColors(backgroundColor = Green, contentColor = Color.Black)
        } else {
            ButtonDefaults.secondaryButtonColors()
        },
    ) { Text(formatTime(seconds.toLong()), fontSize = (11 * scale).sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

/** The look of the timer, the way to the stats and the trial time that is left. */
@Composable
private fun SettingsPage(onStats: () -> Unit) {
    val context = LocalContext.current
    val look = Look.settings
    val scale = screenScale()
    val gap = (5 * scale).dp
    val halfWidth = (62 * scale).dp
    val fullWidth = halfWidth * 2 + gap
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        Text("Settings", color = Dim, fontSize = (13 * scale).sp)
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            LookButton("Minimal", look.minimalist, halfWidth, scale) {
                Look.update(context, look.copy(minimalist = !look.minimalist))
            }
            LookButton("Dim", look.saveBattery, halfWidth, scale) {
                Look.update(context, look.copy(saveBattery = !look.saveBattery))
            }
        }
        val backgroundName = when (look.background) {
            BackgroundKind.BLACK -> "Black"
            BackgroundKind.GRADIENT -> "Colour"
            BackgroundKind.GIF_RANDOM -> "GIF"
            BackgroundKind.GIF_FIXED -> "My GIF"
        }
        LookButton("Back: $backgroundName", look.background != BackgroundKind.BLACK, fullWidth, scale) {
            Look.update(context, look.withNextBackground())
        }
        Button(
            onClick = onStats,
            modifier = Modifier.width(fullWidth).height((34 * scale).dp),
            colors = ButtonDefaults.buttonColors(backgroundColor = Green, contentColor = Color.Black),
        ) { Text("Stats", fontSize = (14 * scale).sp, fontWeight = FontWeight.Bold) }
        Text(
            if (Billing.unlocked) {
                "Unlocked. Thank you!"
            } else if (Trial.remainingMinutes > 0) {
                "Free trial: ${Trial.remainingText} left"
            } else {
                "Free trial ended"
            },
            color = Dim,
            fontSize = (10 * scale).sp,
            lineHeight = (12 * scale).sp,
        )
    }
}

/** Orange = on. The screen reader says "On" or "Off", because the label has no such word. */
@Composable
private fun LookButton(label: String, active: Boolean, width: Dp, scale: Float, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .width(width)
            .height((32 * scale).dp)
            .semantics { stateDescription = if (active) "On" else "Off" },
        colors = if (active) {
            ButtonDefaults.buttonColors(backgroundColor = Orange, contentColor = Color.Black)
        } else {
            ButtonDefaults.secondaryButtonColors()
        },
    ) { Text(label, fontSize = (12 * scale).sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

/**
 * The trial note and the Trial code. The privacy policy tells users to find the
 * Trial code in the app settings, so this page must stay while the trial sync runs.
 */
@Composable
private fun PrivacyPage() {
    val context = LocalContext.current
    val trialCode = remember { TrialSync.shortCode(context) }
    val scale = screenScale()
    Column(
        modifier = Modifier.padding(horizontal = (26 * scale).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy((4 * scale).dp),
    ) {
        Text("Privacy", color = Dim, fontSize = (13 * scale).sp)
        Text(
            Trial.SERVER_NOTE,
            color = Dim,
            fontSize = (10 * scale).sp,
            lineHeight = (13 * scale).sp,
            textAlign = TextAlign.Center,
        )
        if (trialCode != null) {
            Text("Trial code: $trialCode", color = Color.White, fontSize = (11 * scale).sp)
        }
    }
}

@Composable
private fun PaywallScreen(onUnlock: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Free trial ended", color = Orange, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Pay one time.\nUse it forever.",
            color = Color.White,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = onUnlock,
            modifier = Modifier.width(150.dp).height(44.dp),
            colors = ButtonDefaults.buttonColors(backgroundColor = Green, contentColor = Color.Black),
        ) {
            Text("Unlock " + (Billing.priceText ?: ""), fontWeight = FontWeight.Bold)
        }
        Billing.message?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = Dim, fontSize = 11.sp, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(6.dp))
        Text(Trial.SERVER_NOTE, color = Dim, fontSize = 10.sp, lineHeight = 12.sp, textAlign = TextAlign.Center)
        Text("Privacy: $privacyPolicyUrl", color = Dim, fontSize = 8.sp, textAlign = TextAlign.Center)
    }
}
