package com.example.ui.theme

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

@Immutable
data class StudioExtendedColors(
    val onAirRed: Color,
    val onAirRedContainer: Color,
    val signalEmerald: Color,
    val signalEmeraldContainer: Color,
    val dialAmber: Color,
    val dialAmberContainer: Color,
    val stationBlue: Color,
    val stationBlueContainer: Color
)

val LocalStudioColors = staticCompositionLocalOf {
    StudioExtendedColors(
        onAirRed = BroadcastRed,
        onAirRedContainer = BroadcastRedContainer,
        signalEmerald = SignalEmerald,
        signalEmeraldContainer = SignalEmeraldContainer,
        dialAmber = BroadcastAmber,
        dialAmberContainer = BroadcastAmberContainer,
        stationBlue = BroadcastBlue,
        stationBlueContainer = BroadcastBlueContainer
    )
}

private val StudioDarkColorScheme = darkColorScheme(
    primary = BroadcastAmber,
    onPrimary = Color(0xFF1F1300),
    primaryContainer = BroadcastAmberContainer,
    onPrimaryContainer = BroadcastAmberLight,
    secondary = BroadcastBlue,
    onSecondary = Color(0xFF002438),
    secondaryContainer = BroadcastBlueContainer,
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = SignalEmerald,
    onTertiary = Color(0xFF00281B),
    tertiaryContainer = SignalEmeraldContainer,
    onTertiaryContainer = Color(0xFFA7F3D0),
    error = BroadcastRed,
    onError = Color.White,
    errorContainer = BroadcastRedContainer,
    onErrorContainer = Color(0xFFFECACA),
    background = StudioObsidian,
    onBackground = TextPrimaryDark,
    surface = StudioSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = StudioObsidian,
    surfaceContainerLow = StudioSurface,
    surfaceContainer = StudioSurfaceElevated,
    surfaceContainerHigh = StudioSurfaceHigh,
    outline = StudioOutline,
    outlineVariant = StudioOutlineSubtle
)

private val StudioLightColorScheme = lightColorScheme(
    primary = BroadcastAmberDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFEF3C7),
    onPrimaryContainer = Color(0xFF78350F),
    secondary = BroadcastBlueDeep,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDBEAFE),
    onSecondaryContainer = Color(0xFF1E3A8A),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD1FAE5),
    onTertiaryContainer = Color(0xFF065F46),
    error = BroadcastRedDark,
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF991B1B),
    background = StudioPaper,
    onBackground = TextPrimaryLight,
    surface = StudioCardLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = StudioSurfaceLightHigh,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = StudioPaper,
    surfaceContainerLow = StudioCardLight,
    surfaceContainer = StudioSurfaceLightHigh,
    surfaceContainerHigh = Color(0xFFE2DDD2),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0)
)

val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun RadioGravadorTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme
    val extendedColors = if (darkTheme) {
        StudioExtendedColors(
            onAirRed = BroadcastRedBright,
            onAirRedContainer = BroadcastRedContainer,
            signalEmerald = SignalEmerald,
            signalEmeraldContainer = SignalEmeraldContainer,
            dialAmber = BroadcastAmber,
            dialAmberContainer = BroadcastAmberContainer,
            stationBlue = BroadcastBlue,
            stationBlueContainer = BroadcastBlueContainer
        )
    } else {
        StudioExtendedColors(
            onAirRed = BroadcastRedDark,
            onAirRedContainer = Color(0xFFFEE2E2),
            signalEmerald = Color(0xFF059669),
            signalEmeraldContainer = Color(0xFFD1FAE5),
            dialAmber = BroadcastAmberDark,
            dialAmberContainer = Color(0xFFFEF3C7),
            stationBlue = BroadcastBlueDeep,
            stationBlueContainer = Color(0xFFDBEAFE)
        )
    }

    CompositionLocalProvider(LocalStudioColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = StudioShapes,
            content = content
        )
    }
}
