package com.cronorep.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.cronorep.BackgroundKind
import com.cronorep.Billing
import com.cronorep.GifCatalog
import com.cronorep.Gradients
import com.cronorep.Look
import com.cronorep.LookSettings
import com.cronorep.RestTimer
import com.cronorep.Trial
import com.cronorep.TrialSync
import com.cronorep.formatTime

/** Rest time and the look of the timer. Look changes also go to the watch. */
@Composable
fun SettingsScreen(onDone: () -> Unit, onPlan: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val trialCode = remember { TrialSync.shortCode(context) }
    val look = Look.settings
    // Dim mode forces a black background, so the choices are off.
    val canChooseBackground = !look.saveBattery
    // The GIPHY thumbnails load only when the user asks for them.
    var showGifs by rememberSaveable { mutableStateOf(look.background == BackgroundKind.GIF_FIXED) }

    LaunchedEffect(Unit) { WatchLink.check(context) }

    fun change(newLook: LookSettings) {
        Look.update(context, newLook)
        WatchLink.send(context, newLook)
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),
        contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        fullRow { PageHeader("Settings", "Done", onDone) }

        fullRow { SectionTitle("Rest time") }
        fullRow {
            Card {
                TimeStepper(RestTimer.restSeconds) { RestTimer.changeRest(context, it) }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RestTimer.PRESETS_SECONDS.forEach { seconds ->
                        ChoicePill(
                            text = formatTime(seconds.toLong()),
                            selected = seconds == RestTimer.restSeconds,
                            modifier = Modifier.weight(1f),
                        ) { RestTimer.setRest(context, seconds) }
                    }
                }
            }
        }

        fullRow { SectionTitle("Long rest time") }
        fullRow {
            Card {
                TimeStepper(RestTimer.longRestSeconds) { RestTimer.changeLongRest(context, it) }
                Text(
                    "The Long rest button uses this time. It also marks a new exercise in the stats.",
                    color = Dim,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }

        fullRow {
            QuietButton("Plan a session", onClick = onPlan, modifier = Modifier.fillMaxWidth(), container = Panel)
        }

        fullRow { SectionTitle("Look") }
        fullRow {
            Card(padding = PaddingValues(0.dp)) {
                SwitchRow("Minimalist mode", "No progress ring. Only the time.", look.minimalist) {
                    change(look.copy(minimalist = it))
                }
                HorizontalDivider(color = Line, modifier = Modifier.padding(horizontal = 16.dp))
                SwitchRow("Dim mode", "Darker screen and black background. Saves battery.", look.saveBattery) {
                    change(look.copy(saveBattery = it))
                }
            }
        }

        fullRow { SectionTitle("Background") }
        fullRow {
            Card {
                if (look.saveBattery) {
                    Text(
                        "Dim mode is on. The background is black.",
                        color = Orange,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                Column(
                    modifier = Modifier.alpha(if (canChooseBackground) 1f else 0.35f),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoicePill(
                            text = "Black",
                            selected = look.background == BackgroundKind.BLACK,
                            enabled = canChooseBackground,
                            modifier = Modifier.weight(1f),
                        ) { change(look.copy(background = BackgroundKind.BLACK)) }
                        ChoicePill(
                            text = "Random GIF",
                            selected = look.background == BackgroundKind.GIF_RANDOM,
                            enabled = canChooseBackground,
                            modifier = Modifier.weight(1f),
                        ) { change(look.copy(background = BackgroundKind.GIF_RANDOM)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Gradients.ALL.forEachIndexed { index, gradient ->
                            val selected = look.background == BackgroundKind.GRADIENT && look.gradientId == index
                            // The white ring of the selected colour has a gap, so it shows on each colour.
                            Box(
                                Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(CircleShape)
                                    .border(2.dp, if (selected) Paper else Color.Transparent, CircleShape)
                                    .padding(5.dp)
                                    .clip(CircleShape)
                                    .background(Brush.verticalGradient(listOf(Color(gradient.top), Color(gradient.bottom))))
                                    .semantics { contentDescription = gradient.name }
                                    .selectable(selected = selected, enabled = canChooseBackground, role = Role.RadioButton) {
                                        change(look.copy(background = BackgroundKind.GRADIENT, gradientId = index))
                                    }
                            )
                        }
                    }
                    if (!showGifs) {
                        QuietButton(
                            "Choose a GIF",
                            onClick = { showGifs = true },
                            enabled = canChooseBackground,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        if (showGifs) {
            items(GifCatalog.IDS, key = { it }) { id ->
                val selected = look.background == BackgroundKind.GIF_FIXED && look.gifId == id
                AsyncImage(
                    model = GifCatalog.thumbUrl(id),
                    contentDescription = "GIF ${GifCatalog.IDS.indexOf(id) + 1}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .aspectRatio(1f)
                        .alpha(if (canChooseBackground) 1f else 0.35f)
                        .clip(ThumbShape)
                        .background(Panel)
                        .border(3.dp, if (selected) Paper else Color.Transparent, ThumbShape)
                        .selectable(selected = selected, enabled = canChooseBackground, role = Role.RadioButton) {
                            change(look.copy(background = BackgroundKind.GIF_FIXED, gifId = id))
                        },
                )
            }
        }

        fullRow { SectionTitle("Watch") }
        fullRow {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.ic_watch),
                        contentDescription = null,
                        tint = if (WatchLink.connected) Green else Dim,
                        modifier = Modifier.size(28.dp),
                    )
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(
                            if (WatchLink.connected) "Watch connected" else "No watch found",
                            color = Paper,
                            fontSize = 17.sp,
                        )
                        Text(
                            if (WatchLink.connected) {
                                "It uses the same look."
                            } else {
                                "Your look settings go to the watch when it connects."
                            },
                            color = Dim,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }

        fullRow { SectionTitle(if (Billing.unlocked) "Purchase" else "Free trial") }
        fullRow {
            Card {
                Text(
                    if (Billing.unlocked) {
                        "Unlocked. Thank you!"
                    } else if (Trial.remainingMinutes > 0) {
                        "${Trial.remainingText} left"
                    } else {
                        "Free trial ended"
                    },
                    color = Paper,
                    fontSize = 17.sp,
                )
                if (!Billing.unlocked) {
                    Text(Trial.SERVER_NOTE, color = Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    if (trialCode != null) {
                        Text("Trial code: $trialCode", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }

        fullRow {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Privacy policy",
                    color = Dim,
                    fontSize = 13.sp,
                    textDecoration = TextDecoration.Underline,
                    // At least 48 dp high, so it is easy to tap.
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(role = Role.Button) { uriHandler.openUri(PRIVACY_POLICY_URL) }
                        .padding(start = 4.dp),
                )
                Text("GIFs by GIPHY", color = Dim, fontSize = 13.sp)
            }
        }
    }
}

/** One item that uses the full width of the grid. */
private fun LazyGridScope.fullRow(content: @Composable () -> Unit) {
    item(span = { GridItemSpan(maxLineSpan) }) { content() }
}

/** One choice of a group. The selected one is green. */
@Composable
private fun ChoicePill(
    text: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(if (selected) Green else PanelHigh)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text.uppercase(),
            color = if (selected) GreenInk else Paper,
            style = labelStyle(18, spacing = 0.5f).copy(fontFeatureSettings = TABULAR),
            maxLines = 1,
        )
    }
}

/** A switch with a title and a note. A tap anywhere on the row changes the switch. */
@Composable
private fun SwitchRow(title: String, note: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Paper, fontSize = 17.sp)
            Text(note, color = Dim, fontSize = 13.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = GreenInk,
                checkedTrackColor = Green,
                uncheckedThumbColor = Dim,
                uncheckedTrackColor = PanelHigh,
                uncheckedBorderColor = PanelHigh,
            ),
        )
    }
}

/** A time with a minus button and a plus button. [onChange] gets the step in seconds. */
@Composable
private fun TimeStepper(seconds: Int, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIconButton(
            icon = R.drawable.ic_minus,
            description = "${RestTimer.STEP_SECONDS} seconds less",
            onClick = { onChange(-RestTimer.STEP_SECONDS) },
            enabled = seconds > RestTimer.MIN_REST_SECONDS,
            size = 52.dp,
        )
        Text(formatTime(seconds.toLong()), color = Paper, style = digitStyle(60))
        RoundIconButton(
            icon = R.drawable.ic_plus,
            description = "${RestTimer.STEP_SECONDS} seconds more",
            onClick = { onChange(RestTimer.STEP_SECONDS) },
            enabled = seconds < RestTimer.MAX_REST_SECONDS,
            size = 52.dp,
        )
    }
}
