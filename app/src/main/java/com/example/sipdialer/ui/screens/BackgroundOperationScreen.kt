package com.example.sipdialer.ui.screens

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.sipdialer.data.preferences.AppSettings
import com.example.sipdialer.sip.SipCallService
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.InsetDivider
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.components.SectionLabel
import com.example.sipdialer.ui.components.SettingsRow
import com.example.sipdialer.ui.components.SwitchRow
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.theme.Abs

private fun ignoringBatteryOptimizations(ctx: Context): Boolean =
    ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) ?: false

@SuppressLint("BatteryLife") // A VoIP app that must receive calls is an accepted use of this request.
private fun requestBatteryExemption(ctx: Context) {
    val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(direct) }.onFailure {
        runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

private fun openNotificationSettings(ctx: Context) {
    val i = if (Build.VERSION.SDK_INT >= 26) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
    }
    runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun openFullScreenSettings(ctx: Context) {
    if (Build.VERSION.SDK_INT < 34) return
    runCatching {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", ctx.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/** Settings -> Background operation: an opt-in the user controls, never asked on first launch. */
@Composable
fun BackgroundOperationScreen(settings: AppSettings, actions: AppActions) {
    val ctx = LocalContext.current
    val c = Abs.colors
    var tick by remember { mutableIntStateOf(0) }
    var explain by remember { mutableStateOf(false) }
    // Statuses change in system screens, so re-read them every time this screen comes back.
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }

    val battery = remember(tick) { ignoringBatteryOptimizations(ctx) }
    val notifications = remember(tick) { NotificationManagerCompat.from(ctx).areNotificationsEnabled() }
    val fullScreen = remember(tick) {
        Build.VERSION.SDK_INT < 34 || ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    }
    val running = remember(tick, settings.backgroundOperation) { SipCallService.isRunning || settings.backgroundOperation }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item { TopActions(start = { IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { actions.back() } }, end = {}) }
        item { LargeTitle("Background operation") }
        item {
            Text(
                "Allow Abs Phone to maintain its SIP calling functionality while running in the background, subject to Android system restrictions.",
                style = MaterialTheme.typography.bodyMedium, color = c.textSecondary,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
            )
        }
        item { Spacer(Modifier.height(8.dp)) }
        item {
            GroupCard {
                SwitchRow(
                    "Background operation",
                    if (settings.backgroundOperation) "On · stays connected for incoming calls" else "Off · connected only while the app is open",
                    settings.backgroundOperation, Icons.Rounded.SettingsBackupRestore
                ) { on ->
                    if (on) explain = true else SipManager.setBackgroundOperation(false)
                }
            }
        }

        item { SectionLabel("Status") }
        item {
            GroupCard {
                SettingsRow(
                    "Background connection",
                    if (settings.backgroundOperation && running) "Active · a small silent notification keeps it running" else "Not running while the app is closed",
                    Icons.Rounded.CloudSync,
                    iconTint = if (settings.backgroundOperation) c.call else c.textSecondary
                )
                InsetDivider(70.dp)
                SettingsRow(
                    "Battery optimisation",
                    if (battery) "Unrestricted · Android is less likely to stop the app" else "Optimised · Android may stop the app to save battery. Tap to allow.",
                    Icons.Rounded.BatteryChargingFull,
                    iconTint = if (battery) c.call else c.warning,
                    showChevron = !battery,
                    onClick = if (battery) null else ({ requestBatteryExemption(ctx) })
                )
                InsetDivider(70.dp)
                SettingsRow(
                    "Notifications",
                    if (notifications) "Allowed" else "Blocked · incoming calls can't alert you. Tap to allow.",
                    Icons.Rounded.Notifications,
                    iconTint = if (notifications) c.call else c.end,
                    showChevron = !notifications,
                    onClick = if (notifications) null else ({ openNotificationSettings(ctx) })
                )
                if (Build.VERSION.SDK_INT >= 34) {
                    InsetDivider(70.dp)
                    SettingsRow(
                        "Full-screen incoming calls",
                        if (fullScreen) "Allowed" else "Not allowed · calls show only as a notification. Tap to allow.",
                        Icons.Rounded.NotificationsActive,
                        iconTint = if (fullScreen) c.call else c.warning,
                        showChevron = !fullScreen,
                        onClick = if (fullScreen) null else ({ openFullScreenSettings(ctx) })
                    )
                }
            }
        }
        item {
            Text(
                "Android can still stop apps, and a force-stopped app can't receive calls until it is opened again. " +
                    "Some phones (Samsung, Xiaomi, Oppo and others) also have their own battery settings: set Abs Phone to Unrestricted there too. " +
                    "Active calls are never ended by changing this setting.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
            )
        }
    }

    if (explain) {
        AlertDialog(
            onDismissRequest = { explain = false },
            title = { Text("Turn on background operation?") },
            text = {
                Text(
                    "To ring for incoming SIP calls when the app is closed, Abs Phone keeps its connection open with a small, silent notification. " +
                        "This uses a little battery. Next, Android may ask to let Abs Phone run without battery restrictions."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    explain = false
                    SipManager.setBackgroundOperation(true)
                    if (!ignoringBatteryOptimizations(ctx)) requestBatteryExemption(ctx)
                    tick++
                }) { Text("Turn on") }
            },
            dismissButton = { TextButton(onClick = { explain = false }) { Text("Cancel") } },
            containerColor = c.surface, shape = RoundedCornerShape(28.dp)
        )
    }
}
