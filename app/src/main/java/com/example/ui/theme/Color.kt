package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Tactical Dark Field Palette (Base Surfaces)
val ObsidianBg = Color(0xFF090D12)
val SlateSurface = Color(0xFF101720)
val SlateSurfaceRaised = Color(0xFF16202C)
val SlateSurfaceHigh = Color(0xFF1E2B3A)
val SlateOutline = Color(0xFF263547)
val SlateOutlineSubtle = Color(0xFF1B2735)

val PhosphorCyan = Color(0xFF2EE6D6)
val PhosphorCyanDark = Color(0xFF003733)
val PhosphorCyanSoft = Color(0xFF113538)

val SignalAmber = Color(0xFFF5A623)
val SignalAmberDark = Color(0xFF3E2600)
val SignalAmberSoft = Color(0xFF2F220D)

val EmeraldPulse = Color(0xFF38D39F)
val EmeraldSoft = Color(0xFF102E24)

val CoralAlert = Color(0xFFFF6B6B)
val CoralSoft = Color(0xFF3A161A)

val TextPrimaryDark = Color(0xFFEAF2F8)
val TextSecondaryDark = Color(0xFF93A6B8)

// Daylight Field Light Palette (Base Surfaces)
val DaylightBg = Color(0xFFF3F6F9)
val DaylightSurface = Color(0xFFFFFFFF)
val DaylightSurfaceRaised = Color(0xFFEBF0F5)
val DaylightSurfaceHigh = Color(0xFFDFE7EF)
val DaylightOutline = Color(0xFFC8D5E2)

val TealPrimaryLight = Color(0xFF00796E)
val TealContainerLight = Color(0xFFC8F3EC)
val AmberLight = Color(0xFFB36B00)
val AmberContainerLight = Color(0xFFFFE5B8)
val EmeraldLight = Color(0xFF0B8059)
val EmeraldContainerLight = Color(0xFFD2F5E8)
val CoralLight = Color(0xFFC63939)
val TextPrimaryLight = Color(0xFF101922)
val TextSecondaryLight = Color(0xFF526577)

enum class MeshAccentPreset(
    val id: String,
    val label: String,
    val darkPrimary: Color,
    val darkOnPrimary: Color,
    val darkContainer: Color,
    val darkOnContainer: Color,
    val lightPrimary: Color,
    val lightOnPrimary: Color,
    val lightContainer: Color,
    val lightOnContainer: Color,
) {
    CYAN(
        id = "cyan",
        label = "Cyan",
        darkPrimary = Color(0xFF2EE6D6),
        darkOnPrimary = Color(0xFF003733),
        darkContainer = Color(0xFF113538),
        darkOnContainer = Color(0xFF2EE6D6),
        lightPrimary = Color(0xFF00796E),
        lightOnPrimary = Color.White,
        lightContainer = Color(0xFFC8F3EC),
        lightOnContainer = Color(0xFF003731),
    ),
    EMERALD(
        id = "emerald",
        label = "Emerald",
        darkPrimary = Color(0xFF38D39F),
        darkOnPrimary = Color(0xFF003020),
        darkContainer = Color(0xFF103227),
        darkOnContainer = Color(0xFF38D39F),
        lightPrimary = Color(0xFF0B8059),
        lightOnPrimary = Color.White,
        lightContainer = Color(0xFFD2F5E8),
        lightOnContainer = Color(0xFF003824),
    ),
    AMBER(
        id = "amber",
        label = "Amber",
        darkPrimary = Color(0xFFF5A623),
        darkOnPrimary = Color(0xFF3A2200),
        darkContainer = Color(0xFF33230C),
        darkOnContainer = Color(0xFFF5A623),
        lightPrimary = Color(0xFFB36B00),
        lightOnPrimary = Color.White,
        lightContainer = Color(0xFFFFE5B8),
        lightOnContainer = Color(0xFF422700),
    ),
    COBALT(
        id = "cobalt",
        label = "Cobalt",
        darkPrimary = Color(0xFF5CA9FF),
        darkOnPrimary = Color(0xFF002B5C),
        darkContainer = Color(0xFF122843),
        darkOnContainer = Color(0xFF7BB9FF),
        lightPrimary = Color(0xFF1D63C9),
        lightOnPrimary = Color.White,
        lightContainer = Color(0xFFD7E6FF),
        lightOnContainer = Color(0xFF002E6E),
    ),
    CRIMSON(
        id = "crimson",
        label = "Coral",
        darkPrimary = Color(0xFFFF7A7A),
        darkOnPrimary = Color(0xFF490D12),
        darkContainer = Color(0xFF3B191D),
        darkOnContainer = Color(0xFFFF8C8C),
        lightPrimary = Color(0xFFC63939),
        lightOnPrimary = Color.White,
        lightContainer = Color(0xFFFFDCDC),
        lightOnContainer = Color(0xFF5C0C0C),
    ),
    VIOLET(
        id = "violet",
        label = "Violet",
        darkPrimary = Color(0xFFB892FF),
        darkOnPrimary = Color(0xFF2D0A6E),
        darkContainer = Color(0xFF251A3E),
        darkOnContainer = Color(0xFFC8ABFF),
        lightPrimary = Color(0xFF6B3CC9),
        lightOnPrimary = Color.White,
        lightContainer = Color(0xFFEBDDFF),
        lightOnContainer = Color(0xFF341078),
    );

    companion object {
        fun fromId(id: String?): MeshAccentPreset =
            entries.firstOrNull { it.id == id } ?: CYAN
    }
}

enum class AppThemeMode(val id: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromId(id: String?): AppThemeMode =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}
