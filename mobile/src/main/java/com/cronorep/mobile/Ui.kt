package com.cronorep.mobile

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// Colours. The same values as the website (web/index.html).
// The page background stays pure black: it saves battery on OLED screens.

/** The one accent: the main action, the selected choice and the rest time. */
val Green = Color(0xFF4ADE80)

/** Text and icons on [Green]. */
val GreenInk = Color(0xFF06210F)

/** Not an accent. It means "rest is over" and "long rest". */
val Orange = Color(0xFFFB923C)
val Paper = Color(0xFFF4F6F8)
val Dim = Color(0xFF9AA1AB)

/** Cards. */
val Panel = Color(0xFF14181D)

/** Controls on a card. */
val PanelHigh = Color(0xFF232A33)
val Line = Color(0xFF262C35)

// Shapes. One rule: a control is a pill or a circle, a card has 20 dp corners, a picture has 12 dp corners.
val CardShape = RoundedCornerShape(20.dp)
val ThumbShape = RoundedCornerShape(12.dp)

/** Barlow Condensed, for times, titles and button labels. Body text uses the system font. */
val Display = FontFamily(
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)

/**
 * Body text: the system font. The line height follows the text size,
 * so small notes do not get the wide lines of the Material default.
 */
val AppTypography = Typography(bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 1.35.em))

/** Digits with one width, so a running time does not shake. */
const val TABULAR = "tnum"

/** A number in the display font. */
fun digitStyle(size: Int, weight: FontWeight = FontWeight.SemiBold) = TextStyle(
    fontFamily = Display,
    fontWeight = weight,
    fontSize = size.sp,
    fontFeatureSettings = TABULAR,
)

/** A short label in capital letters, for example "REST" or a button. */
fun labelStyle(size: Int, spacing: Float = 1f) = TextStyle(
    fontFamily = Display,
    fontWeight = FontWeight.Bold,
    fontSize = size.sp,
    letterSpacing = spacing.sp,
)

/** The same address is in the Play Console listing. */
const val PRIVACY_POLICY_URL = "https://enautomatico.online/cronorep/privacy"

/** The title of a page with one button at the end, for example "Done". */
@Composable
fun PageHeader(title: String, button: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            color = Paper,
            style = labelStyle(38, spacing = 0f),
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        QuietButton(button, onClick)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        color = Dim,
        style = labelStyle(15, spacing = 1.5f),
        modifier = Modifier.padding(start = 4.dp, top = 14.dp).semantics { heading() },
    )
}

@Composable
fun Card(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(Panel)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** The main action of a page. One for each page. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 56.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Green,
            contentColor = GreenInk,
            disabledContainerColor = PanelHigh,
            disabledContentColor = Dim,
        ),
    ) { Text(text.uppercase(), style = labelStyle(20), maxLines = 1) }
}

/** An action that is not the main one. */
@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    container: Color = PanelHigh,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = Paper,
            disabledContainerColor = container,
            disabledContentColor = Dim,
        ),
    ) { Text(text.uppercase(), style = labelStyle(17), maxLines = 1) }
}

/** A round button with one icon. [description] is for screen readers. */
@Composable
fun RoundIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 48.dp,
    container: Color = PanelHigh,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(size),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = container,
            contentColor = Paper,
            disabledContainerColor = container,
            disabledContentColor = Dim.copy(alpha = 0.4f),
        ),
    ) { Icon(painterResource(icon), contentDescription = description, modifier = Modifier.size(22.dp)) }
}

/** A big number with a small word under it. */
@Composable
fun Metric(value: String, name: String, modifier: Modifier = Modifier, color: Color = Paper, size: Int = 30) {
    Column(modifier) {
        Text(value, color = color, style = digitStyle(size), maxLines = 1)
        Text(name, color = Dim, fontSize = 13.sp, maxLines = 1)
    }
}

/** Work time and rest time as two parts of one bar. Nothing shows when both are 0. */
@Composable
fun WorkRestBar(workMs: Long, restMs: Long, modifier: Modifier = Modifier) {
    SplitBar(listOf(workMs to Paper, restMs to Green), modifier)
}

/** One bar cut in parts. The width of a part follows its number. Parts of 0 do not show. */
@Composable
fun SplitBar(parts: List<Pair<Long, Color>>, modifier: Modifier = Modifier) {
    val shown = parts.filter { it.first > 0L }
    if (shown.isEmpty()) return
    Row(modifier.fillMaxWidth().clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        shown.forEach { (amount, color) ->
            Box(Modifier.weight(amount.toFloat()).height(6.dp).background(color))
        }
    }
}

/** One choice of a group. The selected one is green. */
@Composable
fun ChoicePill(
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
