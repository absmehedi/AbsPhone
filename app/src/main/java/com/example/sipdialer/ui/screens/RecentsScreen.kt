package com.example.sipdialer.ui.screens

import androidx.compose.material.icons.rounded.GraphicEq
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import com.example.sipdialer.data.contacts.Contact
import com.example.sipdialer.data.contacts.ContactsRepository
import com.example.sipdialer.sip.CallHistoryItem
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.sip.SipUiState
import com.example.sipdialer.ui.components.Haptic
import com.example.sipdialer.ui.components.rememberHaptics
import com.example.sipdialer.ui.components.Avatar
import com.example.sipdialer.ui.components.ContentBottomPadding
import com.example.sipdialer.ui.components.EmptyState
import com.example.sipdialer.ui.components.FilterChips
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.InsetDivider
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.components.SettingsRow
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.components.formatDuration
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.navigation.Route
import com.example.sipdialer.ui.theme.Abs
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

fun dayLabel(ms: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = ms }
    fun sameDay(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    if (sameDay(now, then)) return "Today"
    now.add(Calendar.DAY_OF_YEAR, -1)
    if (sameDay(now, then)) return "Yesterday"
    return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))
}

fun timeLabel(ms: Long): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))

fun contactFor(item: CallHistoryItem): Contact? = ContactsRepository.findByNumber(item.number)

