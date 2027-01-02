package com.example.sipdialer.ui.components

import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.example.sipdialer.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sipdialer.sip.RegistrationUiState
import com.example.sipdialer.ui.theme.Abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------- press feedback

/** Clickable with a soft scale-down while pressed and no ripple, like One UI keys. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
    onLongClick: (() -> Unit)? = null,
    interactionSource: MutableInteractionSource? = null,
    haptic: Haptic? = Haptic.Tap,
    onClick: () -> Unit
): Modifier {
    val haptics = rememberHaptics()
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) pressedScale else 1f,
        spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press"
    )
    return this
        .scale(scale)
        .combinedClickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            onLongClick = onLongClick,
            onClick = { haptic?.let(haptics); onClick() }
        )
}

// ---------------------------------------------------------------- avatar

private val avatarPalette = listOf(
    Color(0xFF7FA8F5), Color(0xFF8BCB8B), Color(0xFFF2A65E), Color(0xFFE88A9A),
    Color(0xFFA99BF0), Color(0xFF6CC6C9), Color(0xFFE0B54C), Color(0xFF9CB2C7)
)

fun avatarColor(seed: String): Color = avatarPalette[(seed.hashCode() and 0x7fffffff) % avatarPalette.size]

@Composable
fun Avatar(name: String, photoUri: String? = null, size: Dp = 44.dp) {
    val ctx = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, photoUri) {
        value = if (photoUri == null) null else withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(photoUri)
                if (Build.VERSION.SDK_INT >= 28) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)).asImageBitmap()
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(ctx.contentResolver, uri).asImageBitmap()
                }
            }.getOrNull()
        }
    }
    Box(
        modifier = Modifier.size(size).clip(CircleShape).background(avatarColor(name)),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            val initial = name.trim().firstOrNull { it.isLetter() }?.uppercaseChar()
            if (initial != null) {
                Text(
                    initial.toString(), color = Color.White, fontWeight = FontWeight.Medium,
                    fontSize = (size.value * 0.42f).sp
                )
            } else {
                Icon(Icons.Rounded.Person, null, tint = Color.White, modifier = Modifier.size(size * 0.6f))
            }
        }
    }
}

// ---------------------------------------------------------------- status

@Composable
fun RegistrationStatus(state: RegistrationUiState, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val c = Abs.colors
    val color = when (state) {
        RegistrationUiState.Registered -> c.call
        RegistrationUiState.Registering -> c.warning
        RegistrationUiState.Failed -> c.end
        RegistrationUiState.Unregistered -> c.textSecondary
    }
    val dot by animateColorAsState(color, label = "dot")
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(c.backgroundSecondary)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(6.dp))
        Text(state.label, style = MaterialTheme.typography.labelMedium, color = c.textSecondary)
    }
}

/** Compact balance pill for the home header: wallet icon + amount, red dot on error. */
@Composable
fun BalanceChip(state: com.example.sipdialer.balance.BalanceUiState, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Abs.colors
    val haptics = rememberHaptics()
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(c.backgroundSecondary)
            .clickable { haptics(Haptic.Tap); onClick() }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.AccountBalanceWallet, null, tint = c.accent, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        val text = when {
            !state.configured -> "Balance"
            state.formatted != null -> state.formatted!!
            state.loading -> "…"
            else -> "—"
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = c.textPrimary, maxLines = 1)
        if (state.loading) {
            Spacer(Modifier.width(6.dp))
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(10.dp), strokeWidth = 1.5.dp, color = c.textSecondary
            )
        } else if (state.error != null) {
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.end))
        }
    }
}

// ---------------------------------------------------------------- headers & layout

