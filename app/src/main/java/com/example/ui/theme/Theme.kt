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

@Immutable
data class MeshAccentColors(
    val verified: Color,
    val verifiedContainer: Color,
    val relayAmber: Color,
    val relayAmberContainer: Color,
    val cardBorder: Color,
    val surfaceRaised: Color,
)

val LocalMeshAccents = staticCompositionLocalOf {
    MeshAccentColors(
        verified = EmeraldPulse,
        verifiedContainer = EmeraldSoft,
        relayAmber = SignalAmber,
        relayAmberContainer = SignalAmberSoft,
        cardBorder = SlateOutline,
        surfaceRaised = SlateSurfaceRaised,
    )
}

private val MeshShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun MeshLinkTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    accentPreset: MeshAccentPreset = MeshAccentPreset.CYAN,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = accentPreset.darkPrimary,
            onPrimary = accentPreset.darkOnPrimary,
            primaryContainer = accentPreset.darkContainer,
            onPrimaryContainer = accentPreset.darkOnContainer,
            secondary = SignalAmber,
            onSecondary = SignalAmberDark,
            secondaryContainer = SignalAmberSoft,
            onSecondaryContainer = SignalAmber,
            tertiary = EmeraldPulse,
            onTertiary = Color(0xFF00281A),
            tertiaryContainer = EmeraldSoft,
            onTertiaryContainer = EmeraldPulse,
            background = ObsidianBg,
            onBackground = TextPrimaryDark,
            surface = SlateSurface,
            onSurface = TextPrimaryDark,
            surfaceVariant = SlateSurfaceHigh,
            onSurfaceVariant = TextSecondaryDark,
            outline = SlateOutline,
            outlineVariant = SlateOutlineSubtle,
            error = CoralAlert,
            errorContainer = CoralSoft,
            onErrorContainer = CoralAlert,
        )
    } else {
        lightColorScheme(
            primary = accentPreset.lightPrimary,
            onPrimary = accentPreset.lightOnPrimary,
            primaryContainer = accentPreset.lightContainer,
            onPrimaryContainer = accentPreset.lightOnContainer,
            secondary = AmberLight,
            onSecondary = Color.White,
            secondaryContainer = AmberContainerLight,
            onSecondaryContainer = Color(0xFF422700),
            tertiary = EmeraldLight,
            onTertiary = Color.White,
            tertiaryContainer = EmeraldContainerLight,
            onTertiaryContainer = Color(0xFF003824),
            background = DaylightBg,
            onBackground = TextPrimaryLight,
            surface = DaylightSurface,
            onSurface = TextPrimaryLight,
            surfaceVariant = DaylightSurfaceRaised,
            onSurfaceVariant = TextSecondaryLight,
            outline = DaylightOutline,
            outlineVariant = DaylightSurfaceHigh,
            error = CoralLight,
            onError = Color.White,
        )
    }

    val accents = if (darkTheme) {
        MeshAccentColors(
            verified = EmeraldPulse,
            verifiedContainer = EmeraldSoft,
            relayAmber = SignalAmber,
            relayAmberContainer = SignalAmberSoft,
            cardBorder = SlateOutline,
            surfaceRaised = SlateSurfaceRaised,
        )
    } else {
        MeshAccentColors(
            verified = EmeraldLight,
            verifiedContainer = EmeraldContainerLight,
            relayAmber = AmberLight,
            relayAmberContainer = AmberContainerLight,
            cardBorder = DaylightOutline,
            surfaceRaised = DaylightSurfaceRaised,
        )
    }

    CompositionLocalProvider(LocalMeshAccents provides accents) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MeshTypography,
            shapes = MeshShapes,
            content = content,
        )
    }
}

object MeshThemeExtras {
    val accents: MeshAccentColors
        @Composable get() = LocalMeshAccents.current
}
