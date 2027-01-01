package com.example.sipdialer.ui.navigation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.sipdialer.data.contacts.Contact
import com.example.sipdialer.data.contacts.ContactsRepository
import com.example.sipdialer.data.preferences.AppPreferences
import com.example.sipdialer.sip.CallHistoryItem
import com.example.sipdialer.sip.CallUiState
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.ui.components.FloatingNavBar
import com.example.sipdialer.ui.components.MainTab
import com.example.sipdialer.ui.screens.AccountScreen
import com.example.sipdialer.ui.screens.ActiveCallScreen
import com.example.sipdialer.ui.screens.CallDetailScreen
import com.example.sipdialer.ui.screens.ContactDetailScreen
import com.example.sipdialer.ui.screens.ContactsScreen
import com.example.sipdialer.ui.screens.IncomingCallScreen
import com.example.sipdialer.ui.screens.KeypadScreen
import com.example.sipdialer.ui.screens.RecentsScreen
import com.example.sipdialer.ui.screens.RecordingsScreen
import com.example.sipdialer.ui.screens.SearchScreen
import com.example.sipdialer.ui.screens.SettingsScreen
import com.example.sipdialer.ui.theme.Abs
import com.example.sipdialer.ui.components.MiniCallBar
import com.example.sipdialer.ui.components.Motion
import com.example.sipdialer.ui.screens.BackupScreen
import com.example.sipdialer.ui.screens.CallBlockingScreen
import com.example.sipdialer.ui.screens.DiagnosticsScreen
import com.example.sipdialer.ui.screens.SpeedDialScreen
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.statusBarsPadding

/** Secondary screens pushed above the four main tabs. Every feature is free for everyone. */
sealed interface Route {
    data object Settings : Route
    data object Account : Route
    data object Recordings : Route
    data object BackgroundOperation : Route
    data class ContactDetail(val contact: Contact) : Route
    data class CallDetail(val item: CallHistoryItem) : Route
    data object NewAccount : Route
    data class EditAccount(val id: String) : Route
    data object CallBlocking : Route
    data object SpeedDial : Route
    data object Diagnostics : Route
    data object Backup : Route
    data object PrivacyPolicy : Route
    data object Donate : Route
    // Settings sub-pages (v3.4: Settings is grouped into short pages)
    data object SettingsAppearance : Route
    data object SettingsCalls : Route
    data object SettingsRecording : Route
    data object SettingsAccount : Route
    data object SettingsData : Route
    data object SettingsAbout : Route
    data object DeveloperInfo : Route
    data object CallSetup : Route
}

/** UI state that outlives a single screen: whether the call screen is minimised to the mini bar. */
object AppNav {
    var callMinimized by mutableStateOf(false)
    /** Goes up by one each time the app comes to the foreground (drives the donate reminder). */
    var openTick by mutableStateOf(0)
}