/** One UI style large title that sits low on the screen, for comfortable one-handed reach. */
@Composable
fun LargeTitle(title: String, subtitle: String? = null, modifier: Modifier = Modifier, collapsing: Boolean = false) {
    Column(modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 14.dp)) {
        // collapsing = the page's TopActions draws this title itself and moves it into the bar on scroll;
        // the list only keeps its space.
        Text(
            title, style = MaterialTheme.typography.headlineLarge,
            color = if (collapsing) Color.Transparent else Abs.colors.textPrimary, maxLines = 1
        )
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Abs.colors.textSecondary)
        }
    }
}

@Composable
fun TopActions(
    modifier: Modifier = Modifier,
    title: String? = null,
    titleAlpha: Float = 0f,
    start: @Composable RowScope.() -> Unit = {},
    end: @Composable RowScope.() -> Unit
) {
    Box(modifier.zIndex(1f).fillMaxWidth().height(56.dp)) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            start()
            Spacer(Modifier.weight(1f))
            end()
        }
        if (title != null) {
            // v3.4.3 One UI-style title: the big page title itself travels up with the list, shrinks
            // and settles in the centre of this bar; scrolling back to the very top grows it back.
            // titleAlpha is the scroll progress (0 = big title in the list, 1 = small title in the bar).
            val p = titleAlpha.coerceIn(0f, 1f)
            val density = androidx.compose.ui.platform.LocalDensity.current
            var textW by remember { mutableStateOf(0) }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val barW = with(density) { maxWidth.toPx() }
                val expX = with(density) { 24.dp.toPx() }
                val expY = with(density) { TITLE_EXPANDED_TOP.toPx() }
                val colScale = 17f / 34f
                val lineH = with(density) { 40.sp.toPx() }
                val colY = (with(density) { 56.dp.toPx() } - lineH * colScale) / 2f
                val colX = (barW - textW * colScale) / 2f
                Text(
                    title, style = MaterialTheme.typography.headlineLarge, color = Abs.colors.textPrimary,
                    maxLines = 1, softWrap = false,
                    modifier = Modifier.align(Alignment.TopStart)
                        .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                        .onSizeChanged { textW = it.width }
                        .graphicsLayer {
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                            val sc = 1f + (colScale - 1f) * p
                            scaleX = sc; scaleY = sc
                            translationX = expX + (colX - expX) * p
                            translationY = expY + (colY - expY) * p
                        }
                )
            }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(0.6.dp)
                    .graphicsLayer { alpha = ((p - 0.7f) / 0.3f).coerceIn(0f, 1f) }.background(Abs.colors.divider)
            )
        }
    }
}

/** Top of the big title (bar height + LargeTitle's top padding); the collapse distance follows from it. */
val TITLE_EXPANDED_TOP = 84.dp

private fun Modifier.androidx_graphicsAlpha(a: Float): Modifier =
    this.then(Modifier.graphicsLayer { alpha = a; translationY = (1f - a) * 12f })

@Composable
fun IconAction(icon: ImageVector, description: String, tint: Color = Abs.colors.textPrimary, enabled: Boolean = true, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled) { haptics(Haptic.Tap); onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, tint = if (enabled) tint else tint.copy(alpha = 0.35f), modifier = Modifier.size(24.dp))
    }
}

/** Grouped rounded container used by settings, details and lists. */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(if (Abs.colors.isDark) Abs.colors.backgroundSecondary else Abs.colors.surface)
    ) { content() }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text.uppercase(), style = MaterialTheme.typography.labelSmall, color = Abs.colors.textSecondary,
        modifier = Modifier.padding(start = 30.dp, end = 30.dp, top = 22.dp, bottom = 8.dp)
    )
}

@Composable
fun InsetDivider(start: Dp = 20.dp) {
    Box(Modifier.fillMaxWidth().padding(start = start, end = 20.dp).height(0.6.dp).background(Abs.colors.divider))
}

