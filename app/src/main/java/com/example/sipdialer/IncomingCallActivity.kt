package com.example.sipdialer

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.sipdialer.data.preferences.AppPreferences
import com.example.sipdialer.sip.CallUiState
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.ui.i18n.LocalAppLanguage
import com.example.sipdialer.ui.screens.IncomingCallScreen
import com.example.sipdialer.ui.theme.AbsPhoneTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * v3.4.2: a small activity only for a ringing call, opened by the full-screen intent of the
 * incoming-call notification. It is declared with showWhenLocked + turnScreenOn in the manifest,
 * so it appears over the lock screen and wakes the display reliably on every Android version
 * and on OEM skins that ignore flags set later at runtime. It lives in its own task, so the
 * main app is never brought up over the lock screen just to ring.
 */
class IncomingCallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        applyLockScreenFlags()
        super.onCreate(savedInstanceState)
        AppPreferences.init(applicationContext)
        com.example.sipdialer.ui.i18n.I18n.init(applicationContext)
        enableEdgeToEdge()

        if (SipManager.state.value.callState != CallUiState.Incoming) {
            finish()
            return
        }

        lifecycleScope.launch {
            SipManager.state.map { it.callState }.distinctUntilChanged().collect { st ->
                when (st) {
                    CallUiState.Incoming -> Unit
                    CallUiState.Idle -> finishAndRemoveTask()
                    else -> {
                        // Answered: continue on the full call screen (shown over the lock screen during a call).
                        startActivity(
                            Intent(this@IncomingCallActivity, MainActivity::class.java)
                                .setAction(MainActivity.ACTION_SHOW_CALL)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        )
                        finishAndRemoveTask()
                    }
                }
            }
        }

        setContent {
            val settings by AppPreferences.settings.collectAsStateWithLifecycle()
            val ui by SipManager.state.collectAsStateWithLifecycle()
            AbsPhoneTheme(mode = settings.themeMode, dynamicColor = settings.dynamicColor, accent = settings.accent) {
                CompositionLocalProvider(LocalAppLanguage provides settings.language) {
                    IncomingCallScreen(ui)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyLockScreenFlags()
    }

    @Suppress("DEPRECATION")
    private fun applyLockScreenFlags() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
        )
    }

    override fun onDestroy() {
        super.onDestroy()
    }

    companion object {
        /** Whether the device is currently locked (the full-screen intent is what shows the call then). */
        fun isLocked(ctx: android.content.Context): Boolean =
            ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
    }
}
