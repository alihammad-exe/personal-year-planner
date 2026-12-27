package com.agon.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/** Light: Calm & Minimal. Warm paper, ink text, pastel accents. */
val CalmLight = lightColorScheme(
    primary = Color(0xFF46568F), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDFE4F6), onPrimaryContainer = Color(0xFF27335F),
    secondary = Color(0xFF9A5A3C), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF7DFD2), onSecondaryContainer = Color(0xFF5A2F1B),
    tertiary = Color(0xFF3F735C), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD8EADF), onTertiaryContainer = Color(0xFF1F4636),
    background = Color(0xFFFAF7F1), onBackground = Color(0xFF2A2823),
    surface = Color(0xFFFAF7F1), onSurface = Color(0xFF2A2823),
    surfaceVariant = Color(0xFFF1ECE2), onSurfaceVariant = Color(0xFF676157),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFFFFDF9),
    surfaceContainer = Color(0xFFF5F1E8), surfaceContainerHigh = Color(0xFFFDFBF6), surfaceContainerHighest = Color(0xFFEDE7DB),
    outline = Color(0xFF8E877A), outlineVariant = Color(0xFFE4DDCF),
    error = Color(0xFFB23A3A), onError = Color(0xFFFFFFFF), errorContainer = Color(0xFFF9DEDB), onErrorContainer = Color(0xFF6B1D1D),
    inverseSurface = Color(0xFF34312B), inverseOnSurface = Color(0xFFF7F3EB), inversePrimary = Color(0xFFB9C5F2),
)

/** Dark: Midnight. Deep charcoal, soft white text, restrained vivid accents. */
val MidnightDark = darkColorScheme(
    primary = Color(0xFFA9B8F5), onPrimary = Color(0xFF1C2650),
    primaryContainer = Color(0xFF2E3963), onPrimaryContainer = Color(0xFFDDE3FC),
    secondary = Color(0xFFF0AE8E), onSecondary = Color(0xFF4A2310),
    secondaryContainer = Color(0xFF553526), onSecondaryContainer = Color(0xFFFADCCD),
    tertiary = Color(0xFF8FD0B0), onTertiary = Color(0xFF103A28),
    tertiaryContainer = Color(0xFF254B3A), onTertiaryContainer = Color(0xFFCBEBDA),
    background = Color(0xFF14161B), onBackground = Color(0xFFE8E6E1),
    surface = Color(0xFF14161B), onSurface = Color(0xFFE8E6E1),
    surfaceVariant = Color(0xFF22252D), onSurfaceVariant = Color(0xFFA9ABB3),
    surfaceContainerLowest = Color(0xFF101216), surfaceContainerLow = Color(0xFF1A1D23),
    surfaceContainer = Color(0xFF1A1D23), surfaceContainerHigh = Color(0xFF20232B), surfaceContainerHighest = Color(0xFF2A2E37),
    outline = Color(0xFF7D808A), outlineVariant = Color(0xFF2E323B),
    error = Color(0xFFFF8F88), onError = Color(0xFF4E0F0E), errorContainer = Color(0xFF5B2624), onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE8E6E1), inverseOnSurface = Color(0xFF24262C), inversePrimary = Color(0xFF46568F),
)

/** Preset colours for goals, projects, milestones and workspaces. */
val Swatches = listOf(
    "#5B6FB5" to "Periwinkle", "#3E8FC0" to "Sky", "#3F8F83" to "Teal", "#5E9A57" to "Green", "#C98A1B" to "Amber",
    "#D9713C" to "Orange", "#C85C85" to "Rose", "#8A5BB0" to "Plum", "#8C7357" to "Cocoa", "#6B7785" to "Slate",
)
