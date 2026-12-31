package com.example.sipdialer.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.sipdialer.sip.RegistrationUiState
import com.example.sipdialer.sip.SipAccountConfig
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.sip.SipTransport
import com.example.sipdialer.sip.SipUiState
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.InsetDivider
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.components.PillButton
import com.example.sipdialer.ui.components.SectionLabel
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.theme.Abs
import com.example.sipdialer.balance.BalanceManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun AccountScreen(ui: SipUiState, actions: AppActions, newAccount: Boolean = false, editId: String? = null) {
    val c = Abs.colors
    // Default mode edits the account in use; the other modes add or edit another account.
    val mainMode = !newAccount && editId == null
    val saved = remember {
        when {
            newAccount -> SipAccountConfig()
            editId != null -> SipManager.accountById(editId) ?: SipAccountConfig()
            else -> SipManager.savedAccount()
        }
    }
    var username by remember { mutableStateOf(saved.username) }
    var password by remember { mutableStateOf(saved.password) }
    var domain by remember { mutableStateOf(saved.domain) }
    var port by remember { mutableStateOf(saved.port.toString()) }
    var transport by remember { mutableStateOf(saved.transport) }
    var showPassword by remember { mutableStateOf(false) }
    var websitePassword by remember { mutableStateOf(BalanceManager.savedWebsitePassword()) }
    var balanceServer by remember { mutableStateOf(BalanceManager.savedServer()) }
    var showWebsitePassword by remember { mutableStateOf(false) }
    val balance by BalanceManager.state.collectAsStateWithLifecycle()
    val appSettings by com.example.sipdialer.data.preferences.AppPreferences.settings.collectAsStateWithLifecycle()
    val showBalance = mainMode && appSettings.balanceEnabled
    var error by remember { mutableStateOf<String?>(null) }

    fun config() = SipAccountConfig(username.trim(), password, domain.trim(), port.toIntOrNull() ?: -1, transport)

    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 40.dp)) {
        item { TopActions(start = { IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { actions.back() } }, end = {}) }
        item { LargeTitle(if (newAccount) "New SIP account" else if (editId != null) "Edit SIP account" else "SIP account") }

        // ---------------- status panel (driven only by the engine's real registration state)
        if (mainMode) item {
            val color by animateColorAsState(
                when (ui.registration) {
                    RegistrationUiState.Registered -> c.call
                    RegistrationUiState.Registering -> c.warning
                    RegistrationUiState.Failed -> c.end
                    RegistrationUiState.Unregistered -> c.textSecondary
                }, label = "status"
            )
            GroupCard {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            when (ui.registration) {
                                RegistrationUiState.Registered -> "Connected"
                                RegistrationUiState.Registering -> "Connecting…"
                                RegistrationUiState.Failed -> "Registration failed"
                                RegistrationUiState.Unregistered -> "Not connected"
                            },
                            style = MaterialTheme.typography.titleLarge, color = c.textPrimary
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    StatusLine("Username", ui.accountUser.ifBlank { "—" })
                    StatusLine("Server", if (ui.accountDomain.isBlank()) "—" else "${ui.accountDomain}:${ui.accountPort}")
                    StatusLine("Transport", ui.accountTransport.label)
                    if (ui.registrationMessage.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(ui.registrationMessage, style = MaterialTheme.typography.bodySmall, color = c.end)
                    }
                }
            }
        }

        // ---------------- form
        item { SectionLabel("Account details") }
        item {
            GroupCard {
                Field("SIP username", username, { username = it; error = null }, KeyboardType.Ascii)
                InsetDivider()
                Field(
                    "SIP password", password, { password = it; error = null }, KeyboardType.Password,
                    visual = if (showPassword) VisualTransformation.None else PasswordVisualTransformation()
                ) {
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable { showPassword = !showPassword }, contentAlignment = Alignment.Center) {
                        Icon(
                            if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            if (showPassword) "Hide password" else "Show password", tint = c.textSecondary
                        )
                    }
                }
                InsetDivider()
                Field("SIP domain / server", domain, { domain = it; error = null }, KeyboardType.Uri)
                InsetDivider()
                Field("Port", port, { v -> port = v.filter { it.isDigit() }.take(5); error = null }, KeyboardType.Number)
            }
        }
        item { SectionLabel("Transport") }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SipTransport.entries.forEach { t ->
                    val sel = t == transport
                    val bg by animateColorAsState(if (sel) c.accent else c.backgroundSecondary, label = "tr")
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(bg)
                            .clickable {
                                // Keep a custom port, but follow the default when the user had the old default.
                                if (port == transport.defaultPort.toString()) port = t.defaultPort.toString()
                                transport = t
                            }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(t.label, style = MaterialTheme.typography.labelLarge, color = if (sel) androidx.compose.ui.graphics.Color.White else c.textPrimary)
                    }
                }
            }
        }
        // ---------------- amarip.net balance
        if (showBalance) item { SectionLabel("Balance (optional)") }
        if (showBalance) item {
            GroupCard {
                Field(
                    "Website password (for balance)", websitePassword, { websitePassword = it }, KeyboardType.Password,
                    visual = if (showWebsitePassword) VisualTransformation.None else PasswordVisualTransformation()
                ) {
                    Box(Modifier.size(40.dp).clip(CircleShape).clickable { showWebsitePassword = !showWebsitePassword }, contentAlignment = Alignment.Center) {
                        Icon(
                            if (showWebsitePassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            if (showWebsitePassword) "Hide password" else "Show password", tint = c.textSecondary
                        )
                    }
                }
                InsetDivider()
                Field("Balance website", balanceServer, { balanceServer = it }, KeyboardType.Uri)
            }
            Text(
                "Enter your amarip.net website password to see your balance. If it is the same as the SIP password, write it here too. You can turn the balance off in Settings.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                modifier = Modifier.padding(start = 30.dp, end = 30.dp, top = 8.dp)
            )
        }
        if (showBalance && balance.configured) {
            item {
                Spacer(Modifier.height(12.dp))
                GroupCard {
                    Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Current balance", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                            Spacer(Modifier.height(4.dp))
                            Text(balance.formatted ?: "—", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary)
                            if (balance.updatedAtMs > 0) {
                                Text(
                                    "Updated " + android.text.format.DateUtils.getRelativeTimeSpanString(balance.updatedAtMs),
                                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary
                                )
                            }
                        }
                        PillButton(if (balance.loading) "Refreshing…" else "Refresh", filled = false, enabled = !balance.loading) {
                            BalanceManager.refreshNow()
                        }
                    }
                    balance.error?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = c.end, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp))
                    }
                }
            }
        }
        if (error != null) {
            item { Text(error!!, color = c.end, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 30.dp, top = 14.dp)) }
        }
        item {
            if (!mainMode) Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(if (newAccount) "Save and use" else "Save", Modifier.fillMaxWidth(), color = c.call) {
                    val cfg = config()
                    val problem = cfg.validate()
                    if (problem != null) error = problem else {
                        error = null
                        if (newAccount) { if (SipManager.addAccount(cfg)) actions.back() }
                        else { SipManager.updateAccount(editId!!, cfg); actions.back() }
                    }
                }
                if (editId != null) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Use this account", Modifier.weight(1f), filled = false) { SipManager.switchAccount(editId); actions.back() }
                    PillButton("Delete account", Modifier.weight(1f), color = c.end, filled = false) { SipManager.deleteAccount(editId); actions.back() }
                }
            }
            if (mainMode) Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Save and register", Modifier.fillMaxWidth(), color = c.call) {
                    val cfg = config()
                    val problem = cfg.validate()
                    if (problem != null) error = problem else {
                        error = null
                        SipManager.register(cfg)
                        if (showBalance) BalanceManager.saveCredentials(cfg.username, websitePassword, balanceServer)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton("Reconnect", Modifier.weight(1f), filled = false) { SipManager.reconnect() }
                    PillButton("Unregister", Modifier.weight(1f), color = c.end, filled = false,
                        enabled = ui.registration == RegistrationUiState.Registered || ui.registration == RegistrationUiState.Registering) {
                        SipManager.unregister()
                    }
                }
                Text(
                    "Your SIP and website passwords are encrypted on this device with the Android Keystore.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Abs.colors.textSecondary, modifier = Modifier.width(96.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = Abs.colors.textPrimary)
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    type: KeyboardType,
    visual: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null
) {
    val c = Abs.colors
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
            Spacer(Modifier.height(4.dp))
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.textPrimary),
                cursorBrush = SolidColor(c.accent),
                visualTransformation = visual,
                keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Next, autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth()
            )
        }
        trailing?.invoke()
    }
}
