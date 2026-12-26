package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = EmeraldPrimary,
    onPrimary = Color.White,
    primaryContainer = MintContainer,
    onPrimaryContainer = OnMintContainer,
    secondary = IndigoSecondary,
    onSecondary = Color.White,
    secondaryContainer = IceContainer,
    onSecondaryContainer = OnIceContainer,
    tertiary = TerracottaTertiary,
    onTertiary = Color.White,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = OnAmberContainer,
    background = IvoryCanvas,
    onBackground = DeepInk,
    surface = PureCard,
    onSurface = DeepInk,
    surfaceVariant = ParchmentSurface,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = PureCard,
    surfaceContainerLow = Color(0xFFF6F2EB),
    surfaceContainer = ParchmentSurface,
    surfaceContainerHigh = Color(0xFFEBE4D8),
    surfaceContainerHighest = Color(0xFFE3DACB),
    outline = WarmDivider,
    outlineVariant = Color(0xFFE9E2D6),
    error = DangerRed,
    onError = Color.White,
    errorContainer = DangerContainer,
    onErrorContainer = Color(0xFF69120B),
)

private val DarkColorScheme = darkColorScheme(
    primary = EmeraldLight,
    onPrimary = Color(0xFF00372E),
    primaryContainer = EmeraldDeepContainer,
    onPrimaryContainer = OnEmeraldDeep,
    secondary = IndigoLight,
    onSecondary = Color(0xFF10243E),
    secondaryContainer = IndigoDeepContainer,
    onSecondaryContainer = OnIndigoDeep,
    tertiary = TerracottaLight,
    onTertiary = Color(0xFF471B04),
    tertiaryContainer = TerracottaDeepContainer,
    onTertiaryContainer = OnTerracottaDeep,
    background = NightCanvas,
    onBackground = CreamText,
    surface = NightCard,
    onSurface = CreamText,
    surfaceVariant = NightSurfaceHigh,
    onSurfaceVariant = SlateLight,
    surfaceContainerLowest = Color(0xFF0C1117),
    surfaceContainerLow = Color(0xFF151C25),
    surfaceContainer = NightCard,
    surfaceContainerHigh = NightSurfaceHigh,
    surfaceContainerHighest = Color(0xFF2B394B),
    outline = NightDivider,
    outlineVariant = Color(0xFF243040),
    error = Color(0xFFF97066),
    onError = Color(0xFF4E0A06),
    errorContainer = Color(0xFF551610),
    onErrorContainer = Color(0xFFFECDC9),
)

val PrepBoardShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PrepBoardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = PrepBoardShapes,
        content = content
    )
}
