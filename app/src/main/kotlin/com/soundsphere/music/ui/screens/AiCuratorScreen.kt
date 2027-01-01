/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.screens

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.soundsphere.music.LocalPlayerAwareWindowInsets
import com.soundsphere.music.LocalSyncRepository
import com.soundsphere.music.R
import com.soundsphere.music.constants.AiPlaylistConsentKey
import com.soundsphere.music.ui.component.DefaultDialog
import com.soundsphere.music.ui.component.IconButton
import com.soundsphere.music.ui.utils.backToMain
import com.soundsphere.music.utils.rememberPreference
import kotlinx.coroutines.launch
import androidx.annotation.StringRes
import com.soundsphere.music.data.aiPlaylistErrorMessage
import com.soundsphere.music.data.isAiConsentMissing

// The server refuses shorter ones.
private const val MIN_PROMPT = 3

private val SeedChips = listOf(
    "Analog Tape Saturation",
    "Midnight Rain & Jazz",
    "Vintage Synth & Neo-Soul",
    "Acoustic Lo-Fi Folk",
)

private val SurprisePrompts = listOf(
    "Late-night rainy drive in Tokyo, 1980s Japanese ambient, warm Fender Rhodes",
    "Sun-faded cassette dub, low-end wobble, tape hiss, sunset highway",
    "Intimate folk, brushed drums, ribbon mic, firelight room tone",
)

/**
 * Full-screen AI curator (converted from the web mock, stripped per Part R).
 * Prompt + seed chips + Surprise Me → SyncRepository.createAiPlaylist.
 * Stripped: sliders, era pills, BPM visual, lossless toggle, glow/blur, fonts CDN.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiCuratorScreen(navController: NavController) {
    val context = LocalContext.current
    val syncRepository = LocalSyncRepository.current
    val scope = rememberCoroutineScope()

    var prompt by rememberSaveable { mutableStateOf("") }
    var generating by remember { mutableStateOf(false) }
    var showConsent by rememberSaveable { mutableStateOf(false) }

    val aiConsent by rememberPreference(AiPlaylistConsentKey, false)

    fun showMessage(@StringRes message: Int) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    fun generate(agreed: Boolean) {
        if (prompt.isBlank() || generating) return
        generating = true
        scope.launch {
            val result =
                if (agreed) {
                    syncRepository.agreeToAiPlaylists().fold(
                        onSuccess = { syncRepository.createAiPlaylist(prompt) },
                        onFailure = { Result.failure(it) },
                    )
                } else {
                    syncRepository.createAiPlaylist(prompt)
                }
            generating = false
            result
                .onSuccess { playlist ->
                    if (playlist == null) {
                        showMessage(R.string.ai_playlist_no_tracks)
                    } else {
                        navController.navigate("local_playlist/${playlist.id}")
                    }
                }.onFailure { error ->
                    if (isAiConsentMissing(error)) showConsent = true else showMessage(aiPlaylistErrorMessage(error))
                }
        }
    }

    if (showConsent) {
        DefaultDialog(
            onDismiss = { showConsent = false },
            title = { Text(stringResource(R.string.ai_playlist_consent_title)) },
            buttons = {
                TextButton(onClick = { showConsent = false }) { Text(stringResource(android.R.string.cancel)) }
                TextButton(onClick = {
                    showConsent = false
                    generate(agreed = true)
                }) { Text(stringResource(R.string.ai_playlist_agree)) }
            },
        ) { Text(stringResource(R.string.ai_playlist_consent_text)) }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.ai_curator_title)) },
            navigationIcon = {
                IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
                    androidx.compose.material3.Icon(
                        painter = androidx.compose.ui.res.painterResource(R.drawable.arrow_back),
                        contentDescription = stringResource(R.string.back_button_desc),
                    )
                }
            },
        )
        LazyColumn(
            contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
        ) {
            item(key = "curator_hero") {
                Column {
                    Text(
                        stringResource(R.string.ai_curator_hero),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        stringResource(R.string.ai_curator_sub),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item(key = "curator_prompt") {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.ai_curator_prompt_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = prompt,
                            onValueChange = { prompt = it },
                            placeholder = { Text(stringResource(R.string.ai_playlist_prompt_hint)) },
                            minLines = 3,
                            maxLines = 5,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                prompt = SurprisePrompts.random()
                            }) { Text(stringResource(R.string.ai_curator_surprise)) }
                            Spacer(Modifier.weight(1f))
                            Button(
                                onClick = { if (aiConsent) generate(agreed = false) else showConsent = true },
                                enabled = prompt.trim().length >= MIN_PROMPT && !generating,
                            ) {
                                if (generating) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(stringResource(R.string.ai_curator_synthesize))
                            }
                        }
                    }
                }
            }
            item(key = "curator_seeds") {
                Column {
                    Text(
                        stringResource(R.string.ai_curator_seeds),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        SeedChips.forEach { chip ->
                            AssistChip(
                                onClick = { prompt = chip },
                                label = { Text(chip) },
                            )
                        }
                    }
                }
            }
        }
    }
}
