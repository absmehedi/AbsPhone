package com.example.sipdialer.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.platform.InterceptPlatformTextInput
import kotlinx.coroutines.awaitCancellation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.collectAsState
import com.example.sipdialer.data.contacts.ContactsRepository
import com.example.sipdialer.data.preferences.AppSettings
import com.example.sipdialer.sip.SipUiState
import com.example.sipdialer.ui.components.Haptic
import com.example.sipdialer.ui.components.rememberHaptics
import com.example.sipdialer.ui.components.Avatar
import com.example.sipdialer.ui.components.CallFab
import com.example.sipdialer.ui.components.Dialpad
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.RegistrationStatus
import com.example.sipdialer.ui.components.BalanceChip
import com.example.sipdialer.balance.BalanceManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.components.pressable
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.navigation.Route
import com.example.sipdialer.ui.theme.Abs

/** Characters a SIP destination may contain when typed on a hardware keyboard. */
private fun isDialChar(c: Char) = c.isLetterOrDigit() || c in "+*#@.:_-"

/** Shrinks the font as the number grows, so long numbers and SIP URIs stay on one line. */
private fun numberFontSize(len: Int) = when {
    len <= 11 -> 38.sp
    len <= 14 -> 33.sp
    len <= 18 -> 28.sp
    len <= 24 -> 23.sp
    else -> 19.sp
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun KeypadScreen(ui: SipUiState, settings: AppSettings, actions: AppActions) {
    val haptics = rememberHaptics()
    val balance by BalanceManager.state.collectAsStateWithLifecycle()
    // Coming back to the home (keypad) tab refreshes the balance if it is not fresh.
    LaunchedEffect(Unit) { BalanceManager.refreshIfStale() }
    // v3.4.2: the number is an editable field with a cursor; keys insert at the cursor and
    // backspace deletes before it. Tap to move the cursor, long-press to select / copy / paste.
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    val number = field.text
    fun setNumber(t: String) { field = TextFieldValue(t, TextRange(t.length)) }
    fun insert(t: String) {
        val sel = field.selection
        val start = minOf(sel.start, sel.end).coerceIn(0, field.text.length)
        val end = maxOf(sel.start, sel.end).coerceIn(0, field.text.length)
        val nt = field.text.substring(0, start) + t + field.text.substring(end)
        field = TextFieldValue(nt, TextRange(start + t.length))
    }
    fun backspace() {
        val sel = field.selection
        val start = minOf(sel.start, sel.end).coerceIn(0, field.text.length)
        val end = maxOf(sel.start, sel.end).coerceIn(0, field.text.length)
        if (start != end) {
            field = TextFieldValue(field.text.substring(0, start) + field.text.substring(end), TextRange(start))
        } else if (start > 0) {
            field = TextFieldValue(field.text.substring(0, start - 1) + field.text.substring(start), TextRange(start - 1))
        }
    }
    var menu by remember { mutableStateOf(false) }
    var numberMenu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val contacts by ContactsRepository.contacts.collectAsState()
    val match = remember(number, contacts) { if (number.length >= 3) ContactsRepository.search(number, 1).firstOrNull() else null }
    val c = Abs.colors

    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    // Last call of any kind (incoming, outgoing or missed): an empty keypad's call button fills it in.
    val lastNumber = remember(ui.callHistory) {
        ui.callHistory.maxByOrNull { it.timestampMs }?.let { it.number.ifBlank { it.uri } }?.takeIf { it.isNotBlank() }
    }
    fun startCall() {
        if (number.isNotBlank()) actions.call(number)
        else if (lastNumber != null) setNumber(lastNumber) // first tap fills, second tap calls
    }

    Column(
        Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    e.key == Key.Backspace -> { backspace(); true }
                    e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.Call -> { startCall(); true }
                    e.isCtrlPressed && e.key == Key.V -> { actions.paste()?.let { insert(it) }; true }
                    e.isCtrlPressed && e.key == Key.C -> { if (number.isNotEmpty()) actions.copy(number); true }
                    else -> {
                        val ch = e.utf16CodePoint.toChar()
                        if (e.utf16CodePoint > 0 && isDialChar(ch) && !e.isCtrlPressed) { insert(ch.toString()); true } else false
                    }
                }
            }
    ) {
        TopActions(
            start = {
                Spacer(Modifier.width(12.dp))
                RegistrationStatus(ui.registration) { actions.navigate(Route.Account) }
                Spacer(Modifier.width(6.dp))
                if (settings.balanceEnabled) BalanceChip(balance) {
                    when {
                        !balance.configured -> actions.navigate(Route.Account)
                        balance.error != null && !balance.loading -> { actions.showMessage(balance.error!!); BalanceManager.refreshNow() }
                        else -> BalanceManager.refreshNow()
                    }
                }
            },
            end = {
                Box {
                    IconAction(Icons.Rounded.MoreVert, "More") { menu = true }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, shape = RoundedCornerShape(20.dp), containerColor = c.surface) {
                        DropdownMenuItem(text = { Text("Paste") }, onClick = { menu = false; actions.paste()?.let { insert(it) } })
                        DropdownMenuItem(text = { Text("Enter SIP address") }, onClick = { menu = false; editing = true })
                        DropdownMenuItem(text = { Text("Recordings") }, onClick = { menu = false; actions.navigate(Route.Recordings) })
                        DropdownMenuItem(text = { Text("SIP account") }, onClick = { menu = false; actions.navigate(Route.Account) })
                        DropdownMenuItem(
                            text = { Text("Settings") }, leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                            onClick = { menu = false; actions.navigate(Route.Settings) }
                        )
                    }
                }
            }
        )

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            // Keypad height scales with the screen; on tall phones keys are capped for good proportions.
            val keypadHeight = (maxHeight * 0.54f).coerceAtMost(80.dp * 4)
            Column(Modifier.fillMaxSize().padding(bottom = 92.dp + com.example.sipdialer.ui.components.navBarInset)) {
                // ---------------- number display
                Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 24.dp), contentAlignment = Alignment.BottomCenter) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.animateContentSize()) {
                        Box {
                            val numStyle = androidx.compose.ui.text.TextStyle(
                                color = c.textPrimary,
                                fontSize = numberFontSize(number.length),
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Light,
                                textAlign = TextAlign.Center
                            )
                            // The phone keyboard never opens: the dial pad is the keyboard. The field still
                            // shows a cursor and the system copy / paste / select handles.
                            InterceptPlatformTextInput(interceptor = { _, _ -> awaitCancellation() }) {
                                BasicTextField(
                                    value = field,
                                    onValueChange = { v ->
                                        // Pasting or the selection menu: keep only characters a number or SIP address can hold.
                                        val clean = v.text.filter { isDialChar(it) || it == ' ' }
                                        field = if (clean == v.text) v else TextFieldValue(clean, TextRange(clean.length))
                                    },
                                    textStyle = numStyle,
                                    maxLines = 2,
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(c.accent),
                                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                                    decorationBox = { inner ->
                                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                            if (number.isEmpty()) Text(
                                                "Enter number",
                                                color = c.textSecondary.copy(alpha = 0.55f), fontSize = 26.sp,
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.Light,
                                                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
                                            )
                                            inner()
                                        }
                                    }
                                )
                            }
                        }
                        AnimatedVisibility(number.isNotEmpty(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                            Box(Modifier.padding(top = 10.dp, bottom = 4.dp)) {
                                if (match != null) {
                                    Row(
                                        Modifier.clip(RoundedCornerShape(50)).background(c.backgroundSecondary)
                                            .clickable { haptics(Haptic.Tap); setNumber(match.primaryNumber) }
                                            .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Avatar(match.name, match.photoUri, 28.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text(match.name, style = MaterialTheme.typography.labelLarge, color = c.textPrimary, maxLines = 1)
                                        Spacer(Modifier.width(6.dp))
                                        Text(match.primaryNumber, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1)
                                    }
                                } else if (number.length >= 3 && !number.contains('@')) {
                                    Row(
                                        Modifier.clip(RoundedCornerShape(50)).clickable { haptics(Haptic.Tap); actions.addToContacts(number) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Rounded.PersonAdd, null, tint = c.accent, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Add to contacts", style = MaterialTheme.typography.labelLarge, color = c.accent)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                // ---------------- keypad
                Dialpad(
                    modifier = Modifier.fillMaxWidth().height(keypadHeight).padding(horizontal = 26.dp),
                    tones = settings.keypadTones,
                    haptics = settings.keypadHaptics,
                    onLongPressZero = { insert("+") },
                    // Speed dial: touch and hold 2–9 on an empty number field.
                    onLongPressDigit = { d ->
                        if (d in '2'..'9' && number.isEmpty()) {
                            val raw = settings.speedDial[d]
                            if (raw != null) actions.call(raw.substringAfter('|'))
                            else actions.showMessage("No speed dial on $d. Set it in Settings › Speed dial")
                            true
                        } else false
                    }
                ) { insert(it.toString()) }

                Spacer(Modifier.height(14.dp))

                // ---------------- call row
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 26.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.weight(1f))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        CallFab(enabled = number.isNotBlank() || lastNumber != null) { startCall() }
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        androidx.compose.animation.AnimatedVisibility(number.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                            Box(
                                Modifier.size(56.dp).clip(CircleShape)
                                    .pressable(pressedScale = 0.88f, onLongClick = { setNumber("") }) { backspace() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Backspace, "Delete (hold to clear)", tint = c.textSecondary, modifier = Modifier.size(26.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    if (editing) {
        var text by remember { mutableStateOf(number) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Number or SIP address") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, singleLine = true,
                    placeholder = { Text("e.g. 1001 or user@sip.example.com") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    shape = RoundedCornerShape(16.dp)
                )
            },
            confirmButton = { TextButton(onClick = { setNumber(text.trim()); editing = false }) { Text("Done") } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
            containerColor = c.surface,
            shape = RoundedCornerShape(28.dp)
        )
    }
}
