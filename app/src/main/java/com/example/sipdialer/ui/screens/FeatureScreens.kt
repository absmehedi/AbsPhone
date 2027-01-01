package com.example.sipdialer.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContactPhone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.sipdialer.data.backup.BackupManager
import com.example.sipdialer.data.blocking.CallBlocker
import com.example.sipdialer.data.contacts.ContactsRepository
import com.example.sipdialer.data.preferences.AppPreferences
import com.example.sipdialer.data.preferences.AppSettings
import com.example.sipdialer.extras.SpeedDialWidget
import com.example.sipdialer.sip.RegistrationUiState
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.sip.SipUiState
import com.example.sipdialer.ui.components.EmptyState
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.InsetDivider
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.components.PillButton
import com.example.sipdialer.ui.components.SectionLabel
import com.example.sipdialer.ui.components.SettingsRow
import com.example.sipdialer.ui.components.SignalBars
import com.example.sipdialer.ui.components.SwitchRow
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.components.qualityLabel
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.theme.Abs

/** Text input dialog in the app's dialog style (numbers, prefixes, names). */
@Composable
fun InputDialog(
    title: String,
    confirm: String,
    initial: String = "",
    placeholder: String = "Number or SIP address",
    keyboard: KeyboardType = KeyboardType.Phone,
    secondLabel: String? = null,
    secondInitial: String = "",
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val c = Abs.colors
    var text by remember { mutableStateOf(initial) }
    var second by remember { mutableStateOf(secondInitial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (secondLabel != null) {
                    OutlinedTextField(
                        value = second, onValueChange = { second = it }, singleLine = true,
                        placeholder = { Text(secondLabel) }, shape = RoundedCornerShape(16.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                }
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    placeholder = { Text(placeholder) },
                    keyboardOptions = KeyboardOptions(keyboardType = keyboard),
                    shape = RoundedCornerShape(16.dp)
                )
            }
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim(), second.trim()); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = c.surface, shape = RoundedCornerShape(28.dp)
    )
}

private fun backTop(actions: AppActions): @Composable () -> Unit = {
    TopActions(start = { IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { actions.back() } }, end = {})
}

// ---------------------------------------------------------------- call blocking

@Composable
fun CallBlockingScreen(actions: AppActions) {
    val c = Abs.colors
    val st by CallBlocker.state.collectAsStateWithLifecycle()
    var addNumber by remember { mutableStateOf(false) }
    var addPrefix by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = com.example.sipdialer.ui.components.RouteBottomPadding) {
        item { backTop(actions)() }
        item { LargeTitle("Call blocking", "Blocked calls are rejected before your phone rings") }
        item { SectionLabel("Spam filter") }
        item {
            GroupCard {
                SwitchRow("Block hidden numbers", "Calls with no caller ID", st.blockHidden, Icons.Rounded.VisibilityOff) { CallBlocker.setBlockHidden(it) }
                InsetDivider(70.dp)
                SwitchRow("Block numbers not in contacts", "Needs access to contacts", st.blockUnknown, Icons.Rounded.PersonOff) { CallBlocker.setBlockUnknown(it) }
                InsetDivider(70.dp)
                SettingsRow("Block numbers starting with…", if (st.prefixes.isEmpty()) "Add a prefix, e.g. +88096" else st.prefixes.joinToString(", "),
                    Icons.Rounded.FilterAlt, showChevron = true, onClick = { addPrefix = true })
            }
        }
        if (st.prefixes.isNotEmpty()) {
            item {
                Spacer(Modifier.height(10.dp))
                GroupCard {
                    st.prefixes.forEachIndexed { i, p ->
                        SettingsRow("Starts with $p", trailing = { IconAction(Icons.Rounded.Close, "Remove", tint = c.textSecondary) { CallBlocker.removePrefix(p) } })
                        if (i < st.prefixes.lastIndex) InsetDivider()
                    }
                }
            }
        }
        item { SectionLabel("Blocked numbers") }
        item {
            GroupCard {
                SettingsRow("Add number", null, Icons.Rounded.Add, onClick = { addNumber = true })
                st.numbers.forEach { n ->
                    InsetDivider(70.dp)
                    val name = remember(n) { ContactsRepository.findByNumber(n)?.name }
                    SettingsRow(name ?: n, if (name != null) n else null, Icons.Rounded.Block, iconTint = c.end,
                        trailing = { IconAction(Icons.Rounded.Close, "Unblock", tint = c.textSecondary) { CallBlocker.unblock(n) } })
                }
            }
        }
        if (st.recent.isNotEmpty()) {
            item { SectionLabel("Recently blocked") }
            item {
                GroupCard {
                    st.recent.take(20).forEachIndexed { i, b ->
                        SettingsRow(b.number, "${b.reason} · ${DateUtils.getRelativeTimeSpanString(b.timeMs)}")
                        if (i < minOf(st.recent.size, 20) - 1) InsetDivider()
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                    PillButton("Clear list", filled = false) { CallBlocker.clearRecent() }
                }
            }
        }
    }
    if (addNumber) InputDialog("Block number", "Block", onConfirm = { n, _ -> CallBlocker.block(n) }) { addNumber = false }
    if (addPrefix) InputDialog("Block numbers starting with", "Add", placeholder = "e.g. +88096", onConfirm = { p, _ -> CallBlocker.addPrefix(p) }) { addPrefix = false }
}

