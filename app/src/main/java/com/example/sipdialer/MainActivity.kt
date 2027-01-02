package com.example.sipdialer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.example.sipdialer.balance.BalanceManager
import com.example.sipdialer.data.preferences.AppPreferences
import com.example.sipdialer.sip.CallUiState
import com.example.sipdialer.sip.SipCallService
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.ui.navigation.AbsPhoneApp
import com.example.sipdialer.ui.screens.PermissionGateScreen
import com.example.sipdialer.ui.theme.AbsPhoneTheme
import com.example.sipdialer.ui.screens.ForceUpdateScreen
import com.example.sipdialer.ui.screens.OptionalUpdateDialog
import com.example.sipdialer.update.UpdateChecker
import com.example.sipdialer.update.UpdateState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Lets screens ask for a runtime permission without holding a reference to the activity. */
object PermissionBridge {
    var requestBluetooth: (() -> Unit)? = null
    var bluetoothGranted by mutableStateOf(true)
}

class MainActivity : ComponentActivity() {

    private var audioGranted by mutableStateOf(false)
    private var contactsGranted by mutableStateOf(false)
    private var micPermanentlyDenied by mutableStateOf(false)
    private var sipStarted = false
    private var pendingAnswer = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            AppPreferences.markPermissionsAsked(result.keys)
            refreshPermissionState()
            if (result[BT_CONNECT] == true) SipManager.onBluetoothPermissionGranted()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        AppPreferences.init(applicationContext)
        com.example.sipdialer.ui.i18n.I18n.init(applicationContext)
        com.example.sipdialer.data.blocking.CallBlocker.init(applicationContext)
        // Shows the last known balance instantly; a fresh one is fetched in the background.
        BalanceManager.init(applicationContext)
        // Fully transparent navigation bar (gesture pill and 3-button), so the app draws full screen.
        enableEdgeToEdge(
            navigationBarStyle = androidx.activity.SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        )
        if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        PermissionBridge.requestBluetooth = { requestBluetooth() }

        refreshPermissionState()
        // Users who already granted the microphone (updating from v2.1) are asked once for Bluetooth,
        // which call audio on headsets needs on Android 12+.
        if (audioGranted && needsBluetoothPermission() && !AppPreferences.wasPermissionAsked(BT_CONNECT)) {
            permissionLauncher.launch(arrayOf(BT_CONNECT))
        }
        handleCallIntent(intent)
        observeCallStateForLockScreen()

        UpdateChecker.check(this)

