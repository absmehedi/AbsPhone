package com.example.sipdialer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.sipdialer.ui.components.Avatar
import com.example.sipdialer.ui.components.pressable
import com.example.sipdialer.ui.theme.Abs

@Composable
fun ProfileHeader(title: String, photo: String?, subtitle: String?) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Avatar(title, photo, 104.dp)
        Spacer(Modifier.height(16.dp))
        Text(
            title, style = MaterialTheme.typography.headlineMedium, color = Abs.colors.textPrimary,
            textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp)
        )
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Abs.colors.textSecondary)
        }
    }
}

@Composable
fun ActionStrip(items: List<Triple<ImageVector, String, () -> Unit>>) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items.forEach { (icon, label, onClick) ->
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp))
                    .background(if (Abs.colors.isDark) Abs.colors.backgroundSecondary else Abs.colors.backgroundSecondary)
                    .pressable(pressedScale = 0.96f, onClick = onClick)
                    .padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = if (label == "Call") Abs.colors.call else Abs.colors.accent, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.height(2.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = Abs.colors.textPrimary)
            }
        }
    }
}
