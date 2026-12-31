/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.soundsphere.music.R
import com.soundsphere.music.api.AuthService
import com.soundsphere.music.api.AuthToken
import com.soundsphere.music.api.UnauthorizedException
import com.soundsphere.music.data.AuthRepository
import com.soundsphere.music.data.SyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val successMessage: String? = null,
    val isAuthenticated: Boolean = false,
    val emailPendingVerification: String? = null,
    val emailPendingReset: String? = null,
    val passwordResetComplete: Boolean = false,
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: AuthRepository,
    private val syncRepository: SyncRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(repository.isLoggedIn())
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    init {
        // Keep the login state in sync with the repository so a token cleared on
        // HTTP 401 (e.g. from SyncRepository.handleFailure) also flips the UI back
        // to the account gate, instead of silently leaving a dead session behind
        viewModelScope.launch {
            repository.isLoggedIn.collect { loggedIn ->
                _isLoggedIn.value = loggedIn
            }
        }
        _isLoggedIn.value = repository.isLoggedIn()
        if (_isLoggedIn.value) validateStoredSession()
    }

    /**
     * Confirms the stored token is still accepted by the backend. If it was
     * revoked or expired (401), the session is cleared and the account gate
     * reappears — the MainActivity navigation effect reacts to isLoggedIn.
     * Runs in the background: the app opens without waiting for the server.
     */
    private fun validateStoredSession() {
        val token = repository.getToken() ?: return
        viewModelScope.launch {
            AuthService.me(token)
                .onSuccess { user ->
                    syncRepository.cacheAccountProfile(user.email, user.username, user.avatarUrl)
                    // Pull the account data (liked tracks, playlists, history)
                    // on cold start too — not just fresh logins — so a session
                    // that survived an app restart still syncs playlists etc.
                    // that were created on another device.
                    syncRepository.onLoggedIn()
                }
                .onFailure { error ->
                    if (error is UnauthorizedException) {
                        repository.clearToken()
                        _isLoggedIn.value = false
                        _uiState.value = AuthUiState()
                    }
                }
        }
    }

    fun register(
        username: String,
        email: String,
        password: String,
    ) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, error = null, successMessage = null)
        viewModelScope.launch {
            val result = AuthService.register(email, password, username)
            result.onSuccess {
                _uiState.value =
                    _uiState.value.copy(
                        isLoading = false,
                        successMessage = context.getString(R.string.auth_code_sent),
                        emailPendingVerification = email,
                    )
            }.onFailure {
                _uiState.value =
                    _uiState.value.copy(
                        isLoading = false,
                        error = it.message ?: context.getString(R.string.auth_register_failed),
                    )
            }
        }
    }

    fun verify(email: String, otp: String) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, error = null)
        viewModelScope.launch {
            val result = AuthService.verify(email, otp)
            handleTokenResult(result)
        }
    }

    fun resendOtp(email: String) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, error = null)
        viewModelScope.launch {
            val result = AuthService.resendOtp(email)
            result.onSuccess {
                _uiState.value =
                    _uiState.value.copy(
                        isLoading = false,
                        successMessage = context.getString(R.string.auth_new_code_sent),
                    )
            }.onFailure {
                _uiState.value =
                    _uiState.value.copy(
                        isLoading = false,
                        error = it.message ?: context.getString(R.string.auth_resend_failed),
                    )
            }
        }
    }

    fun login(email: String, password: String) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, error = null)
        viewModelScope.launch {
            val result = AuthService.login(email, password)
            handleTokenResult(result)
        }
    }

    fun forgotPassword(email: String) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, error = null, successMessage = null)
        viewModelScope.launch {
            val result = AuthService.forgotPassword(email)
            result.onSuccess {
                _uiState.value =
                    _uiState.value.copy(
                        isLoading = false,
                        successMessage = context.getString(R.string.auth_reset_code_sent),
                        emailPendingReset = email,
                    )
            }.onFailure {
                _uiState.value =
                    _uiState.value.copy(
                        isLoading = false,
                        error = it.message ?: context.getString(R.string.auth_reset_code_failed),
                    )
            }
        }
    }

    fun resetPassword(email: String, otp: String, newPassword: String) {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, error = null, successMessage = null)
        viewModelScope.launch {
            val result = AuthService.resetPassword(email, otp, newPassword)
            result.onSuccess {
                _uiState.value =
                    _uiState.value.copy(
                        isLoading = false,
                        successMessage = context.getString(R.string.auth_password_reset_done),
                        passwordResetComplete = true,
                    )
            }.onFailure {
                _uiState.value =
                    _uiState.value.copy(
                        isLoading = false,
                        error = it.message ?: context.getString(R.string.auth_password_reset_failed),
                    )
            }
        }
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(error = null)
    }

    val isSyncing = syncRepository.isSyncing
    val pendingChanges = syncRepository.pendingChanges
    val lastSyncedAt = syncRepository.lastSyncedAt
    val lastSyncError = syncRepository.lastSyncError

    val notifications = syncRepository.notifications

    fun syncNow() = syncRepository.syncNow()

    fun logout() {
        repository.clearToken()
        _isLoggedIn.value = false
        _uiState.value = AuthUiState()
    }

    /**
     * Updates the Soundsphere profile on the backend (username) and re-caches
     * the cached profile so the sidebar / account screen reflect the change.
     */
    fun updateUsername(newUsername: String) {
        val token = repository.getToken() ?: return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, successMessage = null)
            AuthService.updateProfile(token, username = newUsername)
                .onSuccess { user ->
                    syncRepository.cacheAccountProfile(user.email, user.username, user.avatarUrl)
                    _uiState.value =
                        _uiState.value.copy(
                            isLoading = false,
                            successMessage = context.getString(R.string.profile_updated),
                        )
                }
                .onFailure { error ->
                    if (error is UnauthorizedException) {
                        repository.clearToken()
                        _isLoggedIn.value = false
                    }
                    _uiState.value =
                        _uiState.value.copy(
                            isLoading = false,
                            error = error.message ?: context.getString(R.string.profile_update_failed),
                        )
                }
        }
    }

    /**
     * Updates the Soundsphere profile on the backend (avatar URL) and re-caches
     * the cached profile so the sidebar / account screen reflect the change.
     */
    fun updateAvatar(avatarUrl: String) {
        val token = repository.getToken() ?: return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null, successMessage = null)
            AuthService.updateProfile(token, avatarUrl = avatarUrl)
                .onSuccess { user ->
                    syncRepository.cacheAccountProfile(user.email, user.username, user.avatarUrl)
                    _uiState.value =
                        _uiState.value.copy(
                            isLoading = false,
                            successMessage = context.getString(R.string.profile_updated),
                        )
                }
                .onFailure { error ->
                    if (error is UnauthorizedException) {
                        repository.clearToken()
                        _isLoggedIn.value = false
                    }
                    _uiState.value =
                        _uiState.value.copy(
                            isLoading = false,
                            error = error.message ?: context.getString(R.string.profile_update_failed),
                        )
                }
        }
    }

    private fun handleTokenResult(result: Result<AuthToken>) {
        result.onSuccess { token ->
            repository.saveToken(token.token)
            // Cache the profile data from the login response immediately so the
            // sidebar shows the user without waiting for the next cold-start
            // /auth/me round-trip (which wouldn't happen until the next app
            // restart anyway). This also preserves the avatar URL which
            // /auth/me → cacheAccountProfile now also saves.
            syncRepository.cacheAccountProfile(
                token.user.email,
                token.user.username,
                token.user.avatarUrl,
            )
            _isLoggedIn.value = true
            _uiState.value =
                AuthUiState(
                    isAuthenticated = true,
                )
            // Pull the account data (liked tracks, playlists, history) from
            // the backend in the background.
            syncRepository.onLoggedIn()
        }.onFailure {
            _uiState.value =
                _uiState.value.copy(
                    isLoading = false,
                    error = it.message ?: context.getString(R.string.auth_failed),
                )
        }
    }
}
