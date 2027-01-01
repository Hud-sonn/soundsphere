/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.screens.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay

@Composable
fun AuthSplashScreen(onFinished: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(1900)
        onFinished()
    }
    SoundsphereSplash()
}
