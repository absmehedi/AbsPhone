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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

/** Shown instead of the app when this version is below the minimum the server allows. */
@Composable
fun ForceUpdateScreen(info: UpdateInfo) {
    val c = Abs.colors
    val ctx = LocalContext.current
    Box(Modifier.fillMaxSize().background(c.background).systemBarsPadding().padding(32.dp)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(88.dp).clip(RoundedCornerShape(28.dp)).background(c.call), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.SystemUpdate, null, tint = Color.White, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(28.dp))
            Text("Update required", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                "This version of Abs Phone is no longer supported. Install version ${info.latestName} to keep making calls." +
                    if (info.changelog.isNotBlank()) "\n\n${info.changelog}" else "",
                style = MaterialTheme.typography.bodyLarge, color = c.textSecondary, textAlign = TextAlign.Center
            )
        }
        PillButton("Download update", Modifier.fillMaxWidth().align(Alignment.BottomCenter), color = c.call) {
            openDownload(ctx, info.apkUrl)
        }
    }
}

@Composable
fun OptionalUpdateDialog(info: UpdateInfo) {
    val c = Abs.colors
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = { UpdateChecker.dismissOptional() },
        title = { Text("Update available") },
        text = {
            Text("Abs Phone ${info.latestName} is ready." + if (info.changelog.isNotBlank()) "\n\n${info.changelog}" else "")
        },
        confirmButton = {
            TextButton(onClick = { openDownload(ctx, info.apkUrl); UpdateChecker.dismissOptional() }) { Text("Update") }
        },
        dismissButton = { TextButton(onClick = { UpdateChecker.dismissOptional() }) { Text("Later") } },
        containerColor = c.surface, shape = RoundedCornerShape(28.dp)
    )
}
