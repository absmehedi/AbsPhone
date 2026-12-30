package com.example.sipdialer.ui.components

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Subtle, system-driven haptics. Everything goes through [View.performHapticFeedback], which
 * follows the user's system "touch feedback" setting and needs no VIBRATE permission.
 * Newer, richer constants are used where available, with older equivalents as fallback.
 */
enum class Haptic {
    /** Dialpad keys: the lightest tick. */
    Key,
    /** Tabs, chips, list choices: very subtle selection tick. */
    Selection,
    /** Ordinary buttons (mute, hold, refresh, settings rows). */
    Tap,
    /** Call and Answer: a slightly firmer confirmation. */
    Confirm,
    /** End call and Decline: clear but short. */
    Reject,
    ToggleOn,
    ToggleOff,
    LongPress
}

fun View.haptic(kind: Haptic) {
    val constant = when (kind) {
        Haptic.Key -> HapticFeedbackConstants.KEYBOARD_TAP
        Haptic.Selection -> HapticFeedbackConstants.CLOCK_TICK
        Haptic.Tap -> HapticFeedbackConstants.CONTEXT_CLICK
        Haptic.Confirm -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.Reject -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.VIRTUAL_KEY
        Haptic.ToggleOn -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CONTEXT_CLICK
        Haptic.ToggleOff -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CONTEXT_CLICK
        Haptic.LongPress -> HapticFeedbackConstants.LONG_PRESS
    }
    performHapticFeedback(constant)
}

/** Returns a function that plays [Haptic] feedback on the current view. */
@Composable
fun rememberHaptics(): (Haptic) -> Unit {
    val view = LocalView.current
    return remember(view) { { kind: Haptic -> view.haptic(kind) } }
}
