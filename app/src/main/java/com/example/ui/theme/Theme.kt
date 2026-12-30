package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DiydorLightColorScheme = lightColorScheme(
    primary = SamarkandTeal,
    onPrimary = Color.White,
    primaryContainer = TurquoiseSoftContainer,
    onPrimaryContainer = TurquoiseOnContainer,
    secondary = WarmTerracotta,
    onSecondary = Color.White,
    secondaryContainer = WarmAmberContainer,
    onSecondaryContainer = OnWarmAmberContainer,
    tertiary = TurquoiseAccent,
    onTertiary = Color.White,
    background = IvoryCanvas,
    onBackground = SlateInk,
    surface = PureWhiteSurface,
    onSurface = SlateInk,
    surfaceVariant = IvorySurfaceLow,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = PureWhiteSurface,
    surfaceContainerLow = IvorySurfaceLow,
    surfaceContainer = IvoryCanvas,
    surfaceContainerHigh = IvorySurfaceHigh,
    surfaceContainerHighest = OutlineSandLight,
    outline = OutlineSand,
    outlineVariant = OutlineSandLight,
    error = CoralError,
    onError = Color.White,
    errorContainer = CoralErrorContainer,
    onErrorContainer = OnCoralErrorContainer
)

private val DiydorDarkColorScheme = darkColorScheme(
    primary = TurquoiseLight,
    onPrimary = Color(0xFF003738),
    primaryContainer = SamarkandTealDark,
    onPrimaryContainer = TurquoiseSoftContainer,
    secondary = ApricotGold,
    onSecondary = Color(0xFF4B2108),
    secondaryContainer = Color(0xFF6B3219),
    onSecondaryContainer = WarmAmberContainer,
    tertiary = TurquoiseAccent,
    onTertiary = Color(0xFF003738),
    background = MidnightCanvas,
    onBackground = MistInk,
    surface = MidnightSurface,
    onSurface = MistInk,
    surfaceVariant = MidnightSurfaceLow,
    onSurfaceVariant = MistMuted,
    surfaceContainerLowest = MidnightCanvas,
    surfaceContainerLow = MidnightSurfaceLow,
    surfaceContainer = MidnightSurface,
    surfaceContainerHigh = MidnightSurfaceHigh,
    surfaceContainerHighest = MidnightOutline,
    outline = MidnightOutline,
    outlineVariant = MidnightOutlineLight,
    error = CoralErrorDark,
    onError = Color(0xFF601410),
    errorContainer = CoralErrorContainerDark,
    onErrorContainer = CoralErrorContainer
)

val DiydorShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Immutable
data class DiydorChatColors(
    val outgoingBubble: Color,
    val outgoingBubbleText: Color,
    val outgoingBubbleMeta: Color,
    val incomingBubble: Color,
    val incomingBubbleText: Color,
    val incomingBubbleMeta: Color,
    val chatBackdrop: Color,
    val chatPatternTint: Color,
    val onlineDot: Color,
    val surfaceBorder: Color
)

private val LightChatColors = DiydorChatColors(
    outgoingBubble = OutgoingBubbleLight,
    outgoingBubbleText = OutgoingBubbleTextLight,
    outgoingBubbleMeta = Color(0xCCF0FAF9),
    incomingBubble = IncomingBubbleLight,
    incomingBubbleText = IncomingBubbleTextLight,
    incomingBubbleMeta = SlateMuted,
    chatBackdrop = IvorySurfaceLow,
    chatPatternTint = Color(0x110B6E75),
    onlineDot = Color(0xFF2FA36B),
    surfaceBorder = OutlineSandLight
)

private val DarkChatColors = DiydorChatColors(
    outgoingBubble = OutgoingBubbleDark,
    outgoingBubbleText = OutgoingBubbleTextDark,
    outgoingBubbleMeta = Color(0xCCE6F7F6),
    incomingBubble = IncomingBubbleDark,
    incomingBubbleText = IncomingBubbleTextDark,
    incomingBubbleMeta = MistMuted,
    chatBackdrop = MidnightCanvas,
    chatPatternTint = Color(0x1A4CC9C2),
    onlineDot = Color(0xFF4ADE80),
    surfaceBorder = MidnightOutlineLight
)

val LocalDiydorChatColors = staticCompositionLocalOf { LightChatColors }

@Composable
fun DiydorTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DiydorDarkColorScheme else DiydorLightColorScheme
    val chatColors = if (darkTheme) DarkChatColors else LightChatColors

    CompositionLocalProvider(LocalDiydorChatColors provides chatColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DiydorTypography,
            shapes = DiydorShapes,
            content = content
        )
    }
}
