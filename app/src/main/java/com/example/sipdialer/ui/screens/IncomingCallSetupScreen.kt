package com.example.sipdialer.ui.screens

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.sipdialer.data.preferences.AppPreferences
import com.example.sipdialer.data.preferences.AppSettings
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.InsetDivider
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.components.PillButton
import com.example.sipdialer.ui.components.RouteBottomPadding
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.i18n.Text
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.theme.Abs

/**
 * Everything Android needs so incoming SIP calls ring reliably while Abs Phone is closed:
 * notifications, no battery restriction, unrestricted background data, full-screen calls,
 * the app's own background connection, and the phone maker's autostart switch where there is one.
 * Shown once on the first open after an update (when something is missing) and from Settings.
 */
object IncomingCallSetup {
    fun notificationsOk(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    fun batteryOk(ctx: Context): Boolean = ignoringBatteryOptimizations(ctx)
    fun backgroundDataOk(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return true
        return cm.restrictBackgroundStatus != ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
    }
    fun fullScreenOk(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    const val INCOMING_CHANNEL = "sip_incoming_calls_v2"

    /** The incoming-call channel still pops up (a user or OEM may have lowered it to silent). */
    fun callAlertOk(ctx: Context): Boolean {
        val ch = ctx.getSystemService(NotificationManager::class.java)?.getNotificationChannel(INCOMING_CHANNEL) ?: return true
        return ch.importance >= NotificationManager.IMPORTANCE_HIGH
    }

    fun openCallChannel(ctx: Context) {
        val i = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, INCOMING_CHANNEL)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }
    }

    /** True when every item Android reports on is already allowed (autostart can't be read, so it's not counted). */
    fun allOk(ctx: Context, settings: AppSettings): Boolean =
        notificationsOk(ctx) && batteryOk(ctx) && backgroundDataOk(ctx) && fullScreenOk(ctx) && callAlertOk(ctx) &&
            settings.backgroundOperation

