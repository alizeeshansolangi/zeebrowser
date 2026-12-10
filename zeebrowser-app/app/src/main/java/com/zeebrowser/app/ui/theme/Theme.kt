package com.zeebrowser.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.zeebrowser.app.data.AccentTheme

val ZeeBg = Color(0xFF0B0E14)
val ZeeSurface = Color(0xFF141923)
val ZeeCard = Color(0xFF1C2331)
val ZeeCardElevated = Color(0xFF232C3D)
val ZeeCardBorder = Color(0xFF2A3447)

val ZeeOledBg = Color(0xFF000000)
val ZeeOledSurface = Color(0xFF0D0D0D)
val ZeeOledCard = Color(0xFF161616)
val ZeeOledBorder = Color(0xFF242424)

val ZeeSky = Color(0xFF0EA5E9)
val ZeeIndigo = Color(0xFF6366F1)
val ZeeIncognitoPurple = Color(0xFF8B5CF6)
val ZeeEmerald = Color(0xFF10B981)
val ZeeAmber = Color(0xFFF59E0B)
val ZeeRose = Color(0xFFE11D48)

data class ZeePalette(
    val bg: Color,
    val surface: Color,
    val card: Color,
    val cardElevated: Color,
    val border: Color,
    val primary: Color,
    val onPrimary: Color,
    val secondary: Color,
    val incognito: Color,
    val textPrimary: Color,
    val textSecondary: Color
)

val LocalZeePalette = staticCompositionLocalOf {
    ZeePalette(
        bg = ZeeBg,
        surface = ZeeSurface,
        card = ZeeCard,
        cardElevated = ZeeCardElevated,
        border = ZeeCardBorder,
        primary = ZeeSky,
        onPrimary = Color.White,
        secondary = ZeeIndigo,
        incognito = ZeeIncognitoPurple,
        textPrimary = Color(0xFFF1F5F9),
        textSecondary = Color(0xFF94A3B8)
    )
}

@Composable
fun ZeeBrowserTheme(
    accentTheme: AccentTheme = AccentTheme.AURORA_CYAN,
    oledBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    val (primary, onPrimary, secondary) = when (accentTheme) {
        AccentTheme.AURORA_CYAN -> Triple(Color(0xFF0EA5E9), Color(0xFF031926), Color(0xFF6366F1))
        AccentTheme.EMERALD_MATRIX -> Triple(Color(0xFF10B981), Color(0xFF032016), Color(0xFF059669))
        AccentTheme.CRIMSON_STEALTH -> Triple(Color(0xFFE11D48), Color.White, Color(0xFFFB7185))
        AccentTheme.ROYAL_GOLD -> Triple(Color(0xFFF59E0B), Color(0xFF241502), Color(0xFFD97706))
    }

    val palette = ZeePalette(
        bg = if (oledBlack) ZeeOledBg else ZeeBg,
        surface = if (oledBlack) ZeeOledSurface else ZeeSurface,
        card = if (oledBlack) ZeeOledCard else ZeeCard,
        cardElevated = if (oledBlack) Color(0xFF1E1E1E) else ZeeCardElevated,
        border = if (oledBlack) ZeeOledBorder else ZeeCardBorder,
        primary = primary,
        onPrimary = onPrimary,
        secondary = secondary,
        incognito = ZeeIncognitoPurple,
        textPrimary = Color(0xFFF1F5F9),
        textSecondary = Color(0xFF94A3B8)
    )

    val colors = darkColorScheme(
        primary = palette.primary,
        onPrimary = palette.onPrimary,
        secondary = palette.secondary,
        onSecondary = Color.White,
        tertiary = ZeeEmerald,
        background = palette.bg,
        onBackground = palette.textPrimary,
        surface = palette.surface,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.card,
        onSurfaceVariant = palette.textSecondary,
        outline = palette.border,
        error = ZeeRose
    )

    CompositionLocalProvider(LocalZeePalette provides palette) {
        MaterialTheme(
            colorScheme = colors,
            content = content
        )
    }
}
