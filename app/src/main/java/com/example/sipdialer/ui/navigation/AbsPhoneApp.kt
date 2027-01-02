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
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.animateDp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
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

/**
 * v3.4.2 "pop" motion: where the finger last touched the screen, as a fraction of its size.
 * New pages and the call screen grow out of this point (the Settings button, the call button)
 * and shrink back into it, like modern iOS / One UI menus.
 */
object TapOrigin {
    var x = 0.5f
    var y = 0.5f
    fun now() = androidx.compose.ui.graphics.TransformOrigin(x, y)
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
    // Where each pushed page grew from, so Back shrinks it into the same spot.
    val origins = remember { mutableStateListOf<androidx.compose.ui.graphics.TransformOrigin>() }
    val snackbar = remember { SnackbarHostState() }
    var pendingMessage by remember { mutableStateOf<String?>(null) }

    val actions = remember {
        AppActions(
            ctx,
            navigate = { r ->
                if (stack.lastOrNull() != r) { origins.add(TapOrigin.now()); stack.add(r) }
            },
            back = {
                if (stack.isNotEmpty()) {
                    stack.removeAt(stack.lastIndex)
                    if (origins.isNotEmpty()) origins.removeAt(origins.lastIndex)
                }
            },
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

    var rootSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize(1, 1)) }
    Box(
        Modifier.fillMaxSize().background(Abs.colors.background)
            .onSizeChanged { rootSize = it }
            // Watches every touch (never consumes it) to remember where a page should pop from.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        val ch = e.changes.firstOrNull() ?: continue
                        if (ch.pressed && !ch.previousPressed) {
                            TapOrigin.x = (ch.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            TapOrigin.y = (ch.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                        }
                    }
                }
            }
    ) {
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
                // Forward: the page pops out of the button that opened it (scale + fade, soft spring,
                // rounded corners that square off). Back: it shrinks back into that button.
                AnimatedContent(
                    targetState = PageState(stack.size, stack.lastOrNull(), origins.lastOrNull() ?: TapOrigin.now()),
                    transitionSpec = {
                        val forward = targetState.depth > initialState.depth
                        (if (forward) {
                            (scaleIn(PopMotion.popSpring(), initialScale = 0.12f, transformOrigin = targetState.origin) +
                                fadeIn(tween(160))) togetherWith
                                (scaleOut(tween(320), targetScale = 0.94f) + fadeOut(tween(260, delayMillis = 60)))
                        } else {
                            (scaleIn(tween(300), initialScale = 0.94f) + fadeIn(tween(220))) togetherWith
                                (scaleOut(PopMotion.closeSpring(), targetScale = 0.12f, transformOrigin = initialState.origin) +
                                    fadeOut(tween(200, delayMillis = 60)))
                        }).apply { targetContentZIndex = if (forward) 1f else -1f }
                    },
                    contentKey = { it.route },
                    label = "routes"
                ) { ps ->
                    val route = ps.route
                    if (route != null) {
                        val corner by transition.animateDp(label = "popCorner") {
                            if (it == androidx.compose.animation.EnterExitState.Visible) 0.dp else 36.dp
                        }
                        Box(
                            Modifier.fillMaxSize()
                                .clip(RoundedCornerShape(corner))
                                .background(Abs.colors.background)
                        ) {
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
        // The call screen pops out of the call button (or the mini bar) and, when the call ends,
        // shrinks back into the same spot. A ringing call grows from the middle of the screen.
        var callOrigin by remember { mutableStateOf(androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.5f)) }
        LaunchedEffect(showCallScreen) {
            if (showCallScreen) callOrigin = if (incoming) androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.45f) else TapOrigin.now()
        }
        val callEnterOrigin = if (incoming) androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.45f) else TapOrigin.now()
        // Minimised: shrinks up into the mini bar. Ended: back into the button it came from.
        val callExitOrigin = if (inCall) androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.03f) else callOrigin
        AnimatedVisibility(
            visible = showCallScreen,
            enter = fadeIn(tween(160)) + scaleIn(PopMotion.popSpring(), initialScale = 0.1f, transformOrigin = callEnterOrigin),
            exit = fadeOut(tween(240, delayMillis = 60)) + scaleOut(PopMotion.closeSpring(), targetScale = 0.1f, transformOrigin = callExitOrigin)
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


/** What the page area shows: stack depth, the top page, and the point it popped from. */
private data class PageState(
    val depth: Int,
    val route: Route?,
    val origin: androidx.compose.ui.graphics.TransformOrigin
)

/** Springs for the pop motion: a quick grow that settles softly, and a slightly faster close. */
object PopMotion {
    fun <T> popSpring() = androidx.compose.animation.core.spring<T>(dampingRatio = 0.82f, stiffness = 340f)
    fun <T> closeSpring() = androidx.compose.animation.core.spring<T>(dampingRatio = 1f, stiffness = 480f)
}
