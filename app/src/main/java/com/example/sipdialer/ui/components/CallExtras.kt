package com.example.sipdialer.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sipdialer.data.contacts.ContactsRepository
import com.example.sipdialer.sip.CallUiState
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.sip.SipUiState
import com.example.sipdialer.ui.theme.Abs
import kotlinx.coroutines.delay

/** One motion language for everything added in v3.1 (same durations as the existing screen transitions). */
object Motion {
    const val ENTER_MS = 280
    const val EXIT_MS = 220
    val easing = FastOutSlowInEasing
    fun <T> enter() = tween<T>(ENTER_MS, easing = easing)
    fun <T> exit() = tween<T>(EXIT_MS, easing = easing)
}

/**
 * Connection signal bars from live call statistics. [bars] null = no data yet: all bars dimmed
 * (neutral), never a fake full signal.
 */
@Composable
fun SignalBars(bars: Int?, onDark: Boolean, modifier: Modifier = Modifier, barWidth: Dp = 4.dp, maxHeight: Dp = 16.dp, onAccent: Boolean = false) {
    // On the green mini bar, green bars would blend in: there the bars are white (yellow / red when
    // weak) on a small dark capsule, so the signal stays readable against the background.
    val active = when (bars) {
        null -> Color.Transparent
        4, 3 -> if (onAccent) Color.White else Color(0xFF7BE0A0)
        2 -> if (onAccent) Color(0xFFFFE08A) else Color(0xFFFFC857)
        else -> if (onAccent) Color(0xFFFFB3AD) else Color(0xFFFF7A70)
    }
    val idle = when {
        onAccent -> Color(0x4DFFFFFF)
        onDark -> Color(0x40FFFFFF)
        else -> Abs.colors.textSecondary.copy(alpha = 0.3f)
    }
    val m = if (onAccent) modifier.clip(RoundedCornerShape(50)).background(Color(0x40000000)).padding(horizontal = 7.dp, vertical = 4.dp) else modifier
    Row(m.height(maxHeight), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 1..4) {
            val on = bars != null && i <= bars
            val color by animateColorAsState(if (on) active else idle, Motion.enter(), label = "bar$i")
            Box(Modifier.width(barWidth).height(maxHeight * (0.25f * i)).clip(RoundedCornerShape(2.dp)).background(color))
        }
    }
}

fun qualityLabel(bars: Int?): String = when (bars) {
    null -> "Measuring…"
    4 -> "Excellent"
    3 -> "Good"
    2 -> "Fair"
    1 -> "Poor"
    else -> "No signal"
}

/** Trailing chevron for a settings row that opens another screen. */
@Composable
fun ChevronTrailing() {
    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Abs.colors.textSecondary)
}

/** Call timer that ticks every second from the SIP engine's own call duration. */
@Composable
fun rememberCallSeconds(state: CallUiState): Int {
    var seconds by remember { mutableIntStateOf(SipManager.currentCallDuration()) }
    LaunchedEffect(state) {
        while (state == CallUiState.Connected || state == CallUiState.OnHold) {
            seconds = SipManager.currentCallDuration()
            delay(500)
        }
    }
    return seconds
}

/**
 * Compact bar shown at the top of the app while a call continues in the background
 * (like Messenger). Tapping it returns to the full call screen.
 */
@Composable
fun MiniCallBar(ui: SipUiState, onClick: () -> Unit) {
    val c = Abs.colors
    val quality by SipManager.callQuality.collectAsState()
    val contacts by ContactsRepository.contacts.collectAsState()
    val name = remember(ui.remoteNumber, ui.remoteParty, contacts, ui.inConference) {
        if (ui.inConference) "Conference" else ContactsRepository.findByNumber(ui.remoteNumber)?.name ?: ui.remoteParty.ifBlank { ui.remoteNumber }
    }
    val seconds = rememberCallSeconds(ui.callState)
    val status = when (ui.callState) {
        CallUiState.Outgoing -> "Calling…"
        CallUiState.Ringing -> "Ringing…"
        CallUiState.OnHold -> "On hold · ${formatDuration(seconds)}"
        else -> formatDuration(seconds)
    }
    val t = rememberInfiniteTransition(label = "mini")
    val pulse by t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "miniPulse")
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .height(44.dp)
            .clip(RoundedCornerShape(50))
            .background(c.call)
            .pressable(pressedScale = 0.98f, onClick = onClick)
            .padding(start = 16.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(8.dp).alpha(pulse).clip(CircleShape).background(Color.White))
        Spacer(Modifier.width(10.dp))
        Text(
            name, color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
        )
        Spacer(Modifier.width(8.dp))
        AnimatedContent(status, transitionSpec = { fadeIn(Motion.enter()) togetherWith fadeOut(Motion.exit()) }, label = "miniStatus") {
            Text(it, color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        SignalBars(quality?.bars, onDark = true, maxHeight = 14.dp, barWidth = 3.dp, onAccent = true)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Return to call", tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

/** Tiny helper so an animated float can drive alpha without importing in every file. */
@Composable
fun animatedAlpha(visible: Boolean): Float =
    animateFloatAsState(if (visible) 1f else 0f, Motion.enter(), label = "alpha").value
