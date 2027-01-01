package com.example.sipdialer.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.sipdialer.data.contacts.ContactsRepository
import com.example.sipdialer.data.contacts.PhoneNumbers
import com.example.sipdialer.sip.SipUiState
import com.example.sipdialer.ui.components.Haptic
import com.example.sipdialer.ui.components.rememberHaptics
import com.example.sipdialer.ui.components.Avatar
import com.example.sipdialer.ui.components.ContentBottomPadding
import com.example.sipdialer.ui.components.EmptyState
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.InsetDivider
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.navigation.Route
import com.example.sipdialer.ui.theme.Abs
import kotlinx.coroutines.delay

private fun looksDialable(q: String) = q.isNotEmpty() && q.all { it.isDigit() || it in "+*#-() " } && q.any { it.isDigit() }
private fun looksSip(q: String) = q.startsWith("sip:", true) || q.startsWith("sips:", true) ||
    (q.contains('@') && q.substringAfter('@').contains('.') && !q.contains(' '))

/** Searches contacts, call history and numbers locally on the device. */
@Composable
fun SearchScreen(ui: SipUiState, actions: AppActions, active: Boolean) {
    val haptics = rememberHaptics()
    val c = Abs.colors
    var query by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val contacts by ContactsRepository.contacts.collectAsState()
    val topPad by animateDpAsState(if (focused || query.isNotEmpty()) 8.dp else 0.dp, label = "searchFocus")

    LaunchedEffect(active) { if (active) { delay(250); runCatching { focus.requestFocus() } } }

    val q = query.trim()
    val contactHits = remember(q, contacts) { ContactsRepository.search(q, 30) }
    val recentHits = remember(q, ui.callHistory, contacts) {
        if (q.isEmpty()) emptyList() else {
            val qd = PhoneNumbers.digits(q)
            ui.callHistory.filter { h ->
                val name = ContactsRepository.findByNumber(h.number)?.name ?: h.displayName.orEmpty()
                name.contains(q, true) || h.uri.contains(q, true) ||
                    (qd.length >= 2 && PhoneNumbers.digits(h.number).contains(qd))
            }.distinctBy { it.number }.take(20)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(56.dp))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = ContentBottomPadding) {
            item { LargeTitle("Search") }
            item {
                SearchPill(
                    query, { query = it }, "Contacts, numbers, SIP addresses",
                    modifier = Modifier.padding(top = topPad),
                    focusModifier = Modifier.focusRequester(focus).onFocusChanged { focused = it.isFocused }
                )
            }
            if (q.isEmpty()) {
                item {
                    EmptyState(Icons.Rounded.Search, "Search Abs Phone", "Find contacts, recent calls and numbers, or type a SIP address to call it.")
                }
                return@LazyColumn
            }
            // ---------------- direct dial
            if (looksDialable(q) || looksSip(q)) {
                item { SectionHeader(if (looksSip(q)) "SIP address" else "Numbers") }
                item {
                    GroupCard {
                        ResultRow(
                            icon = if (looksSip(q)) Icons.Rounded.Language else Icons.Rounded.Dialpad,
                            title = "Call $q", subtitle = if (looksSip(q)) "SIP destination" else "Dial this number"
                        ) { actions.call(q) }
                    }
                }
            }
            if (contactHits.isNotEmpty()) {
                item { SectionHeader("Contacts") }
                item {
                    GroupCard {
                        contactHits.forEachIndexed { i, ct ->
                            val qd = PhoneNumbers.digits(q)
                            val matchedNumber = ct.numbers.firstOrNull { qd.length >= 2 && PhoneNumbers.digits(it).contains(qd) }
                            ContactRow(ct, actions, subtitle = matchedNumber ?: ct.primaryNumber, highlight = q)
                            if (i < contactHits.lastIndex) InsetDivider(start = 78.dp)
                        }
                    }
                }
            }
            if (recentHits.isNotEmpty()) {
                item { SectionHeader("Recent calls") }
                item {
                    GroupCard {
                        recentHits.forEachIndexed { i, h ->
                            val ct = ContactsRepository.findByNumber(h.number)
                            val title = ct?.name ?: h.displayName ?: h.number
                            Row(
                                Modifier.fillMaxWidth().clickable { actions.navigate(Route.CallDetail(h)) }
                                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Avatar(title, ct?.photoUri, 46.dp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(highlightMatch(title, q, c.accent), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        DirectionIcon(h, 14); Spacer(Modifier.width(4.dp))
                                        Text(highlightMatch("${h.number} · ${dayLabel(h.timestampMs)}", q, c.accent), style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1)
                                    }
                                }
                                Icon(Icons.Rounded.Call, "Call", tint = c.call, modifier = Modifier.size(22.dp).clickable { haptics(Haptic.Confirm); actions.call(h.number) })
                            }
                            if (i < recentHits.lastIndex) InsetDivider(start = 78.dp)
                        }
                    }
                }
            }
            if (contactHits.isEmpty() && recentHits.isEmpty() && !looksDialable(q) && !looksSip(q)) {
                item { EmptyState(Icons.Rounded.Search, "No results for \"$q\"", "Check the spelling, or search by number.") }
            }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelMedium, color = Abs.colors.textSecondary,
        modifier = Modifier.padding(start = 30.dp, top = 18.dp, bottom = 8.dp)
    )
}

@Composable
private fun ResultRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    val c = Abs.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.size(46.dp).clip(CircleShape).background(c.call.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = c.call, modifier = Modifier.size(24.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        Icon(Icons.Rounded.Call, null, tint = c.call, modifier = Modifier.size(22.dp))
    }
}
