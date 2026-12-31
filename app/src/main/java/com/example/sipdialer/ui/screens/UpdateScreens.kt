package com.example.sipdialer.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.material3.LinearProgressIndicator
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.sipdialer.update.InstallState
import com.example.sipdialer.update.UpdateInstaller
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.sipdialer.ui.components.PillButton
import com.example.sipdialer.ui.theme.Abs
import com.example.sipdialer.update.UpdateChecker
import com.example.sipdialer.update.UpdateInfo

private fun openDownload(ctx: Context, url: String) {
    runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        runCatching {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(UpdateChecker.RELEASES_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

/** Download progress and errors for the in-app update, shared by the screen and the dialog. */
@Composable
private fun InstallProgress(state: InstallState, info: UpdateInfo) {
    val c = Abs.colors
    val ctx = LocalContext.current
    when (state) {
        is InstallState.Downloading -> Column(Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(16.dp))
            if (state.progress == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.call)
            else LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth(), color = c.call)
            Spacer(Modifier.height(8.dp))
            Text(
                if (state.progress == null) "Downloading…" else "Downloading… ${(state.progress * 100).toInt()}%",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary
            )
        }
        is InstallState.Ready -> {
            if (!UpdateInstaller.canInstall(ctx)) Text(
                "Allow Abs Phone to install updates, then tap Install again.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 12.dp)
            )
        }
        is InstallState.Failed -> Column {
            Text(state.message, style = MaterialTheme.typography.bodySmall, color = c.end, modifier = Modifier.padding(top = 12.dp))
            TextButton(onClick = { openDownload(ctx, info.apkUrl) }) { Text("Download in browser instead") }
        }
        InstallState.Idle -> Unit
    }
}

private fun buttonLabel(state: InstallState): String = when (state) {
    is InstallState.Downloading -> "Downloading…"
    is InstallState.Ready -> "Install"
    is InstallState.Failed -> "Try again"
    InstallState.Idle -> "Update now"
}

/** Shown instead of the app when this version is below the minimum the server allows. */
@Composable
fun ForceUpdateScreen(info: UpdateInfo) {
    val c = Abs.colors
    val ctx = LocalContext.current
    val install by UpdateInstaller.state.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize().background(c.background).systemBarsPadding().padding(32.dp)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(88.dp).clip(RoundedCornerShape(28.dp)).background(c.call), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SystemUpdate, null, tint = Color.White, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(28.dp))
            Text("Update required", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                "This version of Abs Phone is no longer supported. Install version ${info.latestName} to keep making calls.",
                style = MaterialTheme.typography.bodyLarge, color = c.textSecondary, textAlign = TextAlign.Center
            )
            if (info.changelog.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(info.changelog, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center)
            }
            InstallProgress(install, info)
        }
        PillButton(
            buttonLabel(install), Modifier.fillMaxWidth().align(Alignment.BottomCenter), color = c.call,
            enabled = install !is InstallState.Downloading
        ) { UpdateInstaller.start(ctx, info) }
    }
}

@Composable
fun OptionalUpdateDialog(info: UpdateInfo) {
    val c = Abs.colors
    val ctx = LocalContext.current
    val install by UpdateInstaller.state.collectAsStateWithLifecycle()
    AlertDialog(
        onDismissRequest = { if (install !is InstallState.Downloading) UpdateChecker.dismissOptional() },
        title = { Text("Update available") },
        text = {
            Column {
                Text("Abs Phone ${info.latestName} is ready.")
                if (info.changelog.isNotBlank()) { Spacer(Modifier.height(10.dp)); Text(info.changelog) }
                InstallProgress(install, info)
            }
        },
        confirmButton = {
            TextButton(onClick = { UpdateInstaller.start(ctx, info) }, enabled = install !is InstallState.Downloading) { Text(buttonLabel(install)) }
        },
        dismissButton = {
            TextButton(onClick = { UpdateInstaller.cancel(); UpdateChecker.dismissOptional() }) {
                Text(if (install is InstallState.Downloading) "Cancel" else "Later")
            }
        },
        containerColor = c.surface, shape = RoundedCornerShape(28.dp)
    )
}