@Composable
fun SettingsRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = Abs.colors.accent,
    subtitleColor: Color = Abs.colors.textSecondary,
    showChevron: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    haptic: Haptic? = Haptic.Tap,
    trailing: (@Composable () -> Unit)? = null
) {
    val haptics = rememberHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null && enabled) Modifier.clickable { haptic?.let(haptics); onClick() } else Modifier)
            .padding(horizontal = 20.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(iconTint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, tint = iconTint, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title, style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) Abs.colors.textPrimary else Abs.colors.textSecondary
            )
            if (!subtitle.isNullOrEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = subtitleColor)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp)); trailing()
        } else if (showChevron) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Abs.colors.textSecondary)
        }
    }
}

/** One UI style switch: pill track, white thumb, smooth spring. */
@Composable
fun AbsSwitch(checked: Boolean, enabled: Boolean = true, onCheckedChange: (Boolean) -> Unit) {
    val c = Abs.colors
    val haptics = rememberHaptics()
    val track by animateColorAsState(
        if (checked) c.toggleOn else if (c.isDark) Color(0xFF45464D) else Color(0xFFD5D5DA), label = "track"
    )
    val offset by animateDpAsState(if (checked) 20.dp else 0.dp, spring(stiffness = Spring.StiffnessMediumLow), label = "thumb")
    Box(
        Modifier
            .width(48.dp).height(28.dp)
            .clip(RoundedCornerShape(50))
            .background(if (enabled) track else track.copy(alpha = 0.4f))
            .clickable(enabled = enabled) { haptics(if (checked) Haptic.ToggleOff else Haptic.ToggleOn); onCheckedChange(!checked) }
            .padding(3.dp)
    ) {
        Box(
            Modifier.offset(x = offset).size(22.dp).shadow(2.dp, CircleShape).clip(CircleShape).background(Color.White)
        )
    }
}

@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
    val haptics = rememberHaptics()
    // The row plays the toggle haptic itself, so SettingsRow's generic tap is skipped.
    SettingsRow(title = title, subtitle = subtitle, icon = icon, onClick = { onChange(!checked) }, haptic = if (checked) Haptic.ToggleOff else Haptic.ToggleOn) {
        AbsSwitch(checked, onCheckedChange = onChange)
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(Abs.colors.backgroundSecondary),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = Abs.colors.textSecondary, modifier = Modifier.size(34.dp)) }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = Abs.colors.textPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Abs.colors.textSecondary, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(20.dp)); action() }
    }
}

@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, color: Color = Abs.colors.accent, filled: Boolean = true, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (filled) (if (enabled) color else color.copy(alpha = 0.35f)) else Abs.colors.surfaceHigh)
            .pressable(enabled = enabled, pressedScale = 0.97f, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, style = MaterialTheme.typography.labelLarge,
            color = if (filled) Color.White else color, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FilterChips(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    Row(modifier.padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            val bg by animateColorAsState(if (sel) Abs.colors.navActive else Abs.colors.backgroundSecondary, label = "chip")
            val fg by animateColorAsState(if (sel) Abs.colors.background else Abs.colors.textSecondary, label = "chipText")
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(bg).clickable { if (!sel) haptics(Haptic.Selection); onSelect(i) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) { Text(label, style = MaterialTheme.typography.labelLarge, color = fg) }
        }
    }
}

// ---------------------------------------------------------------- floating navigation

enum class MainTab(val label: String, val icon: ImageVector) {
    Keypad("Keypad", Icons.Rounded.Dialpad),
    Recents("Recents", Icons.Rounded.History),
    Contacts("Contacts", Icons.Rounded.Person),
    Search("Search", Icons.Rounded.Search)
}

/**
 * Floating, pill-shaped bottom navigation. A translucent surface with a soft shadow is used
 * instead of real-time blur, which Compose only supports for a view's own content.
 */