    /**
     * Xiaomi (MIUI/HyperOS), Vivo and Oppo keep their own "Show on lock screen" and
     * "Display pop-up windows while running in the background" switches; without them the
     * full-screen call never appears on a locked phone. Android can't report them, so the row
     * only opens the right page.
     */
    fun lockScreenPermissionIntent(ctx: Context): Intent? {
        val pm = ctx.packageManager
        val candidates = listOf(
            Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                .putExtra("extra_pkgname", ctx.packageName),
            Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.AppPermissionsEditorActivity")
                .putExtra("extra_pkgname", ctx.packageName),
            Intent().setClassName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity")
                .putExtra("packagename", ctx.packageName),
            Intent().setClassName("com.coloros.safecenter", "com.coloros.safecenter.permission.floatwindow.FloatWindowListActivity"),
            Intent().setClassName("com.oplus.safecenter", "com.oplus.safecenter.permission.floatwindow.FloatWindowListActivity")
        )
        return candidates.map { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            .firstOrNull { runCatching { pm.resolveActivity(it, 0) != null }.getOrDefault(false) }
    }

    /** Phone makers with their own autostart / background-launch screen, and where it lives. */
    private val autostartComponents = listOf(
        "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
        "com.oplus.safecenter" to "com.oplus.safecenter.permission.startup.StartupAppListActivity",
        "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
        "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
        "com.hihonor.systemmanager" to "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
        "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
        "com.asus.mobilemanager" to "com.asus.mobilemanager.autostart.AutoStartActivity",
        "com.letv.android.letvsafe" to "com.letv.android.letvsafe.AutobootManageActivity"
    )

    fun autostartIntent(ctx: Context): Intent? {
        val pm = ctx.packageManager
        return autostartComponents.asSequence()
            .map { (p, c) -> Intent().setComponent(ComponentName(p, c)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            .firstOrNull { runCatching { pm.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY) != null }.getOrDefault(false) }
    }

    fun openBackgroundData(ctx: Context) {
        val i = Intent(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(i) }.onFailure {
            runCatching {
                ctx.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}

/**
 * The incoming-call setup checklist. [onDone] null = opened from Settings (back arrow);
 * otherwise it's the one-time screen after an update, with Done and Later.
 */
@Composable
fun IncomingCallSetupScreen(settings: AppSettings, actions: AppActions?, onDone: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val c = Abs.colors
    var tick by remember { mutableIntStateOf(0) }
    var autostartTapped by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }

    val notif = remember(tick) { IncomingCallSetup.notificationsOk(ctx) }
    val battery = remember(tick) { IncomingCallSetup.batteryOk(ctx) }
    val data = remember(tick) { IncomingCallSetup.backgroundDataOk(ctx) }
    val full = remember(tick) { IncomingCallSetup.fullScreenOk(ctx) }
    val alert = remember(tick) { IncomingCallSetup.callAlertOk(ctx) }
    val bg = settings.backgroundOperation
    val autostart = remember { IncomingCallSetup.autostartIntent(ctx) }
    val lockPerm = remember { IncomingCallSetup.lockScreenPermissionIntent(ctx) }
    var lockTapped by remember { mutableStateOf(false) }
    val done = listOf(notif, battery, data, full, alert, bg).count { it }
    val total = 6

    Column(
        Modifier.fillMaxSize().background(c.background)
            .then(if (onDone != null) Modifier.statusBarsPadding() else Modifier)
    ) {
        if (onDone == null && actions != null) {
            TopActions(start = { IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { actions.back() } }, end = {})
        } else Spacer(Modifier.height(24.dp))
        LazyColumn(Modifier.weight(1f), contentPadding = if (onDone == null) RouteBottomPadding else androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
            item {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    val pulse by animateFloatAsState(if (done == total) 1.08f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "setupIcon")
                    Box(
                        Modifier.size(72.dp).scale(pulse).clip(CircleShape).background(c.call.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.PhoneInTalk, null, tint = c.call, modifier = Modifier.size(36.dp)) }
                }
            }
            item { LargeTitle("Never miss a call", "$done of $total ready") }
            item {
                Text(
                    "Android may stop apps in the background to save battery. Allow these so incoming calls ring even when Abs Phone is closed.",
                    style = MaterialTheme.typography.bodyMedium, color = c.textSecondary,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                )
                Spacer(Modifier.height(14.dp))
            }
            item {
                GroupCard {
                    SetupRow(Icons.Rounded.Notifications, "Notifications", "Incoming calls alert you", notif) {
                        if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                            !AppPreferences.wasPermissionAsked("setup_" + Manifest.permission.POST_NOTIFICATIONS)
                        ) {
                            AppPreferences.markPermissionsAsked(listOf("setup_" + Manifest.permission.POST_NOTIFICATIONS))
                            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else openNotificationSettings(ctx)
                    }
                    InsetDivider(70.dp)
                    SetupRow(Icons.Rounded.BatteryChargingFull, "No battery restriction", "Android won't stop the app to save battery", battery) {
                        requestBatteryExemption(ctx)
                    }
                    InsetDivider(70.dp)
                    SetupRow(Icons.Rounded.DataUsage, "Background data", "Stays connected with Data Saver on", data) {
                        IncomingCallSetup.openBackgroundData(ctx)
                    }
                    InsetDivider(70.dp)
                    SetupRow(Icons.Rounded.NotificationsActive, "Full-screen calls", "Calls show over the lock screen", full) {
                        openFullScreenSettings(ctx)
                    }
                    InsetDivider(70.dp)
                    SetupRow(Icons.Rounded.NotificationsActive, "Call pop-up", "Incoming calls pop up and ring, not silent", alert) {
                        IncomingCallSetup.openCallChannel(ctx)
                    }
                    if (lockPerm != null) {
                        InsetDivider(70.dp)
                        SetupRow(
                            Icons.Rounded.PhoneInTalk, "Show on lock screen",
                            "Allow \"Show on lock screen\" and \"Pop-up windows in background\"",
                            ok = lockTapped, actionLabel = if (lockTapped) "Open" else "Allow", showCheck = false
                        ) {
                            lockTapped = true
                            runCatching { ctx.startActivity(lockPerm) }
                        }
                    }
                    InsetDivider(70.dp)
                    SetupRow(Icons.Rounded.CloudSync, "Stay connected", "Keeps a silent connection for incoming calls", bg) {
                        SipManager.setBackgroundOperation(true); tick++
                    }
                    if (autostart != null) {
                        InsetDivider(70.dp)
                        SetupRow(
                            Icons.Rounded.RocketLaunch, "Autostart", "Turn on Abs Phone in your phone's autostart list",
                            ok = autostartTapped, actionLabel = if (autostartTapped) "Open" else "Allow", showCheck = false
                        ) {
                            autostartTapped = true
                            runCatching { ctx.startActivity(autostart) }
                        }
                    }
                }
            }
            item {
                Text(
                    "A force-stopped app can't receive calls until it's opened again. You can change all of this later in Settings › Background & incoming calls.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                )
            }
        }
        if (onDone != null) {
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDone) { Text("Later") }
                Spacer(Modifier.weight(1f))
                PillButton(if (done == total) "Done" else "Continue", onClick = onDone)
            }
        }
    }
}

@Composable
private fun SetupRow(
    icon: ImageVector, title: String, subtitle: String, ok: Boolean,
    actionLabel: String = "Allow", showCheck: Boolean = true, onClick: () -> Unit
) {
    val c = Abs.colors
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        Icon(icon, null, tint = if (ok) c.call else c.accent, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(26.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        Spacer(Modifier.width(8.dp))
        if (ok && showCheck) {
            AnimatedVisibility(visible = true, enter = fadeIn() + scaleIn(initialScale = 0.6f)) {
                Icon(Icons.Rounded.CheckCircle, "Allowed", tint = c.call, modifier = Modifier.size(26.dp))
            }
        } else {
            PillButton(actionLabel, filled = !ok, onClick = onClick)
        }
    }
}

/** The donate reminder: once every 45 app opens (v3.4.3; no longer on every update). */
object DonateReminder {
    const val EVERY_OPENS = 45L

    @Suppress("UNUSED_PARAMETER")
    fun shouldShow(versionCode: Int): Boolean {
        val opens = AppPreferences.appOpenCount()
        return opens - AppPreferences.donateShownAtOpen() >= EVERY_OPENS
    }
}

@Composable
fun DonateReminderDialog(onDonate: () -> Unit, onLater: () -> Unit) {
    val c = Abs.colors
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onLater,
        icon = { Icon(androidx.compose.material.icons.Icons.Rounded.Favorite, null, tint = c.end) },
        title = { Text("Enjoying Abs Phone?") },
        text = {
            Text("Abs Phone is free for everyone, with no ads. If it helps you, a small donation keeps it going. Thank you!")
        },
        confirmButton = { TextButton(onClick = onDonate) { Text("Donate") } },
        dismissButton = { TextButton(onClick = onLater) { Text("Later") } },
        containerColor = c.surface, shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp)
    )
}

@Composable
internal fun LaunchOnce(key: Any, block: () -> Unit) { LaunchedEffect(key) { block() } }
