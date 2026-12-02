package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val GrimorioDarkColorScheme = darkColorScheme(
    primary = BurnishedGold,
    onPrimary = DarkBronzeInk,
    primaryContainer = GoldContainerDark,
    onPrimaryContainer = GoldContainerText,
    secondary = ParchmentCream,
    onSecondary = ObsidianInk,
    secondaryContainer = DeepBronzeSurface,
    onSecondaryContainer = ParchmentCream,
    tertiary = WaxCrimson,
    onTertiary = Color.White,
    tertiaryContainer = DeepCrimsonContainer,
    onTertiaryContainer = CrimsonText,
    background = ObsidianInk,
    onBackground = ParchmentCream,
    surface = CharcoalParchment,
    onSurface = ParchmentCream,
    surfaceVariant = AgedVellum,
    onSurfaceVariant = MutedParchment,
    surfaceContainerLowest = ObsidianInk,
    surfaceContainerLow = CharcoalParchment,
    surfaceContainer = AgedVellum,
    surfaceContainerHigh = WarmSlateVellum,
    surfaceContainerHighest = DeepBronzeSurface,
    outline = TarnishedBrass,
    outlineVariant = BrassDivider,
    error = WaxCrimson,
    onError = Color.White,
)

private val GrimorioHighContrastColorScheme = GrimorioDarkColorScheme.copy(
    background = Color(0xFF080706),
    surface = Color(0xFF120F0C),
    onBackground = Color(0xFFFBF3E4),
    onSurface = Color(0xFFFBF3E4),
    onSurfaceVariant = Color(0xFFDCCCB0),
    outline = BurnishedGold,
)

val GrimorioShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun GrimorioTheme(
    highContrast: Boolean = false,
    fontScaleMultiplier: Float = 1.0f,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (highContrast) GrimorioHighContrastColorScheme else GrimorioDarkColorScheme
    val typography = buildGrimorioTypography(fontScaleMultiplier)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = GrimorioShapes,
        content = content,
    )
}