// ---------------------------------------------------------------- speed dial

@Composable
fun SpeedDialScreen(settings: AppSettings, actions: AppActions) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<Char?>(null) }
    val contacts by ContactsRepository.contacts.collectAsState()
    val favourites = remember(contacts, settings.favorites) { contacts.filter { it.key in settings.favorites } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = com.example.sipdialer.ui.components.RouteBottomPadding) {
        item { backTop(actions)() }
        item { LargeTitle("Speed dial", "Touch and hold 2–9 on the keypad to call") }
        item {
            GroupCard {
                ('2'..'9').forEachIndexed { i, k ->
                    val raw = settings.speedDial[k]
                    val name = raw?.substringBefore('|').orEmpty()
                    val number = raw?.substringAfter('|').orEmpty()
                    SettingsRow(
                        "$k  ·  " + (if (raw == null) "Not set" else name.ifBlank { number }),
                        if (raw != null && name.isNotBlank()) number else null,
                        Icons.Rounded.Dialpad,
                        onClick = { editing = k },
                        trailing = if (raw != null) ({
                            IconAction(Icons.Rounded.Close, "Remove", tint = Abs.colors.textSecondary) {
                                AppPreferences.setSpeedDial(k, null, null); SpeedDialWidget.refresh(ctx)
                            }
                        }) else null
                    )
                    if (i < 7) InsetDivider(70.dp)
                }
            }
        }
        if (favourites.isNotEmpty()) {
            item { SectionLabel("Favourites") }
            item {
                GroupCard {
                    favourites.forEachIndexed { i, f ->
                        val used = settings.speedDial.values.any { it.substringAfter('|') == f.primaryNumber }
                        SettingsRow(f.name, f.primaryNumber, Icons.Rounded.Person, enabled = !used, onClick = {
                            val free = ('2'..'9').firstOrNull { it !in settings.speedDial }
                            if (free == null) actions.showMessage("All speed-dial keys are in use")
                            else { AppPreferences.setSpeedDial(free, f.name, f.primaryNumber); SpeedDialWidget.refresh(ctx); actions.showMessage("Added to key $free") }
                        })
                        if (i < favourites.lastIndex) InsetDivider(70.dp)
                    }
                }
            }
        }
        item { SectionLabel("Home-screen widget") }
        item {
            GroupCard {
                SettingsRow("Speed dial widget", "Touch and hold your home screen › Widgets › Abs Phone", Icons.Rounded.Widgets)
            }
        }
    }
    editing?.let { k ->
        val raw = settings.speedDial[k]
        InputDialog(
            "Speed dial $k", "Save", initial = raw?.substringAfter('|').orEmpty(),
            secondLabel = "Name (optional)", secondInitial = raw?.substringBefore('|').orEmpty(),
            onConfirm = { number, name ->
                val n = name.ifBlank { ContactsRepository.findByNumber(number)?.name.orEmpty() }
                AppPreferences.setSpeedDial(k, n, number); SpeedDialWidget.refresh(ctx)
            }
        ) { editing = null }
    }
}

