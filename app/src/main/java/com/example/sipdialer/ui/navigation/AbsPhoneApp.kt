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
import androidx.compose.material3.Text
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
import com.example.sipdialer.premium.PremiumManager
import com.example.sipdialer.ui.components.MiniCallBar
import com.example.sipdialer.ui.components.Motion
import com.example.sipdialer.ui.screens.BackupScreen
import com.example.sipdialer.ui.screens.CallBlockingScreen
import com.example.sipdialer.ui.screens.DiagnosticsScreen
import com.example.sipdialer.ui.screens.PremiumScreen
import com.example.sipdialer.ui.screens.SpeedDialScreen
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.statusBarsPadding

/** Secondary screens pushed above the four main tabs. [premium] screens open the Premium screen for free users. */
sealed interface Route {
    val premium: Boolean get() = false
    data object Settings : Route
    data object Account : Route
    data object Recordings : Route { override val premium get() = true }
    data object BackgroundOperation : Route
    data class ContactDetail(val contact: Contact) : Route
    data class CallDetail(val item: CallHistoryItem) : Route
    data object Premium : Route
    data object NewAccount : Route { override val premium get() = true }
    data class EditAccount(val id: String) : Route { override val premium get() = true }
    data object CallBlocking : Route { override val premium get() = true }
    data object SpeedDial : Route { override val premium get() = true }
    data object Diagnostics : Route { override val premium get() = true }
    data object Backup : Route { override val premium get() = true }
}

/** UI state that outlives a single screen: whether the call screen is minimised to the mini bar. */
object AppNav {
    var callMinimized by mutableStateOf(false)
    /** Set by the activity (widget / notification) to open the Premium screen. */
    var openPremium by mutableStateOf(false)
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

    /** Runs [block] for Premium users; free users are shown the Premium screen instead. */
    fun premium(block: () -> Unit) {
        if (PremiumManager.isPremium) block() else navigate(Route.Premium)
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
    val premium by PremiumManager.state.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(MainTab.Keypad) }
    val stack = remember { mutableStateListOf<Route>() }
    val snackbar = remember { SnackbarHostState() }
    var pendingMessage by remember { mutableStateOf<String?>(null) }

    val actions = remember {
        AppActions(
            ctx,
            navigate = { r ->
                // Premium screens are never shown working before unlock.
                val target = if (r.premium && !PremiumManager.isPremium) Route.Premium else r
                if (stack.lastOrNull() != target) stack.add(target)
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
    LaunchedEffect(AppNav.openPremium) {
        if (AppNav.openPremium) { AppNav.openPremium = false; actions.navigate(Route.Premium) }
    }
    val showCallScreen = inCall && (incoming || !AppNav.callMinimized)
    val showMiniBar = inCall && !incoming && AppNav.callMinimized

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
                Box(Modifier.fillMaxSize().navigationBarsPadding()) {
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
                        FloatingNavBar(selected = tab, onSelect = { tab = it })
                    }
                }

                // ---------------- pushed screens
                AnimatedContent(
                    targetState = stack.lastOrNull(),
                    transitionSpec = {
                        if (targetState != null && (initialState == null || stack.size > 0)) {
                            (slideInHorizontally(tween(280)) { it / 3 } + fadeIn(tween(200))) togetherWith
                                (fadeOut(tween(160)))
                        } else {
                            fadeIn(tween(160)) togetherWith (slideOutHorizontally(tween(260)) { it / 3 } + fadeOut(tween(200)))
                        }
                    },
                    label = "routes"
                ) { route ->
                    if (route != null) {
                        Box(Modifier.fillMaxSize().background(Abs.colors.background).navigationBarsPadding()) {
                            // Defence in depth: a Premium screen never renders for a free user.
                            if (route.premium && !premium.isPremium) PremiumScreen(actions)
                            else when (route) {
                                Route.Settings -> SettingsScreen(ui, settings, actions)
                                Route.Account -> AccountScreen(ui, actions)
                                Route.Recordings -> RecordingsScreen(ui, actions)
                                Route.BackgroundOperation -> com.example.sipdialer.ui.screens.BackgroundOperationScreen(settings, actions)
                                is Route.ContactDetail -> ContactDetailScreen(route.contact, ui, settings, actions)
                                is Route.CallDetail -> CallDetailScreen(route.item, ui, actions)
                                Route.Premium -> PremiumScreen(actions)
                                Route.NewAccount -> AccountScreen(ui, actions, newAccount = true)
                                is Route.EditAccount -> AccountScreen(ui, actions, editId = route.id)
                                Route.CallBlocking -> CallBlockingScreen(actions)
                                Route.SpeedDial -> SpeedDialScreen(settings, actions)
                                Route.Diagnostics -> DiagnosticsScreen(ui, actions)
                                Route.Backup -> BackupScreen(actions)
                            }
                        }
                    }
                }
            }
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
                onMinimize = { AppNav.callMinimized = true },
                onPremium = { AppNav.callMinimized = true; actions.navigate(Route.Premium) }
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
