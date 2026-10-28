package com.example.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color

enum class AuraThemePalette(
    val id: String,
    val title: String,
    val subtitle: String,
    val primaryPreviewColor: Color,
    val secondaryPreviewColor: Color
) {
    ORANGE_WHITE(
        id = "ORANGE_WHITE",
        title = "Orange + White",
        subtitle = "PocketPal warm terracotta & crisp white",
        primaryPreviewColor = PocketOrangePrimaryLight,
        secondaryPreviewColor = Color.White
    ),
    SKY_BLUE_WHITE(
        id = "SKY_BLUE_WHITE",
        title = "Sky Blue + White",
        subtitle = "Luminous sky blue & pure white",
        primaryPreviewColor = SkyBluePrimaryLight,
        secondaryPreviewColor = Color.White
    ),
    GRAY_WHITE(
        id = "GRAY_WHITE",
        title = "Gray + White",
        subtitle = "Minimalist slate gray & crisp white",
        primaryPreviewColor = StudioGrayPrimaryLight,
        secondaryPreviewColor = Color.White
    );

    companion object {
        fun fromId(id: String?): AuraThemePalette {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: ORANGE_WHITE
        }
    }
}

enum class AuraThemeMode(val id: String, val label: String) {
    SYSTEM("SYSTEM", "System"),
    LIGHT("LIGHT", "Light"),
    DARK("DARK", "Dark");

    companion object {
        fun fromId(id: String?): AuraThemeMode {
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SYSTEM
        }
    }
}

// ---------------------------------------------------------------------------
// 1. Orange + White (Light & Dark)
// ---------------------------------------------------------------------------
private val OrangeWhiteLightScheme = lightColorScheme(
    primary = PocketOrangePrimaryLight,
    onPrimary = Color.White,
    primaryContainer = PocketOrangeContainerLight,
    onPrimaryContainer = PocketOrangeOnContainerLight,
    secondary = PocketOrangeAccentLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE4D1),
    onSecondaryContainer = PocketOrangeOnContainerLight,
    tertiary = Color(0xFFD97706),
    onTertiary = Color.White,
    background = PocketOrangeBgLight,
    onBackground = Color(0xFF1C1410),
    surface = PocketOrangeSurfaceLight,
    onSurface = Color(0xFF1C1410),
    surfaceVariant = PocketOrangeSurfaceVariantLight,
    onSurfaceVariant = Color(0xFF5C473B),
    surfaceContainerHigh = Color(0xFFFFE8D6)
)

private val OrangeWhiteDarkScheme = darkColorScheme(
    primary = PocketOrangePrimaryDark,
    onPrimary = Color(0xFF2B0E00),
    primaryContainer = PocketOrangeContainerDark,
    onPrimaryContainer = PocketOrangeOnContainerDark,
    secondary = Color(0xFFFFAB7B),
    onSecondary = Color(0xFF331400),
    secondaryContainer = Color(0xFF471F0A),
    onSecondaryContainer = Color(0xFFFFDBCC),
    tertiary = Color(0xFFFBBF24),
    onTertiary = Color(0xFF291800),
    background = PocketOrangeBgDark,
    onBackground = Color(0xFFFAF5F0),
    surface = PocketOrangeSurfaceDark,
    onSurface = Color(0xFFFAF5F0),
    surfaceVariant = PocketOrangeSurfaceVariantDark,
    onSurfaceVariant = Color(0xFFD6C5BA),
    surfaceContainerHigh = Color(0xFF342B26)
)

// ---------------------------------------------------------------------------
// 2. Sky Blue + White (Light & Dark)
// ---------------------------------------------------------------------------
private val SkyBlueWhiteLightScheme = lightColorScheme(
    primary = SkyBluePrimaryLight,
    onPrimary = Color.White,
    primaryContainer = SkyBlueContainerLight,
    onPrimaryContainer = SkyBlueOnContainerLight,
    secondary = SkyBlueAccentLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFBAE6FD),
    onSecondaryContainer = SkyBlueOnContainerLight,
    tertiary = Color(0xFF0D9488),
    onTertiary = Color.White,
    background = SkyBlueBgLight,
    onBackground = Color(0xFF0F172A),
    surface = SkyBlueSurfaceLight,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = SkyBlueSurfaceVariantLight,
    onSurfaceVariant = Color(0xFF334155),
    surfaceContainerHigh = Color(0xFFDDF0FA)
)

