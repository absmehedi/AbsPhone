package com.example.sipdialer.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.sipdialer.data.preferences.AppPreferences
import com.example.sipdialer.data.preferences.AppSettings
import com.example.sipdialer.data.preferences.DtmfMethod
import com.example.sipdialer.data.preferences.ThemeMode
import com.example.sipdialer.sip.RegistrationUiState
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.sip.SipUiState
import com.example.sipdialer.ui.components.Haptic
import com.example.sipdialer.ui.components.rememberHaptics
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.InsetDivider
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.components.SectionLabel
import com.example.sipdialer.ui.components.SettingsRow
import com.example.sipdialer.ui.components.SwitchRow
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.navigation.Route
import com.example.sipdialer.ui.theme.Abs
import com.example.sipdialer.data.preferences.AccentOption
import com.example.sipdialer.data.preferences.AppIconOption
import com.example.sipdialer.ui.components.ChevronTrailing
import com.example.sipdialer.data.preferences.AppLanguage
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Favorite
import android.media.RingtoneManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.rounded.AppShortcut
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.SwitchAccount

@Composable
fun <T> ChoiceDialog(title: String, options: List<T>, selected: T, label: (T) -> String, detail: (T) -> String? = { null }, onPick: (T) -> Unit, onDismiss: () -> Unit) {
    val haptics = rememberHaptics()
    val c = Abs.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { o ->
                    Row(
                        Modifier.fillMaxWidth().clickable { haptics(Haptic.Selection); onPick(o); onDismiss() }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (o == selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                            tint = if (o == selected) c.accent else c.textSecondary, modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text(label(o), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                            detail(o)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = c.surface, shape = RoundedCornerShape(28.dp)
    )
}

@Composable
fun SettingsScreen(ui: SipUiState, settings: AppSettings, actions: AppActions) {
    val ctx = LocalContext.current
    val c = Abs.colors
    var themeDialog by remember { mutableStateOf(false) }
    var dtmfDialog by remember { mutableStateOf(false) }
    var infoDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var accentDialog by remember { mutableStateOf(false) }
    var iconDialog by remember { mutableStateOf(false) }
    var exportDialog by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var languageDialog by remember { mutableStateOf(false) }
    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri: Uri? = res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            val title = uri?.let { runCatching { RingtoneManager.getRingtone(ctx, it)?.getTitle(ctx) }.getOrNull() }
            AppPreferences.setRingtone(uri?.toString(), title)
            SipManager.applyAudioSettings()
        }
    }
    fun openUrl(url: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { actions.showMessage("No browser available") }
    }
    val storage = remember(ui.recordings) { ui.recordings.sumOf { it.sizeBytes } }
    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    fun openAppSettings() {
        runCatching {
            ctx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 40.dp)) {
        item { TopActions(start = { IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { actions.back() } }, end = {}) }
        item { LargeTitle("Settings") }

        // ---------------- DONATE
        item {
            Spacer(Modifier.height(6.dp))
            GroupCard {
                SettingsRow("Donate", "Support Abs Phone · PayPal or Bangladesh", Icons.Rounded.Favorite,
                    iconTint = c.end, showChevron = true, onClick = { actions.navigate(Route.Donate) })
            }
        }

        // ---------------- GENERAL
        item { SectionLabel("General") }
        item {
            GroupCard {
                SettingsRow("Appearance", settings.themeMode.label, Icons.Rounded.Contrast, showChevron = true, onClick = { themeDialog = true })
                InsetDivider(70.dp)
                if (Build.VERSION.SDK_INT >= 31) {
                    SwitchRow("Dynamic colours", "Tint accents with your wallpaper colours", settings.dynamicColor, Icons.Rounded.Palette) {
                        AppPreferences.setDynamicColor(it)
                    }
                    InsetDivider(70.dp)
                }
                SettingsRow("Theme colour", settings.accent.label, Icons.Rounded.ColorLens, showChevron = true,
                    onClick = { accentDialog = true })
                InsetDivider(70.dp)
                SettingsRow("App icon", settings.appIcon.label, Icons.Rounded.AppShortcut, showChevron = true,
                    onClick = { iconDialog = true })
                InsetDivider(70.dp)
                SettingsRow("Language", settings.language.label, Icons.Rounded.Language, showChevron = true,
                    onClick = { languageDialog = true })
                InsetDivider(70.dp)
                SwitchRow("Show balance", "amarip.net balance on the keypad (optional)", settings.balanceEnabled, Icons.Rounded.AccountBalanceWallet) {
                    AppPreferences.setBalanceEnabled(it)
                    if (it) com.example.sipdialer.balance.BalanceManager.refreshNow()
                }
            }
        }

        // ---------------- CALL SETTINGS
        item { SectionLabel("Call settings") }
        item {
            GroupCard {
                SettingsRow("Call recording", "Manual · tap REC during a call", Icons.Rounded.FiberManualRecord,
                    onClick = { actions.navigate(Route.Recordings) }, trailing = { ChevronTrailing() })
                InsetDivider(70.dp)
                SwitchRow("Recording notice", "Remind me to tell the other person before recording", !settings.recNoticeShown, Icons.Rounded.Policy) {
                    AppPreferences.setRecNoticeEnabled(it)
                }
                InsetDivider(70.dp)
                SettingsRow("Ringtone", settings.ringtoneName ?: "Phone ringtone", Icons.Rounded.MusicNote,
                    onClick = {
                        run {
                            val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Abs Phone ringtone")
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, settings.ringtoneUri?.let { Uri.parse(it) })
                            runCatching { ringtonePicker.launch(i) }.onFailure { actions.showMessage("No ringtone picker available") }
                        }
                    }, trailing = { ChevronTrailing() })
                InsetDivider(70.dp)
                SettingsRow("Call blocking", "Blocked numbers and spam filter", Icons.Rounded.Block,
                    onClick = { actions.navigate(Route.CallBlocking) }, trailing = { ChevronTrailing() })
                InsetDivider(70.dp)
                SettingsRow("Speed dial", "Keys 2–9 and home-screen widget", Icons.Rounded.Speed,
                    onClick = { actions.navigate(Route.SpeedDial) }, trailing = { ChevronTrailing() })
                InsetDivider(70.dp)
                SwitchRow("Echo cancellation", "Reduces echo on speaker calls", settings.echoCancellation, Icons.Rounded.GraphicEq) {
                    AppPreferences.setEchoCancellation(it); SipManager.applyAudioSettings()
                }
                InsetDivider(70.dp)
                SettingsRow("DTMF method", settings.dtmfMethod.label, Icons.Rounded.Dialpad, showChevron = true, onClick = { dtmfDialog = true })
                InsetDivider(70.dp)
                SwitchRow("Keypad tones", "Play a tone when you press keys", settings.keypadTones, Icons.Rounded.VolumeUp) { AppPreferences.setKeypadTones(it) }
                InsetDivider(70.dp)
                SwitchRow("Keypad vibration", "Light haptic feedback on key press", settings.keypadHaptics, Icons.Rounded.Vibration) { AppPreferences.setKeypadHaptics(it) }
            }
        }

        // ---------------- SIP ACCOUNT
        item { SectionLabel("SIP account") }
        item {
            GroupCard {
                SettingsRow(
                    "Account configuration",
                    if (ui.accountUser.isNotBlank()) "${ui.accountUser}@${ui.accountDomain}" else "Not set up",
                    Icons.Rounded.AccountCircle, showChevron = true, onClick = { actions.navigate(Route.Account) }
                )
                InsetDivider(70.dp)
                // Other saved accounts: tap to switch, pencil to edit.
                ui.accounts.filter { !it.active }.forEach { a ->
                    SettingsRow(a.label, "Tap to use this account", Icons.Rounded.SwitchAccount,
                        onClick = { SipManager.switchAccount(a.id) },
                        trailing = {
                            IconAction(Icons.Rounded.Edit, "Edit account", tint = c.textSecondary) { actions.navigate(Route.EditAccount(a.id)) }
                        })
                    InsetDivider(70.dp)
                }
                SettingsRow("Add SIP account", "Use more than one account", Icons.Rounded.PersonAdd,
                    onClick = { if (ui.accounts.isEmpty()) actions.navigate(Route.Account) else actions.navigate(Route.NewAccount) },
                    trailing = { ChevronTrailing() })
                InsetDivider(70.dp)
                SettingsRow(
                    "Registration status",
                    ui.registration.label + if (ui.registrationMessage.isNotBlank()) " · ${ui.registrationMessage}" else "",
                    Icons.Rounded.SignalCellularAlt,
                    iconTint = when (ui.registration) {
                        RegistrationUiState.Registered -> c.call
                        RegistrationUiState.Failed -> c.end
                        RegistrationUiState.Registering -> c.warning
                        else -> c.textSecondary
                    }
                )
                InsetDivider(70.dp)
                SettingsRow("Reconnect", "Register with the server again", Icons.Rounded.Refresh, onClick = { SipManager.reconnect() })
                InsetDivider(70.dp)
                SettingsRow("Advanced diagnostics", "Registration, network quality, SIP errors", Icons.Rounded.NetworkCheck,
                    onClick = { actions.navigate(Route.Diagnostics) }, trailing = { ChevronTrailing() })
            }
        }

        // ---------------- BACKGROUND OPERATION
        item { SectionLabel("Background operation") }
        item {
            GroupCard {
                SettingsRow(
                    "Background operation",
                    if (settings.backgroundOperation) "On · stays connected for incoming calls" else "Off · connected only while the app is open",
                    Icons.Rounded.SettingsBackupRestore, showChevron = true,
                    onClick = { actions.navigate(Route.BackgroundOperation) }
                )
            }
        }

        // ---------------- RECORDINGS
        item { SectionLabel("Recordings") }
        item {
            GroupCard {
                SettingsRow("Manage recordings", "${ui.recordings.size} saved", Icons.Rounded.LibraryMusic, showChevron = true,
                    onClick = { actions.navigate(Route.Recordings) })
                InsetDivider(70.dp)
                SettingsRow("Storage", "${Formatter.formatShortFileSize(ctx, storage)} used · private app storage", Icons.Rounded.Storage)
            }
        }

        // ---------------- DATA
        item { SectionLabel("Data") }
        item {
            GroupCard {
                SettingsRow("Backup & restore", "SIP accounts, contacts and settings", Icons.Rounded.CloudUpload,
                    onClick = { actions.navigate(Route.Backup) }, trailing = { ChevronTrailing() })
                InsetDivider(70.dp)
                SettingsRow("Export call history", "PDF or CSV", Icons.Rounded.IosShare,
                    onClick = { exportDialog = true }, trailing = { ChevronTrailing() })
            }
        }

        // ---------------- SUPPORT
        item { SectionLabel("Support") }
        item {
            GroupCard {
                val support = "absphone.support.team@gmail.com"
                SettingsRow("Email support", support, Icons.Rounded.SupportAgent, showChevron = true,
                    onClick = {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$support")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure { actions.showMessage("No email app found") }
                    })
            }
        }

        // ---------------- ABOUT
        item { SectionLabel("About") }
        item {
            GroupCard {
                SettingsRow("App version", version, Icons.Rounded.Info)
                InsetDivider(70.dp)
                SettingsRow(
                    "Check for updates",
                    if (checking) "Checking…" else "Updates download and install inside the app",
                    Icons.Rounded.Refresh, enabled = !checking, onClick = {
                        checking = true
                        com.example.sipdialer.update.UpdateChecker.checkManually(ctx) { r ->
                            checking = false
                            when (r) {
                                com.example.sipdialer.update.UpdateChecker.ManualResult.UpToDate -> actions.showMessage("You're up to date (version $version)")
                                com.example.sipdialer.update.UpdateChecker.ManualResult.UpdateFound -> Unit // the update dialog opens
                                com.example.sipdialer.update.UpdateChecker.ManualResult.Failed -> actions.showMessage("Couldn't check for updates. Check your internet connection.")
                            }
                        }
                    })
                InsetDivider(70.dp)
                SettingsRow("Privacy policy", "What Abs Phone stores and sends", Icons.Rounded.PrivacyTip, showChevron = true,
                    onClick = { actions.navigate(Route.PrivacyPolicy) })
                InsetDivider(70.dp)
                SettingsRow("Permissions", "Microphone, contacts, notifications, nearby devices", Icons.Rounded.Security, showChevron = true, onClick = { openAppSettings() })
                if (Build.VERSION.SDK_INT >= 34) {
                    InsetDivider(70.dp)
                    SettingsRow("Full-screen incoming calls", "Show calls over the lock screen", Icons.Rounded.NotificationsActive, showChevron = true, onClick = {
                        runCatching {
                            ctx.startActivity(
                                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", ctx.packageName, null))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }.onFailure { openAppSettings() }
                    })
                }
                InsetDivider(70.dp)
                SettingsRow("About Abs Phone", null, Icons.Rounded.Info, showChevron = true, onClick = {
                    infoDialog = "Abs Phone" to "A SIP phone built on the Linphone SDK, with a design inspired by modern Galaxy phones. Not affiliated with Samsung. Incoming calls depend on the app staying active in the background; they cannot arrive after the app is force-stopped."
                })
                InsetDivider(70.dp)
                SettingsRow("GitHub", "github.com/absmehedi", Icons.Rounded.Code, showChevron = true, onClick = { openUrl("https://github.com/absmehedi") })
                InsetDivider(70.dp)
                SettingsRow("Facebook", "Developer profile", Icons.Rounded.Groups, showChevron = true, onClick = { openUrl("https://www.facebook.com/share/1dbxGxCBSw/") })
                InsetDivider(70.dp)
                SettingsRow("Instagram", "@abs_mehedi_developer", Icons.Rounded.PhotoCamera, showChevron = true, onClick = { openUrl("https://www.instagram.com/abs_mehedi_developer") })
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (themeDialog) {
        ChoiceDialog("Appearance", ThemeMode.entries, settings.themeMode, { it.label }, onPick = { AppPreferences.setThemeMode(it) }) { themeDialog = false }
    }
    if (dtmfDialog) {
        ChoiceDialog("DTMF method", DtmfMethod.entries, settings.dtmfMethod, { it.label }, { it.detail },
            onPick = { AppPreferences.setDtmfMethod(it); SipManager.applyAudioSettings() }) { dtmfDialog = false }
    }
    if (languageDialog) {
        ChoiceDialog("Language", AppLanguage.entries, settings.language, { it.label }, onPick = { AppPreferences.setLanguage(it) }) { languageDialog = false }
    }
    if (accentDialog) {
        ChoiceDialog("Theme colour", AccentOption.entries, settings.accent, { it.label }, onPick = { AppPreferences.setAccent(it) }) { accentDialog = false }
    }
    if (iconDialog) {
        ChoiceDialog("App icon", AppIconOption.entries, settings.appIcon, { it.label }, { "The launcher may take a moment to update" },
            onPick = { com.example.sipdialer.extras.AppIconManager.apply(ctx, it); actions.showMessage("App icon changed") }) { iconDialog = false }
    }
    if (exportDialog) {
        HistoryExportDialog(ui, actions) { exportDialog = false }
    }
    infoDialog?.let { (t, body) ->
        AlertDialog(
            onDismissRequest = { infoDialog = null }, title = { Text(t) }, text = { Text(body) },
            confirmButton = { TextButton(onClick = { infoDialog = null }) { Text("OK") } },
            containerColor = c.surface, shape = RoundedCornerShape(28.dp)
        )
    }
}

/** Export the call history as CSV or PDF to a file the user picks. */
@Composable
fun HistoryExportDialog(ui: SipUiState, actions: AppActions, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val c = Abs.colors
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) com.example.sipdialer.data.backup.BackupManager.exportHistoryCsv(ctx, uri, ui.callHistory)
            .onSuccess { actions.showMessage("Exported $it calls") }.onFailure { actions.showMessage("Export failed") }
        onDismiss()
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) com.example.sipdialer.data.backup.BackupManager.exportHistoryPdf(ctx, uri, ui.callHistory)
            .onSuccess { actions.showMessage("Exported $it calls") }.onFailure { actions.showMessage("Export failed") }
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export call history") },
        text = { Text(if (ui.callHistory.isEmpty()) "There are no calls to export yet." else "${ui.callHistory.size} calls. Choose a format:") },
        confirmButton = {
            if (ui.callHistory.isNotEmpty()) Row {
                TextButton(onClick = { csv.launch(com.example.sipdialer.data.backup.BackupManager.suggestedHistoryName("csv")) }) { Text("CSV") }
                TextButton(onClick = { pdf.launch(com.example.sipdialer.data.backup.BackupManager.suggestedHistoryName("pdf")) }) { Text("PDF") }
            } else TextButton(onClick = onDismiss) { Text("OK") }
        },
        dismissButton = { if (ui.callHistory.isNotEmpty()) TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = c.surface, shape = RoundedCornerShape(28.dp)
    )
}
