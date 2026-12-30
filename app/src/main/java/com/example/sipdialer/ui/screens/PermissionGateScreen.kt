package com.example.sipdialer.ui.screens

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
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import com.example.sipdialer.ui.components.PillButton
import com.example.sipdialer.ui.theme.Abs

@Composable
fun PermissionGateScreen(permanentlyDenied: Boolean, onRequest: () -> Unit, onOpenSettings: () -> Unit) {
    val c = Abs.colors
    Box(Modifier.fillMaxSize().background(c.background).systemBarsPadding().padding(32.dp)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(88.dp).clip(RoundedCornerShape(28.dp)).background(c.call), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Call, null, tint = Color.White, modifier = Modifier.size(44.dp))
            }
            Spacer(Modifier.height(28.dp))
            Text("Welcome to Abs Phone", style = MaterialTheme.typography.headlineMedium, color = c.textPrimary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                if (permanentlyDenied)
                    "Microphone access is turned off. Open Settings, then Permissions, and allow Microphone to make calls."
                else
                    "Abs Phone will ask for a few permissions next:\n\n" +
                        "Microphone – required, so the other person can hear you.\n" +
                        "Contacts – optional, to show names and search your contacts.\n" +
                        "Notifications – optional, for incoming and ongoing calls.\n" +
                        "Nearby devices – optional, to use Bluetooth headsets for calls.",
                style = MaterialTheme.typography.bodyLarge, color = c.textSecondary, textAlign = if (permanentlyDenied) TextAlign.Center else TextAlign.Start
            )
        }
        PillButton(
            if (permanentlyDenied) "Open Settings" else "Continue",
            Modifier.fillMaxWidth().align(Alignment.BottomCenter),
            color = c.call,
            onClick = if (permanentlyDenied) onOpenSettings else onRequest
        )
    }
}
