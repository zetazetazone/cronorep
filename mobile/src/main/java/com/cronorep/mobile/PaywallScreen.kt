package com.cronorep.mobile

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cronorep.Billing
import com.cronorep.Trial

/** Shows when the free trial is over and the user starts a rest. [onClose] goes back to the timer. */
@Composable
fun PaywallScreen(onUnlock: () -> Unit, onClose: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    Column(
        Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()
            .padding(start = 24.dp, top = 12.dp, end = 24.dp, bottom = 8.dp),
    ) {
        // On a short screen this part scrolls. The button below it always stays on screen.
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            RoundIconButton(
                icon = R.drawable.ic_x,
                description = "Close",
                onClick = onClose,
                modifier = Modifier.align(Alignment.End),
                container = Panel,
            )
            AppIcon(Modifier.padding(top = 20.dp))
            Text(
                "FREE TRIAL ENDED",
                color = Orange,
                style = labelStyle(17, spacing = 2f),
                modifier = Modifier.padding(top = 28.dp),
            )
            Text(
                "Pay one time.\nUse it forever.",
                color = Paper,
                style = labelStyle(48, spacing = 0f).copy(lineHeight = 48.sp),
                modifier = Modifier.padding(top = 6.dp).semantics { heading() },
            )
            Column(
                modifier = Modifier.padding(top = 28.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Benefit(R.drawable.ic_check, "One payment. No subscription. No ads.")
                Benefit(R.drawable.ic_infinity, "The rest timer with no time limit.")
                Benefit(R.drawable.ic_watch, "Unlocks your phone and your watch.")
            }
        }

        Column(Modifier.padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Billing.message?.let {
                Text(
                    it,
                    color = Orange,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            PrimaryButton(
                listOfNotNull("Unlock", Billing.priceText).joinToString(" "),
                onClick = onUnlock,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                Trial.SERVER_NOTE,
                color = Dim,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 14.dp),
            )
            Text(
                "Privacy policy",
                color = Dim,
                fontSize = 14.sp,
                textDecoration = TextDecoration.Underline,
                // At least 48 dp high, so it is easy to tap.
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clickable(role = Role.Button) { uriHandler.openUri(PRIVACY_POLICY_URL) }
                    .padding(horizontal = 8.dp),
            )
        }
    }
}

/** The launcher icon. A launcher shows the middle two thirds of the two layers: the scale does the same. */
@Composable
private fun AppIcon(modifier: Modifier = Modifier) {
    Box(modifier.size(76.dp).clip(RoundedCornerShape(20.dp))) {
        Image(
            painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            modifier = Modifier.fillMaxSize().scale(1.5f),
        )
        Image(
            painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.fillMaxSize().scale(1.5f),
        )
    }
}

@Composable
private fun Benefit(icon: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), contentDescription = null, tint = Green, modifier = Modifier.size(22.dp))
        Text(text, color = Paper, fontSize = 17.sp, modifier = Modifier.padding(start = 14.dp))
    }
}
