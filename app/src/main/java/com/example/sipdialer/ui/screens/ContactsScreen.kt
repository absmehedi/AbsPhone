package com.example.sipdialer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContactPhone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.sp
import com.example.sipdialer.data.contacts.Contact
import com.example.sipdialer.data.contacts.ContactsRepository
import com.example.sipdialer.data.contacts.PhoneNumbers
import com.example.sipdialer.data.preferences.AppPreferences
import com.example.sipdialer.data.preferences.AppSettings
import com.example.sipdialer.sip.SipUiState
import com.example.sipdialer.ui.components.Haptic
import com.example.sipdialer.ui.components.rememberHaptics
import com.example.sipdialer.ui.components.Avatar
import com.example.sipdialer.ui.components.ContentBottomPadding
import com.example.sipdialer.ui.components.EmptyState
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.InsetDivider
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.components.PillButton
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.navigation.Route
import com.example.sipdialer.ui.theme.Abs
import kotlinx.coroutines.launch

private fun indexLetter(name: String): Char {
    val ch = name.trim().firstOrNull()?.uppercaseChar() ?: '#'
    return if (ch.isLetter()) ch else '#'
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ContactsScreen(hasPermission: Boolean, onRequest: () -> Unit, settings: AppSettings, actions: AppActions) {
    val c = Abs.colors
    val contacts by ContactsRepository.contacts.collectAsState()
    val loaded by ContactsRepository.loaded.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val collapse by com.example.sipdialer.ui.components.rememberTitleCollapse(listState)
    Column(Modifier.fillMaxSize()) {
        TopActions(title = "Contacts", titleAlpha = if (hasPermission) collapse else 0f, end = {
            IconAction(Icons.Rounded.PersonAdd, "New contact") { actions.addToContacts("") }
            IconAction(Icons.Rounded.Settings, "Settings") { actions.navigate(Route.Settings) }
        })
        if (!hasPermission) {
            LargeTitle("Contacts", collapsing = true)
            EmptyState(
                Icons.Rounded.ContactPhone, "Allow access to contacts",
                "Abs Phone shows your phone's contacts so you can call them over SIP. Nothing leaves your device.",
                action = { PillButton("Allow", onClick = onRequest) }
            )
            return@Column
        }

        val filtered = remember(contacts, query) {
            if (query.isBlank()) contacts else ContactsRepository.search(query, 500)
        }
        val favorites = remember(contacts, settings.favorites, query) {
            if (query.isNotBlank()) emptyList() else contacts.filter { it.key in settings.favorites }
        }
        val groups = remember(filtered) { filtered.groupBy { indexLetter(it.name) }.toSortedMap(compareBy { if (it == '#') '~' else it }) }

        // Index of the first list item of each letter, for the fast-scroll rail.
        val letterIndex = remember(groups, favorites) {
            val map = LinkedHashMap<Char, Int>()
            var i = 2 + if (favorites.isNotEmpty()) 2 else 0
            groups.forEach { (letter, items) -> map[letter] = i; i += 1 + 1 }
            map
        }

        Box(Modifier.fillMaxSize()) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = ContentBottomPadding) {
                item { LargeTitle("Contacts", if (loaded) "${contacts.size} contacts with phone numbers" else null, collapsing = true) }
                item { SearchPill(query, { query = it }, "Search contacts") }
                if (favorites.isNotEmpty()) {
                    item { Header("Favourites") }
                    item {
                        GroupCard {
                            favorites.forEachIndexed { i, ct ->
                                ContactRow(ct, actions)
                                if (i < favorites.lastIndex) InsetDivider(start = 78.dp)
                            }
                        }
                    }
                }
                if (filtered.isEmpty() && loaded) {
                    item {
                        EmptyState(
                            Icons.Rounded.Search,
                            if (contacts.isEmpty()) "No contacts" else "No results",
                            if (contacts.isEmpty()) "Contacts with phone numbers will appear here." else "Try a different name or number."
                        )
                    }
                }
                groups.forEach { (letter, items) ->
                    // The letter stays pinned under the title bar while its contacts scroll past.
                    stickyHeader(key = "h_$letter") { Header(letter.toString(), pinned = true) }
                    item(key = "g_$letter") {
                        GroupCard(Modifier.animateItem()) {
                            items.forEachIndexed { i, ct ->
                                ContactRow(ct, actions, highlight = query.takeIf { it.isNotBlank() })
                                if (i < items.lastIndex) InsetDivider(start = 78.dp)
                            }
                        }
                    }
                }
            }

            // ---------------- fast scroll rail (v3.4.3)
            // Touch and slide: the rail lights up, the letter under the finger grows, and a big
            // bubble shows that letter to the LEFT of the finger so it's never hidden under it.
            if (groups.size > 3 && query.isBlank()) {
                val letters = letterIndex.keys.toList()
                val haptics = rememberHaptics()
                var railHeight by remember { mutableIntStateOf(1) }
                var dragging by remember { mutableStateOf(false) }
                var touchY by remember { mutableFloatStateOf(0f) }
                var picked by remember { mutableStateOf<Char?>(null) }
                // The section at the top of the list, highlighted on the rail while scrolling normally.
                val visibleLetter by remember(letterIndex) {
                    androidx.compose.runtime.derivedStateOf {
                        val first = listState.firstVisibleItemIndex
                        letterIndex.entries.lastOrNull { it.value <= first }?.key
                    }
                }
                val active = if (dragging) picked else visibleLetter
                fun pick(y: Float) {
                    touchY = y.coerceIn(0f, railHeight.toFloat())
                    val idx = ((touchY / railHeight) * letters.size).toInt().coerceIn(0, letters.lastIndex)
                    val l = letters[idx]
                    if (l != picked) {
                        picked = l
                        haptics(Haptic.Selection)
                        letterIndex[l]?.let { scope.launch { listState.scrollToItem(it) } }
                    }
                }
                val railBg by androidx.compose.animation.animateColorAsState(
                    if (dragging) c.backgroundSecondary else androidx.compose.ui.graphics.Color.Transparent, label = "railBg"
                )
                Box(Modifier.align(Alignment.CenterEnd).padding(bottom = 90.dp)) {
                    Column(
                        Modifier.padding(end = 2.dp).width(24.dp)
                            .clip(RoundedCornerShape(50)).background(railBg)
                            .padding(vertical = 6.dp)
                            .onSizeChanged { railHeight = it.height.coerceAtLeast(1) }
                            .pointerInput(letters) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    down.consume()
                                    dragging = true
                                    picked = null
                                    pick(down.position.y)
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.firstOrNull() ?: break
                                        if (!ch.pressed) break
                                        ch.consume()
                                        pick(ch.position.y)
                                    }
                                    dragging = false
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        letters.forEach { l ->
                            val on = l == active
                            val scale by animateFloatAsState(
                                if (on && dragging) 1.55f else if (on) 1.2f else 1f,
                                androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 500f), label = "rail_$l"
                            )
                            Text(
                                l.toString(), fontSize = 10.sp,
                                color = if (on) c.accent else c.textSecondary,
                                fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(vertical = 1.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                            )
                        }
                    }
                }
                // The letter bubble, beside the finger.
                val density = androidx.compose.ui.platform.LocalDensity.current
                var boxH by remember { mutableIntStateOf(1) }
                Box(Modifier.fillMaxSize().onSizeChanged { boxH = it.height }) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = dragging && picked != null,
                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 64.dp, bottom = 90.dp)
                            .graphicsLayer {
                                // Follow the finger up and down along the rail.
                                translationY = touchY - railHeight / 2f
                            },
                        enter = androidx.compose.animation.scaleIn(
                            androidx.compose.animation.core.spring(dampingRatio = 0.55f, stiffness = 600f),
                            initialScale = 0.3f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)
                        ) + androidx.compose.animation.fadeIn(),
                        exit = androidx.compose.animation.scaleOut(targetScale = 0.3f, transformOrigin = androidx.compose.ui.graphics.TransformOrigin(1f, 0.5f)) +
                            androidx.compose.animation.fadeOut()
                    ) {
                        Box(
                            Modifier.size(68.dp).shadow(10.dp, CircleShape).clip(CircleShape).background(c.accent),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.animation.AnimatedContent(
                                targetState = picked,
                                transitionSpec = {
                                    (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(120)) +
                                        androidx.compose.animation.scaleIn(initialScale = 0.6f)) togetherWith
                                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90))
                                },
                                label = "bubbleLetter"
                            ) { l ->
                                Text(l?.toString() ?: "", color = androidx.compose.ui.graphics.Color.White, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(text: String, pinned: Boolean = false) {
    Text(
        text, style = MaterialTheme.typography.labelMedium,
        color = if (pinned) Abs.colors.accent else Abs.colors.textSecondary,
        fontWeight = if (pinned) FontWeight.SemiBold else null,
        modifier = Modifier.fillMaxWidth()
            .then(if (pinned) Modifier.background(Abs.colors.background) else Modifier)
            .padding(start = 30.dp, top = 12.dp, bottom = 8.dp)
    )
}

@Composable
fun SearchPill(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, focusModifier: Modifier = Modifier) {
    val c = Abs.colors
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(50.dp)
            .clip(RoundedCornerShape(50)).background(c.backgroundSecondary).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = c.textSecondary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = c.textSecondary)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.textPrimary),
                cursorBrush = SolidColor(c.accent),
                modifier = focusModifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Box(Modifier.size(32.dp).clip(CircleShape).clickable { onChange("") }, contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, "Clear", tint = c.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun ContactRow(ct: Contact, actions: AppActions, subtitle: String? = null, highlight: String? = null) {
    val haptics = rememberHaptics()
    val c = Abs.colors
    Row(
        Modifier.fillMaxWidth().clickable { actions.navigate(Route.ContactDetail(ct)) }
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(ct.name, ct.photoUri, 46.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            if (highlight.isNullOrBlank()) {
                Text(ct.name, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle ?: ct.primaryNumber, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1)
            } else {
                // Search results: the matching part is highlighted.
                Text(highlightMatch(ct.name, highlight, c.accent), style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(highlightMatch(subtitle ?: ct.primaryNumber, highlight, c.accent), style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1)
            }
        }
        Box(Modifier.size(44.dp).clip(CircleShape).clickable { haptics(Haptic.Confirm); actions.call(ct.primaryNumber) }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Call, "Call ${ct.name}", tint = c.call, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
fun ContactDetailScreen(contact: Contact, ui: SipUiState, settings: AppSettings, actions: AppActions) {
    val haptics = rememberHaptics()
    val c = Abs.colors
    val fav = contact.key in settings.favorites
    val related = remember(ui.callHistory, contact) {
        ui.callHistory.filter { h -> contact.numbers.any { PhoneNumbers.same(it, h.number) } }.take(20)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = com.example.sipdialer.ui.components.RouteBottomPadding) {
        item {
            TopActions(
                start = { IconAction(Icons.Rounded.ArrowBack, "Back") { actions.back() } },
                end = {
                    IconAction(if (fav) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (fav) "Remove from favourites" else "Add to favourites",
                        tint = if (fav) c.warning else c.textPrimary) { AppPreferences.toggleFavorite(contact.key) }
                }
            )
        }
        item { ProfileHeader(contact.name, contact.photoUri, null) }
        item {
            ActionStrip(
                listOf(
                    Triple(Icons.Rounded.Call, "Call") { actions.call(contact.primaryNumber) },
                    Triple(Icons.Rounded.ContentCopy, "Copy") { actions.copy(contact.primaryNumber) },
                    Triple(if (fav) Icons.Rounded.Star else Icons.Rounded.StarBorder, if (fav) "Favourite" else "Favourite") {
                        AppPreferences.toggleFavorite(contact.key)
                    }
                )
            )
        }
        item {
            Text("Phone numbers", style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
                modifier = Modifier.padding(start = 30.dp, top = 22.dp, bottom = 8.dp))
            GroupCard {
                contact.numbers.forEachIndexed { i, n ->
                    Row(Modifier.fillMaxWidth().clickable { haptics(Haptic.Confirm); actions.call(n) }.padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(n, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                            Text("Mobile", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        }
                        IconAction(Icons.Rounded.ContentCopy, "Copy", tint = c.textSecondary) { actions.copy(n) }
                        IconAction(Icons.Rounded.Call, "Call", tint = c.call) { actions.call(n) }
                    }
                    if (i < contact.numbers.lastIndex) InsetDivider()
                }
            }
        }
        if (related.isNotEmpty()) {
            item {
                Text("Recent calls", style = MaterialTheme.typography.labelMedium, color = c.textSecondary,
                    modifier = Modifier.padding(start = 30.dp, top = 22.dp, bottom = 8.dp))
                GroupCard {
                    related.forEachIndexed { i, r ->
                        HistoryLine(r)
                        if (i < related.lastIndex) InsetDivider()
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp).fillMaxHeight()) }
        numberRecordingsItem(contact.numbers, ui, actions)
    }
}
