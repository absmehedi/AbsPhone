package com.example.sipdialer.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PersonAddAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sipdialer.data.contacts.ContactsRepository
import com.example.sipdialer.data.preferences.AppSettings
import com.example.sipdialer.PermissionBridge
import com.example.sipdialer.sip.AudioRoute
import com.example.sipdialer.sip.AudioRouteOption
import com.example.sipdialer.sip.CallUiState
import com.example.sipdialer.ui.components.Haptic
import com.example.sipdialer.ui.components.rememberHaptics
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PhoneForwarded
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.SwapCalls
import com.example.sipdialer.sip.SipManager
import com.example.sipdialer.sip.SipUiState
import com.example.sipdialer.ui.components.Avatar
import com.example.sipdialer.ui.components.Dialpad
import com.example.sipdialer.ui.components.formatDuration
import com.example.sipdialer.ui.components.pressable
import kotlinx.coroutines.delay

/** Call screens use their own deep, calm background in both themes, like One UI. */
private val CallBg = Brush.verticalGradient(listOf(Color(0xFF1E2230), Color(0xFF12141B)))
private val White70 = Color(0xB3FFFFFF)

@Composable
private fun callerIdentity(ui: SipUiState): Pair<String, String?> {
    val contacts by ContactsRepository.contacts.collectAsState()
    val ct = remember(ui.remoteNumber, contacts) { ContactsRepository.findByNumber(ui.remoteNumber) }
    val name = ct?.name ?: ui.remoteParty.ifBlank { ui.remoteNumber }
    return name to ct?.photoUri
}

