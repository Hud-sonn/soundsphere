/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundsphere.music.data.SyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NotificationsViewModel @Inject constructor(
    private val syncRepository: SyncRepository,
) : ViewModel() {
    val notifications = syncRepository.notifications

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    private val _loadFailed = MutableStateFlow(false)
    val loadFailed = _loadFailed.asStateFlow()

    /** What was unread when the page opened, so the dots stay visible during this visit. */
    private val _newIds = MutableStateFlow<Set<String>>(emptySet())
    val newIds = _newIds.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        if (_isLoading.value) return
        viewModelScope.launch {
            _isLoading.value = true
            _loadFailed.value = syncRepository.refreshNotifications().isFailure
            _newIds.value += notifications.value.filterNot { it.read }.map { it.id }
            syncRepository.markNotificationsRead()
            _isLoading.value = false
        }
    }

    fun localPlaylistId(serverId: String) = syncRepository.localPlaylistId(serverId)
}