// ---------------------------------------------------------------- diagnostics

@Composable
fun DiagnosticsScreen(ui: SipUiState, actions: AppActions) {
    val c = Abs.colors
    val ctx = LocalContext.current
    val q by SipManager.callQuality.collectAsStateWithLifecycle()
    var tick by remember { mutableStateOf(0) }
    val network = remember(tick, ui.registration) { SipManager.networkType() }
    val inCall = ui.callState != com.example.sipdialer.sip.CallUiState.Idle
    fun report(): String = buildString {
        appendLine("Abs Phone diagnostics")
        appendLine("Registration: ${ui.registration.label}${if (ui.registrationMessage.isNotBlank()) " (${ui.registrationMessage})" else ""}")
        appendLine("Account: ${ui.accountUser}@${ui.accountDomain}:${ui.accountPort} ${ui.accountTransport.label}")
        appendLine("Network: $network")
        appendLine("Last SIP error: ${ui.lastCallError ?: "none"}")
        q?.let { appendLine("Call quality: ${qualityLabel(it.bars)} q=${"%.1f".format(it.quality)} loss=${"%.1f".format(it.lossPct)}% jitter=${"%.0f".format(it.jitterMs)}ms rtt=${"%.0f".format(it.rttMs)}ms") }
        appendLine("Linphone SDK: ${SipManager.linphoneVersion()}")
        appendLine("Android: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}), ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = com.example.sipdialer.ui.components.RouteBottomPadding) {
        item { backTop(actions)() }
        item { LargeTitle("Diagnostics", "Registration, network quality and SIP errors") }
        item { SectionLabel("Registration") }
        item {
            GroupCard {
                SettingsRow("Status", ui.registration.label, Icons.Rounded.SignalCellularAlt, iconTint = when (ui.registration) {
                    RegistrationUiState.Registered -> c.call
                    RegistrationUiState.Failed -> c.end
                    RegistrationUiState.Registering -> c.warning
                    else -> c.textSecondary
                })
                if (ui.registrationMessage.isNotBlank()) {
                    InsetDivider(70.dp)
                    SettingsRow("Server reply", ui.registrationMessage, Icons.Rounded.Error, iconTint = c.end)
                }
                InsetDivider(70.dp)
                SettingsRow("Account", if (ui.accountUser.isBlank()) "Not set up" else "${ui.accountUser}@${ui.accountDomain}:${ui.accountPort}", Icons.Rounded.Key)
                InsetDivider(70.dp)
                SettingsRow("Transport", ui.accountTransport.label, Icons.Rounded.Lan)
                InsetDivider(70.dp)
                SettingsRow("Reconnect", "Register with the server again", Icons.Rounded.Refresh, onClick = { SipManager.reconnect(); tick++ })
            }
        }
        item { SectionLabel("Network") }
        item {
            GroupCard {
                SettingsRow("Connection", network, Icons.Rounded.NetworkCheck, onClick = { tick++ })
                InsetDivider(70.dp)
                if (inCall) {
                    val qq = q
                    SettingsRow("Call quality", qualityLabel(qq?.bars), Icons.Rounded.SignalCellularAlt, trailing = { SignalBars(qq?.bars, onDark = false) })
                    if (qq != null) {
                        InsetDivider(70.dp)
                        SettingsRow("Packet loss", if (qq.lossPct >= 0) "%.1f %%".format(qq.lossPct) else "—")
                        InsetDivider(20.dp)
                        SettingsRow("Jitter", if (qq.jitterMs >= 0) "%.0f ms".format(qq.jitterMs) else "—")
                        InsetDivider(20.dp)
                        SettingsRow("Round-trip delay", if (qq.rttMs >= 0) "%.0f ms".format(qq.rttMs) else "—")
                        InsetDivider(20.dp)
                        SettingsRow("Bandwidth", "↓ %.0f kbit/s · ↑ %.0f kbit/s".format(qq.downKbps.coerceAtLeast(0f), qq.upKbps.coerceAtLeast(0f)))
                    }
                } else {
                    SettingsRow("Call quality", "Shown live during a call", Icons.Rounded.SignalCellularAlt)
                }
            }
        }
        item { SectionLabel("SIP errors") }
        item {
            GroupCard {
                SettingsRow("Last call error", ui.lastCallError ?: "No errors since the app started", Icons.Rounded.Error,
                    iconTint = if (ui.lastCallError != null) c.end else c.textSecondary)
                InsetDivider(70.dp)
                SettingsRow("Linphone SDK", SipManager.linphoneVersion(), Icons.Rounded.Info)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp)) {
                PillButton("Copy diagnostics", Modifier.fillMaxWidth(), filled = false) {
                    ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Diagnostics", report()))
                    actions.showMessage("Copied")
                }
            }
        }
    }
}