@Composable
fun DirectionIcon(item: CallHistoryItem, size: Int = 16) {
    val c = Abs.colors
    val (icon, tint) = when {
        item.missed -> Icons.AutoMirrored.Rounded.CallMissed to c.missed
        item.declined -> Icons.Rounded.CallEnd to c.missed
        item.outgoing -> Icons.AutoMirrored.Rounded.CallMade to c.call
        else -> Icons.AutoMirrored.Rounded.CallReceived to c.call
    }
    Icon(icon, null, tint = tint, modifier = Modifier.size(size.dp))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentsScreen(ui: SipUiState, actions: AppActions) {
    var filter by rememberSaveable { mutableStateOf(0) }
    val selected = remember { mutableStateListOf<String>() }
    var confirmDelete by remember { mutableStateOf(false) }
    var exportDialog by remember { mutableStateOf(false) }
    val contacts by ContactsRepository.contacts.collectAsState()
    val selecting = selected.isNotEmpty()
    val c = Abs.colors

    val list = remember(ui.callHistory, filter) {
        ui.callHistory.filter {
            when (filter) {
                1 -> it.missed
                2 -> !it.outgoing && !it.missed
                3 -> it.outgoing
                else -> true
            }
        }
    }
    val names = remember(list, contacts) { list.associate { it.id to contactFor(it) } }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val collapse by com.example.sipdialer.ui.components.rememberTitleCollapse(listState)
    Column(Modifier.fillMaxSize()) {
        AnimatedContent(selecting, label = "recentsTop") { sel ->
            if (sel) {
                TopActions(
                    start = {
                        IconAction(Icons.Rounded.Close, "Cancel") { selected.clear() }
                        Text("${selected.size} selected", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    },
                    end = {
                        TextButton(onClick = {
                            if (selected.size == list.size) selected.clear() else { selected.clear(); selected.addAll(list.map { it.id }) }
                        }) { Text(if (selected.size == list.size) "None" else "All") }
                        IconAction(Icons.Rounded.Delete, "Delete", tint = c.end) { confirmDelete = true }
                    }
                )
            } else {
                TopActions(title = "Recents", titleAlpha = collapse, end = {
                    IconAction(Icons.Rounded.IosShare, "Export call history") { exportDialog = true }
                    IconAction(Icons.Rounded.Settings, "Settings") { actions.navigate(Route.Settings) }
                })
            }
        }
        // Grouping by day is done once per list change, not on every recomposition.
        val groups = remember(list) { list.groupBy { dayLabel(it.timestampMs) } }
        // v3.4.2: swipe left / right anywhere on the list to move between All, Missed, Incoming and Outgoing.
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val swipe = remember { androidx.compose.animation.core.Animatable(0f) }
        val haptics = rememberHaptics()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val threshold = with(density) { 72.dp.toPx() }
        val swipeMod = Modifier.pointerInput(selecting) {
            if (selecting) return@pointerInput
            var total = 0f
            detectHorizontalDragGestures(
                onDragStart = { total = 0f },
                onDragCancel = { scope.launch { swipe.animateTo(0f, androidx.compose.animation.core.spring()) } },
                onDragEnd = {
                    val next = when {
                        total < -threshold && filter < 3 -> filter + 1
                        total > threshold && filter > 0 -> filter - 1
                        else -> filter
                    }
                    scope.launch {
                        if (next != filter) {
                            val dir = if (next > filter) -1f else 1f
                            haptics(Haptic.Tap)
                            filter = next
                            // New tab's cards slide in from the side the finger came from.
                            swipe.snapTo(-dir * size.width * 0.35f)
                        }
                        swipe.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 420f))
                    }
                }
            ) { change, dx ->
                change.consume()
                total += dx
                // Follows the finger with resistance at the first and last tab.
                val edge = (total > 0 && filter == 0) || (total < 0 && filter == 3)
                scope.launch { swipe.snapTo(total * if (edge) 0.15f else 0.45f) }
            }
        }
        val slide = Modifier.graphicsLayer {
            translationX = swipe.value
            alpha = 1f - (kotlin.math.abs(swipe.value) / (size.width.coerceAtLeast(1f))).coerceIn(0f, 0.6f)
        }
        LazyColumn(Modifier.fillMaxSize().then(swipeMod), state = listState, contentPadding = ContentBottomPadding) {
            item { LargeTitle("Recents", collapsing = true) }
            item {
                FilterChips(listOf("All", "Missed", "Incoming", "Outgoing"), filter, { filter = it; selected.clear() })
                Spacer(Modifier.height(10.dp))
            }
            if (list.isEmpty()) {
                item {
                    Box(slide) { EmptyState(
                        Icons.Rounded.History,
                        if (ui.callHistory.isEmpty()) "No recent calls" else "Nothing here",
                        if (ui.callHistory.isEmpty()) "Calls you make and receive will appear here." else "No calls match this filter."
                    ) }
                }
            } else {
                groups.forEach { (day, items) ->
                    item(key = "h_$day") {
                        Text(
                            day, style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
                            modifier = Modifier.animateItem().then(slide).padding(start = 30.dp, top = 14.dp, bottom = 8.dp)
                        )
                    }
                    item(key = "g_$day") {
                        // Cards slide and fade when calls are deleted or a filter changes.
                        GroupCard(Modifier.animateItem().then(slide)) {
                            items.forEachIndexed { i, item ->
                                val contact = names[item.id]
                                RecentRow(
                                    item = item,
                                    title = contact?.name ?: item.displayName ?: item.number,
                                    photo = contact?.photoUri,
                                    selecting = selecting,
                                    checked = item.id in selected,
                                    onClick = {
                                        if (selecting) {
                                            if (item.id in selected) selected.remove(item.id) else selected.add(item.id)
                                        } else actions.navigate(Route.CallDetail(item))
                                    },
                                    onLongClick = { if (item.id !in selected) selected.add(item.id) },
                                    onCall = { actions.call(item.number.ifBlank { item.uri }) }
                                )
                                if (i < items.lastIndex) InsetDivider(start = 78.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (exportDialog) HistoryExportDialog(ui, actions) { exportDialog = false }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${selected.size} call${if (selected.size == 1) "" else "s"}?") },
            text = { Text("They will be removed from your call history.") },
            confirmButton = {
                TextButton(onClick = {
                    SipManager.deleteHistory(selected.toList()); selected.clear(); confirmDelete = false
                }) { Text("Delete", color = c.end) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
            containerColor = c.surface, shape = RoundedCornerShape(28.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentRow(
    item: CallHistoryItem,
    title: String,
    photo: String?,
    selecting: Boolean,
    checked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCall: () -> Unit
) {
    val haptics = rememberHaptics()
    val c = Abs.colors
    val bg by animateColorAsState(if (checked) c.accent.copy(alpha = 0.10f) else Color.Transparent, label = "sel")
    Row(
        Modifier.fillMaxWidth().background(bg).combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selecting) {
            Icon(
                if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                tint = if (checked) c.accent else c.textSecondary, modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(10.dp))
        }
        Avatar(title, photo, 46.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.bodyLarge,
                color = if (item.missed) c.missed else c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                DirectionIcon(item, 15)
                Spacer(Modifier.width(5.dp))
                val sub = buildString {
                    if (title != item.number) append(item.number).append(" · ")
                    append(timeLabel(item.timestampMs))
                    if (item.durationSec > 0) append(" · ").append(formatDuration(item.durationSec))
                }
                Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (!selecting) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).combinedClickable(onClick = { haptics(Haptic.Confirm); onCall() }),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.Call, "Call", tint = c.call, modifier = Modifier.size(22.dp)) }
        }
    }
}

@Composable
fun CallDetailScreen(item: CallHistoryItem, ui: SipUiState, actions: AppActions) {
    val c = Abs.colors
    val contacts by ContactsRepository.contacts.collectAsState()
    val contact = remember(item, contacts) { contactFor(item) }
    val title = contact?.name ?: item.displayName ?: item.number
    val related = remember(ui.callHistory, item) {
        ui.callHistory.filter { it.number == item.number || it.uri == item.uri }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = com.example.sipdialer.ui.components.RouteBottomPadding) {
        item {
            val blocking by com.example.sipdialer.data.blocking.CallBlocker.state.collectAsState()
            val blocked = remember(blocking, item) { com.example.sipdialer.data.blocking.CallBlocker.isBlockedNumber(item.number) }
            TopActions(start = { IconAction(Icons.Rounded.Close, "Back") { actions.back() } }, end = {
                IconAction(Icons.Rounded.Block, if (blocked) "Unblock number" else "Block number", tint = if (blocked) c.end else c.textPrimary) {
                    if (blocked) { com.example.sipdialer.data.blocking.CallBlocker.unblock(item.number); actions.showMessage("Number unblocked") }
                    else { com.example.sipdialer.data.blocking.CallBlocker.block(item.number); actions.showMessage("Number blocked") }
                }
            })
        }
        item { ProfileHeader(title, contact?.photoUri, if (title != item.number) item.number else null) }
        item {
            ActionStrip(
                listOf(
                    Triple(Icons.Rounded.Call, "Call") { actions.call(item.number.ifBlank { item.uri }) },
                    Triple(Icons.Rounded.ContentCopy, "Copy") { actions.copy(item.number) },
                    if (contact == null) Triple(Icons.Rounded.PersonAdd, "Add") { actions.addToContacts(item.number) }
                    else Triple(Icons.Rounded.PersonAdd, "Contact") { actions.navigate(Route.ContactDetail(contact)) },
                    Triple(Icons.Rounded.Delete, "Delete") { SipManager.deleteHistory(listOf(item.id)); actions.back() }
                )
            )
        }
        item {
            Text(
                "Call history", style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
                modifier = Modifier.padding(start = 30.dp, top = 20.dp, bottom = 8.dp)
            )
            GroupCard {
                related.forEachIndexed { i, r ->
                    HistoryLine(r)
                    if (i < related.lastIndex) InsetDivider()
                }
                if (related.isEmpty()) SettingsRow(title = "No other calls")
            }
        }
        numberRecordingsItem(listOf(item.number), ui, actions)
    }
}

/** Recordings of calls with any of [numbers], shown on the contact and call detail pages. */
fun androidx.compose.foundation.lazy.LazyListScope.numberRecordingsItem(numbers: List<String>, ui: SipUiState, actions: AppActions) {
    val recs = ui.recordings.filter { r ->
        numbers.any { n -> n.isNotBlank() && (com.example.sipdialer.data.contacts.PhoneNumbers.same(n, r.party) || (n.count { it.isDigit() } >= 6 && r.party.endsWith(n.filter { it.isDigit() }.takeLast(9)))) }
    }
    if (recs.isEmpty()) return
    item(key = "number_recordings") {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val c = Abs.colors
        Text(
            "Recordings", style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
            modifier = Modifier.padding(start = 30.dp, top = 22.dp, bottom = 8.dp)
        )
        GroupCard {
            recs.take(10).forEachIndexed { i, r ->
                SettingsRow(
                    "${dayLabel(r.modifiedMs)}, ${timeLabel(r.modifiedMs)}",
                    android.text.format.Formatter.formatShortFileSize(ctx, r.sizeBytes),
                    androidx.compose.material.icons.Icons.Rounded.GraphicEq,
                    showChevron = true, onClick = { actions.navigate(Route.Recordings) }
                )
                if (i < recs.take(10).lastIndex) InsetDivider(70.dp)
            }
        }
    }
}

@Composable
fun HistoryLine(r: CallHistoryItem) {
    val c = Abs.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
        DirectionIcon(r, 18)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val kind = when {
                r.missed -> "Missed call"
                r.declined -> "Declined"
                r.outgoing -> "Outgoing call"
                else -> "Incoming call"
            }
            Text(kind, style = MaterialTheme.typography.bodyMedium, color = if (r.missed) c.missed else c.textPrimary)
            Text(
                "${dayLabel(r.timestampMs)}, ${timeLabel(r.timestampMs)}",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary
            )
        }
        if (r.durationSec > 0) Text(formatDuration(r.durationSec), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        else if (!r.missed) Text(DateUtils.formatElapsedTime(0), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    }
}
