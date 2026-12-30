package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val ColorHigh = androidx.compose.ui.graphics.Color(0xFF282E3E)

private val CineLinkDarkColorScheme = darkColorScheme(
    primary = CinemaAmber,
    onPrimary = ObsidianBlack,
    primaryContainer = CinemaAmberDim,
    onPrimaryContainer = CinemaAmberBright,
    secondary = SignalCyan,
    onSecondary = ObsidianBlack,
    secondaryContainer = SignalCyanDim,
    onSecondaryContainer = SignalCyan,
    tertiary = LinkEmerald,
    onTertiary = ObsidianBlack,
    tertiaryContainer = LinkEmeraldDim,
    onTertiaryContainer = LinkEmerald,
    error = TallyRed,
    onError = TextPrimary,
    errorContainer = TallyRedDim,
    onErrorContainer = TallyRed,
    background = ObsidianBlack,
    onBackground = TextPrimary,
    surface = GraphiteSurface,
    onSurface = TextPrimary,
    surfaceVariant = ElevatedSurface,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianBlack,
    surfaceContainerLow = GraphiteSurface,
    surfaceContainer = ElevatedSurface,
    surfaceContainerHigh = HighSurface,
    surfaceContainerHighest = ColorHigh,
    outline = CardStroke,
    outlineVariant = DividerSubtle,
)

private val CineLinkShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun CineLinkTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = false
            insetsController.isAppearanceLightNavigationBars = false
        }
    }

    MaterialTheme(
        colorScheme = CineLinkDarkColorScheme,
        typography = CineLinkTypography,
        shapes = CineLinkShapes,
        content = content
    )
}
