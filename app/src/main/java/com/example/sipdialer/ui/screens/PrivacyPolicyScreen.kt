package com.example.sipdialer.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.theme.Abs

/** One section of the privacy policy: a heading and its paragraph. */
private val POLICY = listOf(
    "Summary" to "Abs Phone is a SIP calling app. It has no ads, no analytics and no tracking, and it does not sell or share your data. Almost everything stays on your phone.",
    "What stays on your phone" to "Your SIP account details, contacts shown in the app, call history, favourites, speed dial, blocking rules, settings and call recordings are stored only on this phone. Your SIP password and website password are encrypted with a key kept in the Android Keystore.",
    "What is sent over the internet" to "Calls connect only to the SIP server you enter, using your SIP username and password. If you turn on Show balance, your username and website password are sent to amarip.net to read your balance. To check for updates, the app downloads a small version file and, when you choose to update, the new app file from the official Abs Phone GitHub page. Nothing else is sent.",
    "Call recording" to "Calls are recorded only when you tap REC, and a REC indicator stays on screen while recording. Recordings are saved privately on this phone and are never uploaded. Recording laws differ by country: you must tell the other person when the law requires it. You are responsible for how you use recordings.",
    "Contacts" to "Contacts are read from your phone only to show names and let you search and call them. They are never uploaded.",
    "Permissions" to "Microphone: to talk during calls. Contacts: to show names (optional). Notifications: for incoming and ongoing calls. Nearby devices: for Bluetooth headsets (optional). Install apps: to install Abs Phone updates you choose to download.",
    "Backups and exports" to "Backups and call-history exports are files you create and save where you choose. Passwords are included only if you choose so; keep those files private.",
    "Deleting your data" to "You can delete recordings and call history in the app. Uninstalling Abs Phone removes all its data from this phone.",
    "Children" to "Abs Phone is not directed at children under 13.",
    "Changes and contact" to "If this policy changes, the new version ships with an app update. Questions: absphone.support.team@gmail.com"
)

@Composable
fun PrivacyPolicyScreen(actions: AppActions) {
    val c = Abs.colors
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 40.dp)) {
        item { TopActions(start = { IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { actions.back() } }, end = {}) }
        item { LargeTitle("Privacy policy") }
        item {
            Text(
                "Effective 31 December 2026",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary,
                modifier = Modifier.padding(start = 30.dp, end = 30.dp, bottom = 8.dp)
            )
        }
        items(POLICY) { (title, body) ->
            Spacer(Modifier.height(10.dp))
            GroupCard {
                Column(Modifier.padding(20.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Spacer(Modifier.height(6.dp))
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                }
            }
        }
    }
}
