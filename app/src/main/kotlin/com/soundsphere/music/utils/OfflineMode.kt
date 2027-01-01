/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.utils

import com.soundsphere.innertube.YouTube
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The user's "Offline mode" switch, kept in memory so the player, the image loader and
 * [NetworkConnectivityObserver] can read it without touching the saved settings.
 */
object OfflineMode {
    private val _isOn = MutableStateFlow(false)
    val isOn: StateFlow<Boolean> = _isOn.asStateFlow()

    fun set(on: Boolean) {
        YouTube.isOffline = on
        _isOn.value = on
    }
}