private val SkyBlueWhiteDarkScheme = darkColorScheme(
    primary = SkyBluePrimaryDark,
    onPrimary = Color(0xFF002B42),
    primaryContainer = SkyBlueContainerDark,
    onPrimaryContainer = SkyBlueOnContainerDark,
    secondary = Color(0xFF7DD3FC),
    onSecondary = Color(0xFF082F49),
    secondaryContainer = Color(0xFF0C4A6E),
    onSecondaryContainer = Color(0xFFE0F2FE),
    tertiary = Color(0xFF2DD4BF),
    onTertiary = Color(0xFF002924),
    background = SkyBlueBgDark,
    onBackground = Color(0xFFF1F5F9),
    surface = SkyBlueSurfaceDark,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = SkyBlueSurfaceVariantDark,
    onSurfaceVariant = Color(0xFFCBD5E1),
    surfaceContainerHigh = Color(0xFF263449)
)

// ---------------------------------------------------------------------------
// 3. Gray + White (Light & Dark)
// ---------------------------------------------------------------------------
private val GrayWhiteLightScheme = lightColorScheme(
    primary = StudioGrayPrimaryLight,
    onPrimary = Color.White,
    primaryContainer = StudioGrayContainerLight,
    onPrimaryContainer = StudioGrayOnContainerLight,
    secondary = StudioGrayAccentLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF1E293B),
    tertiary = Color(0xFF64748B),
    onTertiary = Color.White,
    background = StudioGrayBgLight,
    onBackground = Color(0xFF0F172A),
    surface = StudioGraySurfaceLight,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = StudioGraySurfaceVariantLight,
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerHigh = Color(0xFFE2E8F0)
)

private val GrayWhiteDarkScheme = darkColorScheme(
    primary = StudioGrayPrimaryDark,
    onPrimary = Color(0xFF111827),
    primaryContainer = StudioGrayContainerDark,
    onPrimaryContainer = StudioGrayOnContainerDark,
    secondary = Color(0xFFCBD5E1),
    onSecondary = Color(0xFF1E293B),
    secondaryContainer = Color(0xFF3F3F46),
    onSecondaryContainer = Color(0xFFF8FAFC),
    tertiary = Color(0xFF94A3B8),
    onTertiary = Color(0xFF0F172A),
    background = StudioGrayBgDark,
    onBackground = Color(0xFFF8FAFC),
    surface = StudioGraySurfaceDark,
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = StudioGraySurfaceVariantDark,
    onSurfaceVariant = Color(0xFFA1A1AA),
    surfaceContainerHigh = Color(0xFF2E2E34)
)

@Composable
private fun animateColorScheme(target: ColorScheme): ColorScheme {
    val spec = tween<Color>(durationMillis = 360, easing = FastOutSlowInEasing)
    val primary by animateColorAsState(target.primary, spec, label = "primary")
    val onPrimary by animateColorAsState(target.onPrimary, spec, label = "onPrimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, spec, label = "primaryContainer")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, spec, label = "onPrimaryContainer")
    val secondary by animateColorAsState(target.secondary, spec, label = "secondary")
    val onSecondary by animateColorAsState(target.onSecondary, spec, label = "onSecondary")
    val secondaryContainer by animateColorAsState(target.secondaryContainer, spec, label = "secondaryContainer")
    val onSecondaryContainer by animateColorAsState(target.onSecondaryContainer, spec, label = "onSecondaryContainer")
    val tertiary by animateColorAsState(target.tertiary, spec, label = "tertiary")
    val onTertiary by animateColorAsState(target.onTertiary, spec, label = "onTertiary")
    val background by animateColorAsState(target.background, spec, label = "background")
    val onBackground by animateColorAsState(target.onBackground, spec, label = "onBackground")
    val surface by animateColorAsState(target.surface, spec, label = "surface")
    val onSurface by animateColorAsState(target.onSurface, spec, label = "onSurface")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, spec, label = "surfaceVariant")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, spec, label = "onSurfaceVariant")
    val surfaceContainerHigh by animateColorAsState(target.surfaceContainerHigh, spec, label = "surfaceContainerHigh")

    return target.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant,
        surfaceContainerHigh = surfaceContainerHigh
    )
}

@Composable
fun AuraTheme(
    palette: AuraThemePalette = AuraThemePalette.ORANGE_WHITE,
    themeMode: AuraThemeMode = AuraThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        AuraThemeMode.SYSTEM -> systemDark
        AuraThemeMode.LIGHT -> false
        AuraThemeMode.DARK -> true
    }

    val targetScheme = when (palette) {
        AuraThemePalette.ORANGE_WHITE -> if (useDark) OrangeWhiteDarkScheme else OrangeWhiteLightScheme
        AuraThemePalette.SKY_BLUE_WHITE -> if (useDark) SkyBlueWhiteDarkScheme else SkyBlueWhiteLightScheme
        AuraThemePalette.GRAY_WHITE -> if (useDark) GrayWhiteDarkScheme else GrayWhiteLightScheme
    }

    val animatedScheme = animateColorScheme(targetScheme)

    MaterialTheme(
        colorScheme = animatedScheme,
        typography = Typography,
        content = content
    )
}
