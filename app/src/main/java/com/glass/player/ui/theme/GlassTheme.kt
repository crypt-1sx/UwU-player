package com.glass.player.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ─────────────────────────────────────────────
//  Glass color tokens
// ─────────────────────────────────────────────
object GlassColors {
    // Surfaces — layered frosted glass
    val surfaceUltraThin  = Color(0x1AFFFFFF)   // 10% white
    val surfaceThin       = Color(0x26FFFFFF)   // 15% white
    val surfaceMid        = Color(0x40FFFFFF)   // 25% white
    val surfaceThick      = Color(0x66FFFFFF)   // 40% white

    // Borders — hairline glow
    val borderSubtle      = Color(0x33FFFFFF)   // 20% white
    val borderGlow        = Color(0x80FFFFFF)   // 50% white

    // Text
    val textPrimary       = Color(0xFFFFFFFF)
    val textSecondary     = Color(0xB3FFFFFF)   // 70% white
    val textTertiary      = Color(0x80FFFFFF)   // 50% white

    // Accent — applied dynamically from Palette
    val accentDefault     = Color(0xFF7B61FF)   // fallback violet

    // Scrim / overlay for blur backing
    val scrimDark         = Color(0x33000000)

    // Progress track
    val trackBackground   = Color(0x33FFFFFF)
    val trackFilled       = Color(0xFFFFFFFF)
}

// ─────────────────────────────────────────────
//  Glass shape tokens
// ─────────────────────────────────────────────
object GlassShapes {
    val cardRadius        : Dp = 28.dp
    val pillRadius        : Dp = 50.dp
    val buttonRadius      : Dp = 20.dp
    val smallRadius       : Dp = 16.dp
    val albumArtRadius    : Dp = 20.dp
    val miniPlayerRadius  : Dp = 24.dp
}

// ─────────────────────────────────────────────
//  Glass elevation / shadow tokens
// ─────────────────────────────────────────────
object GlassElevation {
    val card              : Dp = 24.dp
    val miniPlayer        : Dp = 16.dp
    val button            : Dp = 8.dp
}

// ─────────────────────────────────────────────
//  Typography
// ─────────────────────────────────────────────
object GlassTypography {
    val titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        letterSpacing = (-0.5).sp,
        color = GlassColors.textPrimary
    )
    val titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        letterSpacing = (-0.3).sp,
        color = GlassColors.textPrimary
    )
    val bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        color = GlassColors.textPrimary
    )
    val bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        color = GlassColors.textSecondary
    )
    val bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        color = GlassColors.textSecondary
    )
    val labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.5.sp,
        color = GlassColors.textTertiary
    )
    val timeCode = TextStyle(
        fontWeight = FontWeight.Light,
        fontSize = 12.sp,
        letterSpacing = 0.8.sp,
        color = GlassColors.textTertiary,
        fontFamily = FontFamily.Monospace
    )
}
