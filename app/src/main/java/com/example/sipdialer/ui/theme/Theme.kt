package com.example.sipdialer.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.sipdialer.data.preferences.ThemeMode

/** One UI inspired palette. Light and dark are designed separately, not inverted. */
@Immutable
data class AbsColors(
    val isDark: Boolean,
    val background: Color,
    val backgroundSecondary: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val call: Color,
    val callPressed: Color,
    val end: Color,
    val missed: Color,
    val accent: Color,
    val navActive: Color,
    val navInactive: Color,
    val navSurface: Color,
    val keyPressed: Color,
    val toggleOn: Color,
    val warning: Color
)

val LightAbs = AbsColors(
    isDark = false,
    background = Color(0xFFFFFFFF),
    backgroundSecondary = Color(0xFFF7F7F9),
    surface = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFF0F0F3),
    textPrimary = Color(0xFF17171A),
    textSecondary = Color(0xFF77777D),
    divider = Color(0xFFEAEAEA),
    call = Color(0xFF2DBE60),
    callPressed = Color(0xFF25A653),
    end = Color(0xFFF2453D),
    missed = Color(0xFFE5393B),
    accent = Color(0xFF3E91FF),
    navActive = Color(0xFF202124),
    navInactive = Color(0xFF85858B),
    navSurface = Color(0xE6FFFFFF),
    keyPressed = Color(0xFFEDEDF0),
    toggleOn = Color(0xFF3E91FF),
    warning = Color(0xFFF5A623)
)

val DarkAbs = AbsColors(
    isDark = true,
    background = Color(0xFF101114),
    backgroundSecondary = Color(0xFF1B1C21),
    surface = Color(0xFF24252B),
    surfaceHigh = Color(0xFF2E2F36),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFFA4A5AC),
    divider = Color(0xFF303138),
    call = Color(0xFF35C86B),
    callPressed = Color(0xFF2DAE5D),
    end = Color(0xFFFF5A52),
    missed = Color(0xFFFF6B61),
    accent = Color(0xFF5AA4FF),
    navActive = Color(0xFFF5F5F7),
    navInactive = Color(0xFF8C8D94),
    navSurface = Color(0xE624252B),
    keyPressed = Color(0xFF2A2B31),
    toggleOn = Color(0xFF5AA4FF),
    warning = Color(0xFFFFB547)
)

val LocalAbsColors = staticCompositionLocalOf { LightAbs }

object Abs {
    val colors: AbsColors @Composable get() = LocalAbsColors.current
}

private val Sans = FontFamily.SansSerif

val AbsTypography = Typography(
    displayLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Light, fontSize = 40.sp, letterSpacing = 0.5.sp),
    headlineLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 34.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 15.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 13.sp),
    labelSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.6.sp)
)

@Composable
fun AbsPhoneTheme(
    mode: ThemeMode = ThemeMode.System,
    dynamicColor: Boolean = false,
    accent: com.example.sipdialer.data.preferences.AccentOption = com.example.sipdialer.data.preferences.AccentOption.Default,
    content: @Composable () -> Unit
) {
    val dark = when (mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    var abs = if (dark) DarkAbs else LightAbs
    val ctx = LocalContext.current
    if (dynamicColor && Build.VERSION.SDK_INT >= 31) {
        // Dynamic colour only tints accents; surfaces keep the One UI inspired neutrals.
        val dyn = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        abs = abs.copy(accent = dyn.primary, toggleOn = dyn.primary)
    }
    if (accent != com.example.sipdialer.data.preferences.AccentOption.Default) {
        // Premium theme colour: only the accent changes; surfaces and layout stay the same.
        val a = Color(if (dark) accent.dark else accent.light)
        abs = abs.copy(accent = a, toggleOn = a)
    }
    val scheme = if (dark) {
        darkColorScheme(
            primary = abs.accent, onPrimary = Color.White, background = abs.background, onBackground = abs.textPrimary,
            surface = abs.background, onSurface = abs.textPrimary, surfaceVariant = abs.surface,
            onSurfaceVariant = abs.textSecondary, outline = abs.divider, error = abs.end,
            surfaceContainerHigh = abs.surface, surfaceContainer = abs.surface, surfaceContainerHighest = abs.surfaceHigh
        )
    } else {
        lightColorScheme(
            primary = abs.accent, onPrimary = Color.White, background = abs.background, onBackground = abs.textPrimary,
            surface = abs.background, onSurface = abs.textPrimary, surfaceVariant = abs.backgroundSecondary,
            onSurfaceVariant = abs.textSecondary, outline = abs.divider, error = abs.end,
            surfaceContainerHigh = abs.surface, surfaceContainer = abs.surface, surfaceContainerHighest = abs.surfaceHigh
        )
    }
    CompositionLocalProvider(LocalAbsColors provides abs) {
        MaterialTheme(colorScheme = scheme, typography = AbsTypography, content = content)
    }
}
