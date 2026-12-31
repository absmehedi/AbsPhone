package com.example.sipdialer.ui.components

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sipdialer.ui.theme.Abs

private val KEYS = listOf(
    '1' to "", '2' to "ABC", '3' to "DEF",
    '4' to "GHI", '5' to "JKL", '6' to "MNO",
    '7' to "PQRS", '8' to "TUV", '9' to "WXYZ",
    '*' to "", '0' to "+", '#' to ""
)

private fun toneFor(c: Char): Int = when (c) {
    '0' -> ToneGenerator.TONE_DTMF_0; '1' -> ToneGenerator.TONE_DTMF_1; '2' -> ToneGenerator.TONE_DTMF_2
    '3' -> ToneGenerator.TONE_DTMF_3; '4' -> ToneGenerator.TONE_DTMF_4; '5' -> ToneGenerator.TONE_DTMF_5
    '6' -> ToneGenerator.TONE_DTMF_6; '7' -> ToneGenerator.TONE_DTMF_7; '8' -> ToneGenerator.TONE_DTMF_8
    '9' -> ToneGenerator.TONE_DTMF_9; '*' -> ToneGenerator.TONE_DTMF_S; else -> ToneGenerator.TONE_DTMF_P
}

/** Local key-click feedback: DTMF tone (if enabled) and a light haptic tick. */
class KeyFeedback(private val tones: Boolean) {
    private val gen: ToneGenerator? = if (tones) runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 70) }.getOrNull() else null
    fun play(c: Char) { gen?.startTone(toneFor(c), 120) }
    fun release() { gen?.release() }
}

@Composable
fun rememberKeyFeedback(tones: Boolean): KeyFeedback {
    val fb = remember(tones) { KeyFeedback(tones) }
    DisposableEffect(fb) { onDispose { fb.release() } }
    return fb
}

/**
 * The 3 x 4 One UI style keypad. Keys stretch to the available width and height so the layout
 * adapts to small and large phones without hard-coded screen sizes.
 */
@Composable
fun Dialpad(
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    tones: Boolean = true,
    haptics: Boolean = true,
    maxKeyHeight: Dp = 78.dp,
    onLongPressZero: (() -> Unit)? = null,
    /** Long press on another key; return true when handled (otherwise the digit is typed). */
    onLongPressDigit: ((Char) -> Boolean)? = null,
    onKey: (Char) -> Unit
) {
    val fb = rememberKeyFeedback(tones)
    val haptic = rememberHaptics()
    Column(modifier, verticalArrangement = Arrangement.Center) {
        KEYS.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().weight(1f).heightIn(max = maxKeyHeight)) {
                row.forEach { (digit, letters) ->
                    DialKey(
                        digit = digit, letters = letters, dark = dark,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onLongClick = if (digit == '0' && onLongPressZero != null) {
                            {
                                if (haptics) haptic(Haptic.LongPress)
                                onLongPressZero()
                            }
                        } else if (onLongPressDigit != null && digit in '2'..'9') {
                            {
                                if (haptics) haptic(Haptic.LongPress)
                                if (!onLongPressDigit(digit)) { fb.play(digit); onKey(digit) }
                            }
                        } else null
                    ) {
                        if (haptics) haptic(Haptic.Key)
                        fb.play(digit)
                        onKey(digit)
                    }
                }
            }
        }
    }
}

@Composable
private fun DialKey(
    digit: Char,
    letters: String,
    dark: Boolean,
    modifier: Modifier,
    onLongClick: (() -> Unit)?,
    onClick: () -> Unit
) {
    val c = Abs.colors
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val bg by animateColorAsState(
        if (pressed) (if (dark) Color(0x22FFFFFF) else c.keyPressed) else Color.Transparent, label = "key"
    )
    val textColor = if (dark) Color.White else c.textPrimary
    val sub = if (dark) Color(0xB3FFFFFF) else c.textSecondary
    Box(modifier.padding(horizontal = 10.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(bg)
                .pressable(pressedScale = 0.92f, onLongClick = onLongClick, interactionSource = source, haptic = null, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    digit.toString(),
                    color = textColor,
                    fontSize = if (digit == '*' || digit == '#') 30.sp else 32.sp,
                    fontWeight = FontWeight.Normal
                )
                Text(
                    letters.ifEmpty { " " }, color = sub, fontSize = 11.sp,
                    fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp
                )
            }
        }
    }
}