@Composable
fun FloatingNavBar(selected: MainTab, onSelect: (MainTab) -> Unit, modifier: Modifier = Modifier) {
    val c = Abs.colors
    val haptics = rememberHaptics()
    val tabs = MainTab.entries
    BoxWithConstraints(
        modifier
            .padding(horizontal = 22.dp, vertical = 10.dp)
            .fillMaxWidth()
            .height(64.dp)
            .shadow(if (c.isDark) 0.dp else 18.dp, RoundedCornerShape(50), ambientColor = Color(0x33000000), spotColor = Color(0x33000000))
            .clip(RoundedCornerShape(50))
            .background(c.navSurface)
            .background(if (c.isDark) Color(0x10FFFFFF) else Color(0x08000000))
            .padding(5.dp)
    ) {
        val itemW = maxWidth / tabs.size
        val x by animateDpAsState(
            itemW * tabs.indexOf(selected),
            spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow), label = "indicator"
        )
        Box(
            Modifier.offset(x = x).width(itemW).fillMaxHeightCompat()
                .clip(RoundedCornerShape(50))
                .background(if (c.isDark) Color(0x22FFFFFF) else Color(0x12000000))
        )
        Row(Modifier.fillMaxSize()) {
            tabs.forEach { tab ->
                val sel = tab == selected
                val tint by animateColorAsState(if (sel) c.navActive else c.navInactive, label = "tab")
                Column(
                    Modifier.weight(1f).fillMaxHeightCompat().clip(RoundedCornerShape(50))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            if (!sel) haptics(Haptic.Selection)
                            onSelect(tab)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(tab.icon, tab.label, tint = tint, modifier = Modifier.size(22.dp))
                    Text(
                        tab.label, color = tint, fontSize = 11.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

private fun Modifier.fillMaxHeightCompat(): Modifier = this.then(Modifier.fillMaxSize())

// ---------------------------------------------------------------- call buttons

@Composable
fun CallFab(enabled: Boolean, size: Dp = 68.dp, onClick: () -> Unit) {
    val c = Abs.colors
    val bg by animateColorAsState(if (enabled) c.call else c.call.copy(alpha = 0.4f), label = "fab")
    Box(
        Modifier
            .size(size)
            .shadow(if (enabled) 10.dp else 0.dp, CircleShape, spotColor = c.call, ambientColor = c.call)
            .clip(CircleShape)
            .background(bg)
            .pressable(enabled = enabled, pressedScale = 0.9f, haptic = Haptic.Confirm, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Rounded.Call, "Call", tint = Color.White, modifier = Modifier.size(size * 0.42f)) }
}

fun formatDuration(sec: Int): String {
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** Height of the system navigation bar (gesture pill or buttons), which content now scrolls under. */
val navBarInset: Dp
    @Composable get() = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()

/** Bottom padding for the main tabs: room for the floating tab bar plus the system navigation bar. */
val ContentBottomPadding: PaddingValues
    @Composable get() = PaddingValues(bottom = 110.dp + navBarInset)

/** Bottom padding for pushed screens, so the last row can scroll above the system navigation bar. */
val RouteBottomPadding: PaddingValues
    @Composable get() = PaddingValues(bottom = 40.dp + navBarInset)

/**
 * How far a page's large title has scrolled away, 0..1. The small title in [TopActions] fades in as
 * the large one leaves, so the page name is always visible (collapsing header).
 */
@Composable
fun rememberTitleCollapse(state: androidx.compose.foundation.lazy.LazyListState, titleIndex: Int = 0): androidx.compose.runtime.State<Float> {
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The title moves 1:1 with the finger: from 84 dp down to the middle of the 56 dp bar.
    val range = with(density) { (TITLE_EXPANDED_TOP - 18.dp).toPx() }
    return remember(state, titleIndex) {
        androidx.compose.runtime.derivedStateOf {
            when {
                state.firstVisibleItemIndex > titleIndex -> 1f
                state.firstVisibleItemIndex < titleIndex -> 0f
                else -> (state.firstVisibleItemScrollOffset / range).coerceIn(0f, 1f)
            }
        }
    }
}
