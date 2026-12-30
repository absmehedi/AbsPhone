package com.example.sipdialer.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.sipdialer.extras.SpeedDialWidget
import com.example.sipdialer.premium.PremiumManager
import com.example.sipdialer.premium.PremiumStatus
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.InsetDivider
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.components.Motion
import com.example.sipdialer.ui.components.PillButton
import com.example.sipdialer.ui.components.SectionLabel
import com.example.sipdialer.ui.components.SettingsRow
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.theme.Abs

val PremiumFeatures = listOf(
    "Call recording (manual, with REC indicator) — recordings list, playback, share and delete",
    "Multiple SIP accounts — add, edit and switch",
    "Call transfer and conference calls",
    "Call blocking and spam-call filter",
    "Backup and restore — SIP accounts, contacts and settings",
    "Call history export (PDF / CSV)",
    "Custom ringtone, theme colour and app icon",
    "Speed dial and favourites home-screen widget",
    "Advanced diagnostics — registration, network quality, SIP errors",
    "Priority email support"
)

/** Lifetime Premium: payment instructions, activation request by email, and offline code activation. */
@Composable
fun PremiumScreen(actions: AppActions) {
    val c = Abs.colors
    val ctx = LocalContext.current
    val st by PremiumManager.state.collectAsStateWithLifecycle()
    var trx by rememberSaveable { mutableStateOf(st.requestTrxId) }
    var code by rememberSaveable { mutableStateOf("") }
    var trxError by remember { mutableStateOf<String?>(null) }
    var codeError by remember { mutableStateOf<String?>(null) }
    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    val active = st.status == PremiumStatus.Active

    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item { TopActions(start = { IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { actions.back() } }, end = {}) }
        item { LargeTitle("AbsPhone Premium — Lifetime", "499 BDT (one-time)") }

        // ---------------- status
        item {
            val dot by animateColorAsState(
                when (st.status) {
                    PremiumStatus.Active -> c.call
                    PremiumStatus.RequestSent -> c.warning
                    PremiumStatus.Free -> c.textSecondary
                }, Motion.enter(), label = "premiumDot"
            )
            GroupCard {
                Column(Modifier.padding(20.dp)) {
                    Text("Current status", style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
                        Spacer(Modifier.width(10.dp))
                        Text(st.status.label, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    }
                    if (st.status == PremiumStatus.RequestSent && st.requestTrxId.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Transaction ID sent: ${st.requestTrxId}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
            }
        }

        // ---------------- support (revealed only after activation)
        if (active) {
            item { SectionLabel("Priority support") }
            item {
                val email = PremiumManager.supportEmail().orEmpty()
                GroupCard {
                    SettingsRow("Email support", email, Icons.Rounded.Email, showChevron = true, onClick = {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure { actions.showMessage("No email app found") }
                    })
                }
            }
        }

        // ---------------- features
        item { SectionLabel(if (active) "Unlocked features" else "What you get") }
        item {
            GroupCard {
                Column(Modifier.padding(vertical = 8.dp)) {
                    PremiumFeatures.forEach { f ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = if (active) c.call else c.accent, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(f, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                        }
                    }
                }
            }
        }

        if (!active) {
            // ---------------- 1. pay
            item { SectionLabel("Step 1 · Pay") }
            item {
                GroupCard {
                    Column(Modifier.padding(20.dp)) {
                        Text("Send Money 499 BDT by bKash to ${PremiumManager.BKASH_NUMBER}", style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text("bKash Personal number · use \"Send Money\", then keep the Transaction ID (TrxID) from the bKash SMS.",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        Spacer(Modifier.height(14.dp))
                        PillButton("Copy number", filled = false) { actions.copy(PremiumManager.BKASH_NUMBER) }
                    }
                }
            }

            // ---------------- 2. request
            item { SectionLabel("Step 2 · Request activation") }
            item {
                GroupCard {
                    PremiumField("Transaction ID", trx, { trx = it; trxError = null }, "e.g. 9AB3CD12EF", caps = true)
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp)) {
                        trxError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.end); Spacer(Modifier.height(8.dp)) }
                        PillButton("Send Activation Request", Modifier.fillMaxWidth()) {
                            trxError = PremiumManager.sendActivationRequest(ctx, trx, version)
                            if (trxError == null) trx = PremiumManager.normalizeTrx(trx)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("Opens your email app with the request filled in. We check the payment and reply with your activation code.",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                }
            }

            // ---------------- 3. activate
            item { SectionLabel("Step 3 · Activate") }
            item {
                GroupCard {
                    PremiumField("Activation code", code, { code = it; codeError = null }, "ABS1.…", singleLine = false, mono = true)
                    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp)) {
                        AnimatedVisibility(codeError != null, enter = fadeIn(Motion.enter()) + expandVertically(Motion.enter()), exit = fadeOut(Motion.exit()) + shrinkVertically(Motion.exit())) {
                            Text(codeError.orEmpty(), style = MaterialTheme.typography.bodySmall, color = c.end, modifier = Modifier.padding(bottom = 8.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton("Paste", Modifier.weight(1f), filled = false) { actions.paste()?.let { code = it; codeError = null } }
                            PillButton("Activate Premium", Modifier.weight(2f), color = c.call) {
                                when (val r = PremiumManager.activate(code)) {
                                    PremiumManager.ActivationResult.Success -> {
                                        code = ""
                                        SipManager.applyAudioSettings()
                                        SpeedDialWidget.refresh(ctx)
                                        actions.showMessage("Premium active (lifetime)")
                                    }
                                    is PremiumManager.ActivationResult.Error -> codeError = r.message
                                }
                            }
                        }
                    }
                }
            }
        }

        // ---------------- device id
        item { SectionLabel("Device ID") }
        item {
            GroupCard {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(st.deviceId, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = c.textPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text("Premium is linked to this Device ID. One payment activates one device.",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    IconAction(Icons.Rounded.ContentCopy, "Copy Device ID", tint = c.textSecondary) { actions.copy(st.deviceId) }
                }
            }
        }
        if (active) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 22.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.WorkspacePremium, null, tint = c.warning, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Thank you for supporting AbsPhone", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
        }
    }
}

@Composable
private fun PremiumField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    caps: Boolean = false,
    singleLine: Boolean = true,
    mono: Boolean = false
) {
    val c = Abs.colors
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 14.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surfaceHigh).padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = c.textSecondary.copy(alpha = 0.6f))
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = singleLine, maxLines = if (singleLine) 1 else 5,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.textPrimary, fontFamily = if (mono) FontFamily.Monospace else FontFamily.SansSerif),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(
                    capitalization = if (caps) KeyboardCapitalization.Characters else KeyboardCapitalization.None,
                    keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done, autoCorrectEnabled = false
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