        setContent {
            val settings by AppPreferences.settings.collectAsStateWithLifecycle()
            val update by UpdateChecker.state.collectAsStateWithLifecycle()
            val sip by SipManager.state.collectAsStateWithLifecycle()
            AbsPhoneTheme(
                mode = settings.themeMode, dynamicColor = settings.dynamicColor,
                accent = settings.accent
            ) {
              // Changing the language in Settings redraws every screen in the new language.
              androidx.compose.runtime.CompositionLocalProvider(com.example.sipdialer.ui.i18n.LocalAppLanguage provides settings.language) {
                val u = update
                // A forced update blocks the app, but never interrupts a call in progress.
                if (u is UpdateState.Forced && sip.callState == CallUiState.Idle) {
                    ForceUpdateScreen(u.info)
                } else if (audioGranted) {
                    if (u is UpdateState.Optional && sip.callState == CallUiState.Idle) OptionalUpdateDialog(u.info)
                    AbsPhoneApp(
                        hasContactsPermission = contactsGranted,
                        onRequestContactsPermission = { requestContacts() }
                    )
                } else {
                    PermissionGateScreen(
                        permanentlyDenied = micPermanentlyDenied,
                        onRequest = { requestFirstLaunchPermissions() },
                        onOpenSettings = { openAppSettings() }
                    )
                }
              }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        SipManager.state.value.callState.let { st ->
            if (st != CallUiState.Idle) setLockScreenFlags(showWhenLocked = true, turnScreenOn = st == CallUiState.Incoming)
        }
        handleCallIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        // One "use" of the app each time it comes to the foreground (for the donate reminder).
        AppPreferences.countAppOpen()
        com.example.sipdialer.ui.navigation.AppNav.openTick++
        if (sipStarted) SipManager.onAppForeground()
    }

    override fun onStop() {
        super.onStop()
        if (sipStarted && !isChangingConfigurations) SipManager.onAppBackground()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionState()
        BalanceManager.refreshIfStale()
        UpdateChecker.check(this)
    }

    override fun onDestroy() {
        if (PermissionBridge.requestBluetooth != null && isFinishing) PermissionBridge.requestBluetooth = null
        super.onDestroy()
    }

    /** "Answer" from the incoming-call notification opens the activity with this action. */
    private var pendingWidgetCall: String? = null

    private fun handleCallIntent(i: Intent?) {
        when (i?.action) {
            ACTION_ANSWER -> {
                i.action = null
                com.example.sipdialer.ui.navigation.AppNav.callMinimized = false
                if (SipManager.isStarted) SipManager.acceptCall() else pendingAnswer = true
            }
            ACTION_SHOW_CALL -> {
                i.action = null
                com.example.sipdialer.ui.navigation.AppNav.callMinimized = false
            }
            ACTION_WIDGET_CALL -> {
                val number = i.data?.schemeSpecificPart.orEmpty()
                i.action = null
                if (number.isNotBlank()) {
                    if (SipManager.isStarted) SipManager.call(number) else pendingWidgetCall = number
                }
            }
        }
    }

    /**
     * The call screen may appear over the lock screen, and an incoming call may turn the screen on,
     * only while a call is ringing or active. With no call the app behaves like any other app.
     */
    private fun observeCallStateForLockScreen() {
        // Applied at once too, so a call screen opened from the lock screen is never hidden behind it.
        SipManager.state.value.callState.let { st ->
            setLockScreenFlags(showWhenLocked = st != CallUiState.Idle, turnScreenOn = st == CallUiState.Incoming)
        }
        lifecycleScope.launch {
            SipManager.state.map { it.callState }.distinctUntilChanged().collect { st ->
                val inCall = st != CallUiState.Idle
                val ringing = st == CallUiState.Incoming
                setLockScreenFlags(showWhenLocked = inCall, turnScreenOn = ringing)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun setLockScreenFlags(showWhenLocked: Boolean, turnScreenOn: Boolean) {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(showWhenLocked)
            setTurnScreenOn(turnScreenOn)
        } else {
            val flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            if (showWhenLocked) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            if (turnScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
            else if (!showWhenLocked) window.clearFlags(flags)
        }
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun needsBluetoothPermission() = Build.VERSION.SDK_INT >= 31 && !granted(BT_CONNECT)

    private fun refreshPermissionState() {
        audioGranted = granted(Manifest.permission.RECORD_AUDIO)
        contactsGranted = granted(Manifest.permission.READ_CONTACTS)
        PermissionBridge.bluetoothGranted = !needsBluetoothPermission()
        micPermanentlyDenied = !audioGranted && AppPreferences.wasPermissionAsked(Manifest.permission.RECORD_AUDIO) &&
            !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
        if (audioGranted && !sipStarted) {
            sipStarted = true
            // The SIP core is created only after the microphone permission is granted.
            SipManager.init(applicationContext)
            SipManager.onAppForeground()
            if (pendingAnswer) { pendingAnswer = false; SipManager.acceptCall() }
            pendingWidgetCall?.let { pendingWidgetCall = null; SipManager.call(it) }
        }
    }

    /**
     * First launch, after the welcome screen explains why: the microphone (required) plus the
     * optional contacts, notifications and Bluetooth permissions, in one system sequence.
     * Background operation and full-screen access are not asked here; they live in Settings.
     */
    private fun requestFirstLaunchPermissions() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (!granted(Manifest.permission.READ_CONTACTS)) perms += Manifest.permission.READ_CONTACTS
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) perms += Manifest.permission.POST_NOTIFICATIONS
        if (needsBluetoothPermission()) perms += BT_CONNECT
        permissionLauncher.launch(perms.toTypedArray())
    }

    private fun requestContacts() = requestOrOpenSettings(Manifest.permission.READ_CONTACTS)

    private fun requestBluetooth() {
        if (!needsBluetoothPermission()) return
        requestOrOpenSettings(BT_CONNECT)
    }

    /** Asks again only when Android still allows it; otherwise opens the app's settings page. */
    private fun requestOrOpenSettings(permission: String) {
        if (AppPreferences.wasPermissionAsked(permission) && !shouldShowRequestPermissionRationale(permission)) {
            openAppSettings()
        } else {
            permissionLauncher.launch(arrayOf(permission))
        }
    }

    private fun openAppSettings() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            )
        }
    }

    companion object {
        const val ACTION_ANSWER = "com.example.sipdialer.ANSWER"
        const val ACTION_SHOW_CALL = "com.example.sipdialer.SHOW_CALL"
        const val ACTION_WIDGET_CALL = "com.example.sipdialer.WIDGET_CALL"
        private const val BT_CONNECT = "android.permission.BLUETOOTH_CONNECT"
    }
}