// ---------------------------------------------------------------- backup & restore

@Composable
fun BackupScreen(actions: AppActions) {
    val ctx = LocalContext.current
    val c = Abs.colors
    var includePasswords by remember { mutableStateOf(false) }
    var restored by remember { mutableStateOf<BackupManager.RestoreSummary?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            BackupManager.export(ctx, uri, includePasswords)
                .onSuccess { actions.showMessage("Backup saved") }
                .onFailure { actions.showMessage("Couldn't save the backup") }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            BackupManager.restore(ctx, uri)
                .onSuccess { restored = it }
                .onFailure { actions.showMessage(it.message?.takeIf { m -> m.contains("Abs Phone") } ?: "Couldn't read this backup file") }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = com.example.sipdialer.ui.components.RouteBottomPadding) {
        item { backTop(actions)() }
        item { LargeTitle("Backup & restore", "SIP accounts, contacts and settings in one file") }
        item { SectionLabel("Backup") }
        item {
            GroupCard {
                SwitchRow("Include SIP passwords", "Anyone with the file can then use your accounts. Keep it private.", includePasswords, Icons.Rounded.Key) { includePasswords = it }
                InsetDivider(70.dp)
                SettingsRow("Back up now", "Choose where to save the file", Icons.Rounded.Save, onClick = { create.launch(BackupManager.suggestedBackupName()) })
            }
        }
        item { SectionLabel("Restore") }
        item {
            GroupCard {
                SettingsRow("Restore from file", "Accounts, blocking rules, speed dial, favourites and settings", Icons.Rounded.Restore,
                    onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) })
            }
            Text(
                "Your recordings and call history are not part of the backup. Contacts are handed to your Contacts app for import.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                modifier = Modifier.padding(start = 30.dp, end = 30.dp, top = 10.dp)
            )
        }
    }
    restored?.let { r ->
        AlertDialog(
            onDismissRequest = { restored = null },
            title = { Text("Backup restored") },
            text = {
                Text(
                    "${r.accounts} SIP account${if (r.accounts == 1) "" else "s"} restored." +
                        (if (!r.passwordsIncluded && r.accounts > 0) " Passwords were not in the backup: enter them in SIP account." else "") +
                        (if (r.contacts > 0) "\n\nThe backup also has ${r.contacts} contacts. Import them into your Contacts app?" else "")
                )
            },
            confirmButton = {
                if (r.contacts > 0) TextButton(onClick = {
                    if (!BackupManager.importRestoredContacts(ctx)) actions.showMessage("No contacts app available")
                    restored = null
                }) { Text("Import contacts") }
                else TextButton(onClick = { restored = null }) { Text("OK") }
            },
            dismissButton = { if (r.contacts > 0) TextButton(onClick = { restored = null }) { Text("Not now") } },
            containerColor = c.surface, shape = RoundedCornerShape(28.dp)
        )
    }
}

