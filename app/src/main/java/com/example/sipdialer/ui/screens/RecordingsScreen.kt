package com.example.sipdialer.ui.screens

import android.content.Intent
import android.media.MediaPlayer
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.sipdialer.data.contacts.ContactsRepository
import com.example.sipdialer.sip.RecordingItem
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.sip.SipUiState
import com.example.sipdialer.ui.components.Haptic
import com.example.sipdialer.ui.components.rememberHaptics
import com.example.sipdialer.ui.components.EmptyState
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.InsetDivider
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.components.SwitchRow
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.theme.Abs
import kotlinx.coroutines.delay
import java.io.File

private enum class PlayState { Stopped, Playing, Paused }

@Composable
fun RecordingsScreen(ui: SipUiState, actions: AppActions) {
    val haptics = rememberHaptics()
    val ctx = LocalContext.current
    val c = Abs.colors
    val player = remember { arrayOfNulls<MediaPlayer>(1) }
    var current by remember { mutableStateOf<String?>(null) }
    var playState by remember { mutableStateOf(PlayState.Stopped) }
    var progress by remember { mutableFloatStateOf(0f) }
    var toDelete by remember { mutableStateOf<RecordingItem?>(null) }
    val contacts by ContactsRepository.contacts.collectAsState()

    fun stop() {
        player[0]?.let { runCatching { it.stop() }; it.release() }
        player[0] = null; current = null; playState = PlayState.Stopped; progress = 0f
    }

    fun play(item: RecordingItem) {
        if (current == item.path && playState == PlayState.Paused) {
            player[0]?.start(); playState = PlayState.Playing; return
        }
        stop()
        if (!File(item.path).exists()) {
            actions.showMessage("This recording no longer exists"); SipManager.refreshRecordings(); return
        }
        val mp = MediaPlayer()
        val ok = runCatching {
            mp.setDataSource(item.path)
            mp.setOnCompletionListener { stop() }
            mp.setOnErrorListener { _, _, _ -> actions.showMessage("Playback error"); stop(); true }
            mp.prepare(); mp.start()
        }.isSuccess
        if (!ok) { mp.release(); actions.showMessage("Can't play this recording"); return }
        player[0] = mp; current = item.path; playState = PlayState.Playing
    }

    fun pause() { player[0]?.let { if (it.isPlaying) it.pause() }; playState = PlayState.Paused }

    fun share(item: RecordingItem) {
        val f = File(item.path)
        if (!f.exists()) { actions.showMessage("This recording no longer exists"); return }
        runCatching {
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
            val send = Intent(Intent.ACTION_SEND).setType("audio/wav").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(send, "Share recording").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { actions.showMessage("Couldn't share the recording") }
    }

    LaunchedEffect(Unit) { SipManager.refreshRecordings() }
    LaunchedEffect(current, playState) {
        while (playState == PlayState.Playing) {
            val mp = player[0] ?: break
            progress = runCatching { if (mp.duration > 0) mp.currentPosition / mp.duration.toFloat() else 0f }.getOrDefault(0f)
            delay(250)
        }
    }
    DisposableEffect(Unit) { onDispose { stop() } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = com.example.sipdialer.ui.components.RouteBottomPadding) {
        item { TopActions(start = { IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { actions.back() } }, end = {}) }
        item {
            val total = ui.recordings.sumOf { it.sizeBytes }
            LargeTitle("Recordings", "${ui.recordings.size} saved · ${Formatter.formatShortFileSize(ctx, total)}")
        }
        item {
            Text(
                "Tap REC on the call screen, or turn on Auto record in Settings › Call recording. A REC indicator shows while a call is recorded. Recording laws vary, so let the other person know when required.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                modifier = Modifier.padding(start = 30.dp, end = 30.dp, bottom = 16.dp)
            )
        }
        if (ui.recordings.isEmpty()) {
            item { EmptyState(Icons.Rounded.LibraryMusic, "No recordings yet", "Tap REC during a call, or turn on Auto record. Recordings are saved privately on this phone and appear here.") }
        } else {
            item {
                GroupCard {
                    ui.recordings.forEachIndexed { i, r ->
                        val name = remember(r.party, contacts) { ContactsRepository.findByNumber(r.party)?.name ?: r.party }
                        val isCurrent = current == r.path
                        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(46.dp).clip(CircleShape).background(c.accent.copy(alpha = 0.14f))
                                        .clickable { haptics(Haptic.Tap); if (isCurrent && playState == PlayState.Playing) pause() else play(r) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        if (isCurrent && playState == PlayState.Playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        if (isCurrent && playState == PlayState.Playing) "Pause" else "Play", tint = c.accent
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(name, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${dayLabel(r.modifiedMs)}, ${timeLabel(r.modifiedMs)} · ${Formatter.formatShortFileSize(ctx, r.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1
                                    )
                                }
                                if (isCurrent) IconAction(Icons.Rounded.Stop, "Stop", tint = c.textSecondary) { stop() }
                                IconAction(Icons.Rounded.Share, "Share", tint = c.textSecondary) { share(r) }
                                IconAction(Icons.Rounded.Delete, "Delete", tint = c.end) { toDelete = r }
                            }
                            if (isCurrent) {
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth().padding(start = 60.dp, end = 14.dp).height(4.dp).clip(RoundedCornerShape(50)),
                                    color = c.accent, trackColor = c.divider
                                )
                            }
                        }
                        if (i < ui.recordings.lastIndex) InsetDivider(start = 76.dp)
                    }
                }
            }
        }
    }

    toDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete recording?") },
            text = { Text("This recording will be permanently deleted from this phone.") },
            confirmButton = {
                TextButton(onClick = {
                    if (current == r.path) stop()
                    SipManager.deleteRecording(r.path); toDelete = null
                }) { Text("Delete", color = c.end) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
            containerColor = c.surface, shape = RoundedCornerShape(28.dp)
        )
    }
}
