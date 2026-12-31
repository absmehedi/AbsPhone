package com.example.sipdialer.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.sipdialer.R
import com.example.sipdialer.ui.components.GroupCard
import com.example.sipdialer.ui.components.IconAction
import com.example.sipdialer.ui.components.InsetDivider
import com.example.sipdialer.ui.components.LargeTitle
import com.example.sipdialer.ui.components.PillButton
import com.example.sipdialer.ui.components.SettingsRow
import com.example.sipdialer.ui.components.TopActions
import com.example.sipdialer.ui.i18n.Text
import com.example.sipdialer.ui.navigation.AppActions
import com.example.sipdialer.ui.theme.Abs

private const val PAYPAL_LINK = "https://paypal.me/absmehedi"
private const val PAYPAL_LABEL = "paypal.me/absmehedi"
private const val BKASH_NUMBER = "01610749306"

/** Settings › Donate: worldwide (PayPal) or from Bangladesh (Bangla QR / bKash). */
@Composable
fun DonateScreen(actions: AppActions) {
    val c = Abs.colors
    val ctx = LocalContext.current
    var worldwide by remember { mutableStateOf(false) }
    var bangladesh by remember { mutableStateOf(false) }

    fun copy(text: String) {
        ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Donate", text))
        actions.showMessage("Copied")
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 40.dp)) {
        item { TopActions(start = { IconAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back") { actions.back() } }, end = {}) }
        item { LargeTitle("Donate") }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 30.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(64.dp).clip(CircleShape).background(c.end.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Favorite, null, tint = c.end, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Abs Phone is free, with no ads. If it helps you, a donation keeps it going.",
                    style = MaterialTheme.typography.bodyLarge, color = c.textSecondary, textAlign = TextAlign.Center
                )
            }
        }
        item {
            Spacer(Modifier.height(14.dp))
            GroupCard {
                SettingsRow("Worldwide payment", "Pay from anywhere in the world with PayPal", Icons.Rounded.Public,
                    showChevron = true, onClick = { worldwide = true })
                InsetDivider(70.dp)
                SettingsRow("Payment from Bangladesh", "Scan the QR code with bKash or any banking app", Icons.Rounded.QrCode2,
                    showChevron = true, onClick = { bangladesh = true })
            }
        }
    }

    if (worldwide) {
        AlertDialog(
            onDismissRequest = { worldwide = false },
            icon = { Icon(Icons.Rounded.Public, null, tint = c.accent) },
            title = { Text("Worldwide payment") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text("Donate with PayPal from any country.", textAlign = TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    Text(PAYPAL_LABEL, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    Spacer(Modifier.height(16.dp))
                    PillButton("Open PayPal", Modifier.fillMaxWidth(), color = Color(0xFF0070BA)) {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PAYPAL_LINK)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.onFailure { actions.showMessage("No browser available") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { worldwide = false }) { Text("Close") } },
            dismissButton = { TextButton(onClick = { copy(PAYPAL_LINK) }) { Text("Copy link") } },
            containerColor = c.surface, shape = RoundedCornerShape(28.dp)
        )
    }

    if (bangladesh) {
        AlertDialog(
            onDismissRequest = { bangladesh = false },
            title = { Text("Payment from Bangladesh") },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painterResource(R.drawable.donate_bd_qr), "Bangla QR code",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 460.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("Scan with bKash or any app that supports Bangla QR, or Send Money to the bKash number.", textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("bKash  ", style = MaterialTheme.typography.titleMedium, color = Color(0xFFE2136E))
                        Text(BKASH_NUMBER, style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { bangladesh = false }) { Text("Close") } },
            dismissButton = { TextButton(onClick = { copy(BKASH_NUMBER) }) { Text("Copy number") } },
            containerColor = c.surface, shape = RoundedCornerShape(28.dp)
        )
    }
}