@Composable
fun ActiveCallScreen(ui: SipUiState, settings: AppSettings, onMinimize: () -> Unit = {}) {
    val quality by SipManager.callQuality.collectAsState()
    var addCallDialog by remember { mutableStateOf(false) }
    var transferDialog by remember { mutableStateOf(false) }
    var attendedConfirm by remember { mutableStateOf(false) }
    var recNotice by remember { mutableStateOf(false) }
    var recNoticeOff by remember { mutableStateOf(false) }
    val twoCalls = ui.otherState != null
    fun gated(block: () -> Unit) = block()
    val (name0, photo) = callerIdentity(ui)
    val name = if (ui.inConference) "Conference" else name0
    var showKeypad by remember { mutableStateOf(false) }
    var showAudio by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    // A choice is offered when a headset is connected, or Bluetooth access is still missing.
    val hasChoice = ui.audioRoutes.any { it.route == AudioRoute.Bluetooth || it.route == AudioRoute.Wired } ||
        !PermissionBridge.bluetoothGranted
    var dtmf by remember { mutableStateOf("") }
    var seconds by remember { mutableIntStateOf(0) }

    LaunchedEffect(ui.callState) {
        while (ui.callState == CallUiState.Connected || ui.callState == CallUiState.OnHold) {
            seconds = SipManager.currentCallDuration()
            delay(500)
        }
    }

    val status = when (ui.callState) {
        CallUiState.Outgoing -> "Calling…"
        CallUiState.Ringing -> "Ringing…"
        CallUiState.Connected -> formatDuration(seconds)
        CallUiState.OnHold -> "On hold · ${formatDuration(seconds)}"
        CallUiState.Incoming -> "Connecting…"
        CallUiState.Idle -> "Call ended"
    }
    val connected = ui.callState == CallUiState.Connected || ui.callState == CallUiState.OnHold

    Box(Modifier.fillMaxSize().background(CallBg).clickable(enabled = false) {}) {
        // Slow glowing light behind the call: breathes while ringing, calmer once connected.
        com.example.sipdialer.ui.components.CallGlow(calm = connected)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // ---------------- identity
            Row(Modifier.fillMaxWidth().height(if (showKeypad) 40.dp else 46.dp), verticalAlignment = Alignment.CenterVertically) {
                // Leave the call screen without ending the call (mini bar keeps it one tap away).
                Box(
                    Modifier.size(40.dp).clip(CircleShape).clickable { haptics(Haptic.Tap); onMinimize() },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimise call screen", tint = Color.White, modifier = Modifier.size(28.dp)) }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (connected || quality?.bars != null) com.example.sipdialer.ui.components.qualityLabel(quality?.bars) else "", color = White70, fontSize = 12.sp)
                    Spacer(Modifier.width(8.dp))
                    com.example.sipdialer.ui.components.SignalBars(quality?.bars, onDark = true)
                }
                Spacer(Modifier.width(8.dp))
            }
            if (ui.isRecording) RecBadge()
            else Spacer(Modifier.height(26.dp))
            Spacer(Modifier.height(if (showKeypad) 8.dp else 20.dp))
            if (!showKeypad) {
                Avatar(name, photo, 112.dp)
                Spacer(Modifier.height(20.dp))
            }
            Text(
                name, color = Color.White, fontSize = if (showKeypad) 24.sp else 30.sp, fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (ui.inConference) {
                Spacer(Modifier.height(4.dp))
                Text("$name0 & ${ui.otherParty.ifBlank { ui.otherNumber }}", color = White70, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else if (name != ui.remoteNumber && ui.remoteNumber.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(ui.remoteNumber, color = White70, fontSize = 15.sp)
            }
            Spacer(Modifier.height(8.dp))
            AnimatedContent(status, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "status") {
                Text(it, color = if (connected) Color(0xFF7BE0A0) else White70, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }

            // ---------------- second call (held) strip
            AnimatedVisibility(
                visible = twoCalls && !ui.inConference,
                enter = fadeIn(tween(com.example.sipdialer.ui.components.Motion.ENTER_MS)),
                exit = fadeOut(tween(com.example.sipdialer.ui.components.Motion.EXIT_MS))
            ) {
                Row(
                    Modifier.padding(top = 14.dp).clip(RoundedCornerShape(50)).background(Color(0x1FFFFFFF))
                        .clickable { haptics(Haptic.Tap); SipManager.swapCalls() }.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Pause, null, tint = White70, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    val otherName = ContactsRepository.findByNumber(ui.otherNumber)?.name ?: ui.otherParty.ifBlank { ui.otherNumber }
                    Text(
                        when (ui.otherState) { CallUiState.OnHold -> "On hold: $otherName"; else -> otherName },
                        color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // ---------------- controls or in-call keypad
            AnimatedContent(showKeypad, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) }, label = "pad") { pad ->
                if (pad) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            dtmf.takeLast(18).ifEmpty { " " }, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Light,
                            maxLines = 1, overflow = TextOverflow.Clip
                        )
                        Spacer(Modifier.height(8.dp))
                        Dialpad(
                            modifier = Modifier.fillMaxWidth().height(300.dp),
                            dark = true, tones = settings.keypadTones, haptics = settings.keypadHaptics
                        ) { d ->
                            dtmf += d
                            SipManager.sendDtmf(d)
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            ControlButton(Icons.Rounded.Dialpad, "Keypad", false, enabled = connected) { showKeypad = true }
                            ControlButton(if (ui.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic, "Mute", ui.isMuted) { SipManager.toggleMute() }
                            if (hasChoice) {
                                ControlButton(routeIcon(ui.audioRoute), routeShortLabel(ui.audioRoute), ui.audioRoute != AudioRoute.Earpiece) { showAudio = true }
                            } else {
                                ControlButton(Icons.AutoMirrored.Rounded.VolumeUp, "Speaker", ui.isSpeakerOn) { SipManager.toggleSpeaker() }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            ControlButton(if (ui.isOnHold) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (ui.isOnHold) "Resume" else "Hold", ui.isOnHold, enabled = connected && !ui.inConference) {
                                SipManager.toggleHold()
                            }
                            // The REC badge above shows while it runs (manual or auto record).
                            ControlButton(Icons.Rounded.RadioButtonChecked, if (ui.isRecording) "Stop REC" else "REC", ui.isRecording, activeColor = Color(0xFFFF5A52), enabled = connected && !twoCalls) {
                                gated { if (!ui.isRecording && !settings.recNoticeShown) recNotice = true else SipManager.toggleRecording() }
                            }
                            // Less used actions live under More: Add call, Transfer, Merge, Swap.
                            ControlButton(Icons.Rounded.MoreHoriz, "More", showMore || twoCalls) { showMore = true }
                        }
                    }
                }
            }

            Spacer(Modifier.height(34.dp))

            // ---------------- end call
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f))
                RoundAction(Icons.Rounded.CallEnd, Color(0xFFF2453D), "End call", haptic = Haptic.Reject) { SipManager.hangUp() }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (showKeypad) {
                        Text("Hide", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { haptics(Haptic.Tap); showKeypad = false }.padding(horizontal = 16.dp, vertical = 10.dp))
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
        }

        // ---------------- More panel (slides up over the controls)
        AnimatedVisibility(
            visible = showMore,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160))
        ) {
            Box(
                Modifier.fillMaxSize().background(Color(0x66000000))
                    .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { showMore = false }
            )
        }
        AnimatedVisibility(
            visible = showMore,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.slideInVertically(com.example.sipdialer.ui.components.Motion.pageSpring()) { it } + fadeIn(),
            exit = androidx.compose.animation.slideOutVertically(tween(220)) { it } + fadeOut()
        ) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .background(Color(0xFF232735)).navigationBarsPadding()
                    .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
                    .padding(top = 12.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(50)).background(Color(0x44FFFFFF)))
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ControlButton(Icons.Rounded.PersonAddAlt, "Add call", false, enabled = connected && !twoCalls) {
                        showMore = false; gated { addCallDialog = true }
                    }
                    ControlButton(Icons.Rounded.PhoneForwarded, "Transfer", false, enabled = connected && !ui.inConference) {
                        showMore = false; gated { if (twoCalls) attendedConfirm = true else transferDialog = true }
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ControlButton(Icons.Rounded.CallMerge, "Merge", ui.inConference, enabled = connected && twoCalls && !ui.inConference) {
                        showMore = false; gated { SipManager.mergeCalls() }
                    }
                    ControlButton(Icons.Rounded.SwapCalls, "Swap", false, enabled = connected && twoCalls && !ui.inConference) {
                        showMore = false; SipManager.swapCalls()
                    }
                }
            }
        }
        if (showMore) androidx.activity.compose.BackHandler { showMore = false }

        if (addCallDialog) {
            InputDialog("Add call", "Call", onConfirm = { n, _ -> SipManager.addCall(n) }) { addCallDialog = false }
        }
        if (transferDialog) {
            InputDialog("Transfer call to", "Transfer", onConfirm = { n, _ -> SipManager.transferTo(n) }) { transferDialog = false }
        }
        if (attendedConfirm) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { attendedConfirm = false },
                title = { Text("Transfer call") },
                text = { Text("Connect ${ui.otherParty.ifBlank { ui.otherNumber }} with ${name0}? You will leave both calls.") },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { attendedConfirm = false; SipManager.transferAttended() }) { Text("Transfer") } },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { attendedConfirm = false }) { Text("Cancel") } },
                shape = RoundedCornerShape(28.dp)
            )
        }
        if (recNotice) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { recNotice = false },
                title = { Text("Recording notice") },
                text = {
                    Column {
                        Text("Before you record, tell the other person that this call is being recorded. In many countries recording a call without consent is against the law, and you are responsible for following it.")
                        Spacer(Modifier.height(10.dp))
                        Text("A REC indicator stays on screen while recording. Recordings are saved only on this phone and are never uploaded.")
                        Row(
                            Modifier.fillMaxWidth().padding(top = 8.dp).clickable { recNoticeOff = !recNoticeOff },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.Checkbox(checked = recNoticeOff, onCheckedChange = { recNoticeOff = it })
                            Text("Don't show this again")
                        }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        recNotice = false
                        if (recNoticeOff) com.example.sipdialer.data.preferences.AppPreferences.markRecNoticeShown()
                        SipManager.toggleRecording()
                    }) { Text("I'll inform them · Record") }
                },
                dismissButton = { androidx.compose.material3.TextButton(onClick = { recNotice = false }) { Text("Cancel") } },
                shape = RoundedCornerShape(28.dp)
            )
        }

        // ---------------- audio output picker
        if (showAudio) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable { showAudio = false })
        }
        AnimatedVisibility(
            visible = showAudio,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            AudioRouteSheet(
                options = ui.audioRoutes,
                current = ui.audioRoute,
                bluetoothGranted = PermissionBridge.bluetoothGranted,
                onPick = { SipManager.selectAudioRoute(it); showAudio = false },
                onAllowBluetooth = { showAudio = false; PermissionBridge.requestBluetooth?.invoke() }
            )
        }
    }
}

