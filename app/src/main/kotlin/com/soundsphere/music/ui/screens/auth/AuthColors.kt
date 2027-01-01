/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.screens.auth

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class AuthColors(
    val background: Color,
    val surface: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val accent: Color,
    val onAccent: Color,
    val outline: Color,
)

/** Colors of the logo. The sign-in screens use them in every theme, because nobody has picked a theme yet. */
val OceanAuthColors =
    AuthColors(
        background = Color(0xFF04101F),
        surface = Color(0xCC0B2740),
        primaryText = Color.White,
        secondaryText = Color(0xFFB9D6E6),
        accent = Color(0xFF45E6D0),
        onAccent = Color(0xFF04202A),
        outline = Color(0xFF8FB4C8),
    )