/** Actions shared by every screen, so business logic lives in one place. */
class AppActions(
    private val context: Context,
    val navigate: (Route) -> Unit,
    val back: () -> Unit,
    val showMessage: (String) -> Unit
) {
    fun call(target: String) {
        if (target.isBlank()) return
        SipManager.call(target)
    }

    fun copy(text: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("Phone number", text))
        showMessage("Copied")
    }

    fun paste(): String? {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun addToContacts(number: String) {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            type = ContactsContract.Contacts.CONTENT_TYPE
            putExtra(ContactsContract.Intents.Insert.PHONE, number)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure { showMessage("No contacts app available") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AbsPhoneApp(hasContactsPermission: Boolean, onRequestContactsPermission: () -> Unit) {
    val ctx = LocalContext.current
    val ui by SipManager.state.collectAsStateWithLifecycle()
    val settings by AppPreferences.settings.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(MainTab.Keypad) }
    val stack = remember { mutableStateListOf<Route>() }
    val snackbar = remember { SnackbarHostState() }
    var pendingMessage by remember { mutableStateOf<String?>(null) }

    val actions = remember {
        AppActions(
            ctx,
            navigate = { r ->
                if (stack.lastOrNull() != r) stack.add(r)
            },
            back = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) },
            showMessage = { pendingMessage = it }
        )
    }

    LaunchedEffect(hasContactsPermission) { ContactsRepository.refresh(ctx) }

    LaunchedEffect(ui.message) {
        ui.message?.let { pendingMessage = it; SipManager.consumeMessage() }
    }
    LaunchedEffect(pendingMessage) {
        pendingMessage?.let { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(it); pendingMessage = null }
    }

    val inCall = ui.callState != CallUiState.Idle
    val incoming = ui.callState == CallUiState.Incoming
    // Every new call opens on the full call screen.
    LaunchedEffect(inCall) { if (!inCall) AppNav.callMinimized = false }
    LaunchedEffect(incoming) { if (incoming) AppNav.callMinimized = false }
    val showCallScreen = inCall && (incoming || !AppNav.callMinimized)
    val showMiniBar = inCall && !incoming && AppNav.callMinimized

    // ---------------- one-time incoming-call setup after an update, then the donate reminder
    val versionCode = remember {
        runCatching {
            androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(ctx.packageManager.getPackageInfo(ctx.packageName, 0)).toInt()
        }.getOrDefault(0)
    }
    var showSetup by remember {
        mutableStateOf(
            AppPreferences.callSetupShownVersion() < versionCode &&
                !com.example.sipdialer.ui.screens.IncomingCallSetup.allOk(ctx, AppPreferences.settings.value)
        )
    }
    LaunchedEffect(Unit) { if (!showSetup) AppPreferences.markCallSetupShown(versionCode) }
    fun finishSetup() { showSetup = false; AppPreferences.markCallSetupShown(versionCode) }
    var showDonate by remember { mutableStateOf(false) }
    LaunchedEffect(AppNav.openTick, showSetup, inCall) {
        if (!showSetup && !inCall && !showDonate && com.example.sipdialer.ui.screens.DonateReminder.shouldShow(versionCode)) {
            kotlinx.coroutines.delay(700)
            AppPreferences.markDonateShown(versionCode)
            showDonate = true
        }
    }
    BackHandler(enabled = showSetup) { finishSetup() }

    BackHandler(enabled = stack.isNotEmpty()) { actions.back() }
    BackHandler(enabled = stack.isEmpty() && tab != MainTab.Keypad) { tab = MainTab.Keypad }
    // Back on the call screen keeps the call and returns to the app (mini bar), instead of leaving the app.
    BackHandler(enabled = showCallScreen && !incoming) { AppNav.callMinimized = true }

    Box(Modifier.fillMaxSize().background(Abs.colors.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // ---------------- in-call mini bar (only while a call continues outside the call screen)
            AnimatedVisibility(
                visible = showMiniBar,
                enter = expandVertically(Motion.enter()) + fadeIn(Motion.enter()),
                exit = shrinkVertically(Motion.exit()) + fadeOut(Motion.exit())
            ) {
                MiniCallBar(ui) { AppNav.callMinimized = false }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                // ---------------- main tabs
                // Edge to edge: content runs under the transparent system navigation bar; each list adds
                // the bar's height to its own bottom padding instead.
                Box(Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                            (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 * dir }) togetherWith
                                (fadeOut(tween(160)) + slideOutHorizontally(tween(260)) { -it / 12 * dir })
                        },
                        label = "tabs"
                    ) { t ->
                        when (t) {
                            MainTab.Keypad -> KeypadScreen(ui, settings, actions)
                            MainTab.Recents -> RecentsScreen(ui, actions)
                            MainTab.Contacts -> ContactsScreen(hasContactsPermission, onRequestContactsPermission, settings, actions)
                            MainTab.Search -> SearchScreen(ui, actions, active = t == MainTab.Search)
                        }
                    }
                    val imeVisible = WindowInsets.isImeVisible
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !imeVisible,
                        modifier = Modifier.align(Alignment.BottomCenter),
                        enter = fadeIn() + slideInVertically { it / 2 },
                        exit = fadeOut() + slideOutVertically { it / 2 }
                    ) {
                        FloatingNavBar(selected = tab, onSelect = { tab = it }, modifier = Modifier.navigationBarsPadding())
                    }
                }

                // ---------------- pushed screens
                // Forward slides in from the right; back slides the page out to the right.
                AnimatedContent(
                    targetState = stack.size to stack.lastOrNull(),
                    transitionSpec = {
                        val forward = targetState.first > initialState.first
                        if (forward) {
                            (slideInHorizontally(Motion.pageSpring()) { it / 3 } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(tween(260)) { -it / 10 } + fadeOut(tween(180)))
                        } else {
                            (slideInHorizontally(tween(260)) { -it / 10 } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally(Motion.pageSpring()) { it / 3 } + fadeOut(tween(200)))
                        }
                    },
                    contentKey = { it.second },
                    label = "routes"
                ) { (_, route) ->
                    if (route != null) {
                        Box(Modifier.fillMaxSize().background(Abs.colors.background)) {
                            when (route) {
                                Route.Settings -> SettingsScreen(ui, settings, actions)
                                Route.Account -> AccountScreen(ui, actions)
                                Route.Recordings -> RecordingsScreen(ui, actions)
                                Route.BackgroundOperation -> com.example.sipdialer.ui.screens.BackgroundOperationScreen(settings, actions)
                                is Route.ContactDetail -> ContactDetailScreen(route.contact, ui, settings, actions)
                                is Route.CallDetail -> CallDetailScreen(route.item, ui, actions)
                                Route.NewAccount -> AccountScreen(ui, actions, newAccount = true)
                                is Route.EditAccount -> AccountScreen(ui, actions, editId = route.id)
                                Route.CallBlocking -> CallBlockingScreen(actions)
                                Route.SpeedDial -> SpeedDialScreen(settings, actions)
                                Route.Diagnostics -> DiagnosticsScreen(ui, actions)
                                Route.Backup -> BackupScreen(actions)
                                Route.PrivacyPolicy -> com.example.sipdialer.ui.screens.PrivacyPolicyScreen(actions)
                                Route.Donate -> com.example.sipdialer.ui.screens.DonateScreen(actions)
                                Route.SettingsAppearance -> com.example.sipdialer.ui.screens.AppearanceSettingsPage(settings, actions)
                                Route.SettingsCalls -> com.example.sipdialer.ui.screens.CallSettingsPage(settings, actions)
                                Route.SettingsRecording -> com.example.sipdialer.ui.screens.RecordingSettingsPage(ui, settings, actions)
                                Route.SettingsAccount -> com.example.sipdialer.ui.screens.AccountSettingsPage(ui, settings, actions)
                                Route.SettingsData -> com.example.sipdialer.ui.screens.DataSettingsPage(ui, actions)
                                Route.SettingsAbout -> com.example.sipdialer.ui.screens.AboutSettingsPage(actions)
                                Route.DeveloperInfo -> com.example.sipdialer.ui.screens.DeveloperInfoPage(actions)
                                Route.CallSetup -> com.example.sipdialer.ui.screens.IncomingCallSetupScreen(settings, actions)
                            }
                        }
                    }
                }
            }
        }

        // ---------------- incoming-call setup (first open after an update)
        AnimatedVisibility(
            visible = showSetup && !showCallScreen,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(200)) + slideOutVertically(tween(260)) { it / 8 }
        ) {
            com.example.sipdialer.ui.screens.IncomingCallSetupScreen(settings, null, onDone = { finishSetup() })
        }
        if (showDonate && !showCallScreen) {
            com.example.sipdialer.ui.screens.DonateReminderDialog(
                onDonate = { showDonate = false; actions.navigate(Route.Donate) },
                onLater = { showDonate = false }
            )
        }

        // ---------------- call screens
        AnimatedVisibility(
            visible = showCallScreen,
            enter = fadeIn(tween(220)) + scaleIn(tween(300), initialScale = 0.96f),
            exit = fadeOut(tween(220)) + slideOutVertically(tween(260)) { it / 6 }
        ) {
            if (ui.callState == CallUiState.Incoming) IncomingCallScreen(ui)
            else ActiveCallScreen(
                ui, settings,
                onMinimize = { AppNav.callMinimized = true }
            )
        }

        SnackbarHost(
            snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = 86.dp)
        ) { data ->
            Snackbar(
                shape = RoundedCornerShape(50),
                containerColor = if (Abs.colors.isDark) Abs.colors.surfaceHigh else androidx.compose.ui.graphics.Color(0xFF2A2B30),
                contentColor = androidx.compose.ui.graphics.Color.White,
                modifier = Modifier.padding(horizontal = 24.dp)
            ) { Text(data.visuals.message) }
        }
    }
}