private fun routeIcon(r: AudioRoute): ImageVector = when (r) {
    AudioRoute.Earpiece -> Icons.Rounded.PhoneInTalk
    AudioRoute.Speaker -> Icons.AutoMirrored.Rounded.VolumeUp
    AudioRoute.Bluetooth -> Icons.Rounded.BluetoothAudio
    AudioRoute.Wired -> Icons.Rounded.Headset
}

private fun routeShortLabel(r: AudioRoute): String = when (r) {
    AudioRoute.Earpiece -> "Phone"
    AudioRoute.Speaker -> "Speaker"
    AudioRoute.Bluetooth -> "Bluetooth"
    AudioRoute.Wired -> "Headset"
}

@Composable
private fun AudioRouteSheet(
    options: List<AudioRouteOption>,
    current: AudioRoute,
    bluetoothGranted: Boolean,
    onPick: (AudioRoute) -> Unit,
    onAllowBluetooth: () -> Unit
) {
    val haptics = rememberHaptics()
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp)
            .clip(RoundedCornerShape(28.dp)).background(Color(0xFF262A36)).padding(vertical = 10.dp)
    ) {
        Text("Audio output", color = White70, fontSize = 14.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp))
        options.forEach { o ->
            val sel = o.route == current
            Row(
                Modifier.fillMaxWidth().clickable { haptics(Haptic.Selection); onPick(o.route) }.padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(routeIcon(o.route), null, tint = if (sel) Color(0xFF7BE0A0) else Color.White, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
                Text(o.name, color = Color.White, fontSize = 17.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sel) Icon(Icons.Rounded.Check, "Selected", tint = Color(0xFF7BE0A0), modifier = Modifier.size(22.dp))
            }
        }
        if (!bluetoothGranted) {
            Row(
                Modifier.fillMaxWidth().clickable { haptics(Haptic.Tap); onAllowBluetooth() }.padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Bluetooth, null, tint = Color(0xFF8AB4FF), modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text("Use a Bluetooth headset", color = Color.White, fontSize = 17.sp)
                    Text("Allow Nearby devices access", color = White70, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun RecBadge() {
    val t = rememberInfiniteTransition(label = "rec")
    val a by t.animateFloat(1f, 0.3f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "recAlpha")
    Row(
        Modifier.height(26.dp).clip(RoundedCornerShape(50)).background(Color(0x33FF5A52)).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.FiberManualRecord, null, tint = Color(0xFFFF5A52).copy(alpha = a), modifier = Modifier.size(10.dp))
        Spacer(Modifier.width(6.dp))
        Text("REC", color = Color(0xFFFF8A84), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    }
}

@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color = Color.White,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(if (active) activeColor else Color(0x1FFFFFFF), label = "ctl")
    val fg = if (active) (if (activeColor == Color.White) Color(0xFF15171E) else Color.White) else Color.White
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(92.dp)) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(if (enabled) bg else Color(0x0FFFFFFF))
                .pressable(enabled = enabled, pressedScale = 0.9f, onClick = onClick),
            contentAlignment = Alignment.Center
        ) { Icon(icon, label, tint = if (enabled) fg else Color(0x55FFFFFF), modifier = Modifier.size(27.dp)) }
        Spacer(Modifier.height(8.dp))
        Text(label, color = if (enabled) White70 else Color(0x55FFFFFF), fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun RoundAction(icon: ImageVector, color: Color, label: String, size: Int = 74, scale: Float = 1f, haptic: Haptic = Haptic.Tap, onClick: () -> Unit) {
    Box(
        Modifier.scale(scale).size(size.dp).clip(CircleShape).background(color).pressable(pressedScale = 0.9f, haptic = haptic, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size((size * 0.42f).dp)) }
}

@Composable
fun IncomingCallScreen(ui: SipUiState) {
    val (name, photo) = callerIdentity(ui)
    val t = rememberInfiniteTransition(label = "incoming")
    val pulse by t.animateFloat(1f, 1.08f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    val ring by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600)), label = "ring")

    Box(Modifier.fillMaxSize().background(CallBg).clickable(enabled = false) {}) {
        com.example.sipdialer.ui.components.CallGlow(calm = false)
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(64.dp))
            Text("Incoming call", color = White70, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(26.dp))
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(150.dp).scale(1f + ring * 0.35f).clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f * (1f - ring)))
                )
                Avatar(name, photo, 120.dp)
            }
            Spacer(Modifier.height(24.dp))
            Text(name, color = Color.White, fontSize = 32.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (name != ui.remoteNumber && ui.remoteNumber.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(ui.remoteNumber, color = White70, fontSize = 16.sp)
            }
            Spacer(Modifier.height(6.dp))
            Text("SIP call", color = White70, fontSize = 14.sp)
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    RoundAction(Icons.Rounded.CallEnd, Color(0xFFF2453D), "Decline", size = 76, haptic = Haptic.Reject) { SipManager.hangUp() }
                    Spacer(Modifier.height(10.dp))
                    Text("Decline", color = White70, fontSize = 14.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    RoundAction(Icons.Rounded.Call, Color(0xFF2DBE60), "Answer", size = 76, scale = pulse, haptic = Haptic.Confirm) { SipManager.acceptCall() }
                    Spacer(Modifier.height(10.dp))
                    Text("Answer", color = White70, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(64.dp))
        }
    }
}

