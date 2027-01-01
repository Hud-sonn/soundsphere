/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.soundsphere.music.R
import com.soundsphere.music.ui.component.Material3SettingsGroup
import com.soundsphere.music.ui.component.Material3SettingsItem

/** A settings page and the settings on it, for the search. Add new settings here too. */
internal class SettingsPage(
    @StringRes val title: Int,
    val route: String,
    val entries: List<Int> = emptyList(),
)

internal class SettingsMatch(
    val title: String,
    val page: String,
    val route: String,
)

internal val settingsPages =
    listOf(
        SettingsPage(
            title = R.string.appearance,
            route = "settings/appearance",
            entries =
                listOf(
                    R.string.enable_high_refresh_rate,
                    R.string.enable_landscape_scaling,
                    R.string.enable_dynamic_theme,
                    R.string.enable_dynamic_icon,
                    R.string.new_mini_player_design,
                    R.string.mini_player_background_style,
                    R.string.new_player_design,
                    R.string.player_background_style,
                    R.string.hide_player_thumbnail,
                    R.string.crop_album_art,
                    R.string.player_buttons_style,
                    R.string.player_slider_style,
                    R.string.enable_swipe_thumbnail,
                    R.string.swipe_sensitivity,
                    R.string.lyrics_glow_effect,
                    R.string.lyrics_animation_style_title,
                    R.string.lyrics_text_size,
                    R.string.lyrics_line_spacing,
                    R.string.lyrics_text_position,
                    R.string.respect_agent_positioning,
                    R.string.lyrics_click_change,
                    R.string.lyrics_auto_scroll,
                    R.string.hide_status_bar_fullscreen,
                    R.string.default_open_tab,
                    R.string.default_lib_chips,
                    R.string.swipe_song_to_add,
                    R.string.swipe_song_to_remove,
                    R.string.slim_navbar,
                    R.string.listen_together_in_top_bar,
                    R.string.grid_cell_size,
                    R.string.display_density,
                    R.string.show_liked_playlist,
                    R.string.show_downloaded_playlist,
                    R.string.show_top_playlist,
                    R.string.show_cached_playlist,
                    R.string.show_uploaded_playlist,
                ),
        ),
        SettingsPage(
            title = R.string.theme_colors,
            route = "settings/appearance/theme",
            entries =
                listOf(
                    R.string.theme,
                    R.string.theme_look,
                    R.string.theme_mode,
                    R.string.pure_black,
                    R.string.color_palette,
                    R.string.wallpaper_title,
                ),
        ),
        SettingsPage(
            title = R.string.player_and_audio,
            route = "settings/player",
            entries =
                listOf(
                    R.string.audio_quality,
                    R.string.crossfade,
                    R.string.crossfade_duration,
                    R.string.crossfade_gapless,
                    R.string.history_duration,
                    R.string.skip_silence,
                    R.string.skip_silence_instant,
                    R.string.audio_normalization,
                    R.string.loudness_level,
                    R.string.audio_offload,
                    R.string.varispeed,
                    R.string.audio_track_playback_params,
                    R.string.seek_seconds_addup,
                    R.string.enable_automatic_sleeptimer,
                    R.string.sleep_timer_fade_out_title,
                    R.string.sleep_timer_stop_after_current_song_title,
                    R.string.persistent_queue,
                    R.string.auto_load_more,
                    R.string.auto_radio_queue,
                    R.string.autoplay,
                    R.string.disable_load_more_when_repeat_all,
                    R.string.auto_download_on_like,
                    R.string.enable_similar_content,
                    R.string.persistent_shuffle_title,
                    R.string.remember_shuffle_and_repeat,
                    R.string.shuffle_playlist_first,
                    R.string.smart_shuffle,
                    R.string.prevent_duplicate_tracks_in_queue,
                    R.string.auto_skip_next_on_error,
                    R.string.stop_music_on_task_clear,
                    R.string.pause_music_when_media_is_muted,
                    R.string.resume_on_bluetooth_connect,
                    R.string.resume_on_open,
                    R.string.keep_screen_on_when_player_is_expanded,
                ),
        ),
        SettingsPage(
            title = R.string.stream_sources,
            route = "settings/stream_sources",
        ),
        SettingsPage(
            title = R.string.content,
            route = "settings/content",
            entries =
                listOf(
                    R.string.offline_mode,
                    R.string.content_language,
                    R.string.content_country,
                    R.string.app_language,
                    R.string.hide_explicit,
                    R.string.hide_video_songs,
                    R.string.hide_youtube_shorts,
                    R.string.add_to_playlist_position,
                    R.string.show_artist_description,
                    R.string.show_artist_subscriber_count,
                    R.string.show_artist_monthly_listeners,
                    R.string.enable_proxy,
                    R.string.config_proxy,
                    R.string.lyrics_provider_selection,
                    R.string.lyrics_provider_priority,
                    R.string.top_length,
                    R.string.show_most_stats_playlists,
                    R.string.show_wrapped_card,
                    R.string.home_sections,
                    R.string.randomize_home_order,
                    R.string.set_quick_picks,
                ),
        ),
        SettingsPage(
            title = R.string.lyrics_romanization,
            route = "settings/content/romanization",
            entries =
                listOf(
                    R.string.lyrics_romanize_as_main,
                    R.string.line_by_line_option_title,
                ),
        ),
        SettingsPage(
            title = R.string.ai_lyrics_translation,
            route = "settings/ai",
            entries =
                listOf(
                    R.string.ai_provider,
                    R.string.ai_api_key,
                    R.string.ai_base_url,
                    R.string.ai_model,
                    R.string.ai_system_prompt,
                    R.string.ai_translation_mode,
                    R.string.ai_target_language,
                ),
        ),
        SettingsPage(
            title = R.string.privacy,
            route = "settings/privacy",
            entries =
                listOf(
                    R.string.pause_listen_history,
                    R.string.clear_listen_history,
                    R.string.pause_search_history,
                    R.string.clear_search_history,
                    R.string.disable_screenshot,
                    R.string.uniqueness_opt_in,
                ),
        ),
        SettingsPage(
            title = R.string.storage,
            route = "settings/storage",
            entries =
                listOf(
                    R.string.downloaded_songs,
                    R.string.clear_all_downloads,
                    R.string.enable_song_cache,
                    R.string.max_song_cache_size,
                    R.string.clear_song_cache,
                    R.string.max_image_cache_size,
                    R.string.clear_image_cache,
                ),
        ),
        SettingsPage(
            title = R.string.backup_restore,
            route = "settings/backup_restore",
            entries =
                listOf(
                    R.string.action_backup,
                    R.string.action_restore,
                    R.string.import_online,
                    R.string.import_csv,
                ),
        ),
        SettingsPage(
            title = R.string.integrations,
            route = "settings/integrations",
        ),
        SettingsPage(
            title = R.string.lastfm_integration,
            route = "settings/integrations/lastfm",
            entries =
                listOf(
                    R.string.enable_scrobbling,
                    R.string.lastfm_now_playing,
                    R.string.last_fm_send_likes,
                    R.string.scrobble_min_track_duration,
                    R.string.scrobble_delay_percent,
                ),
        ),
        SettingsPage(
            title = R.string.account_settings,
            route = "account_settings",
            entries =
                listOf(
                    R.string.auth_account_title,
                    R.string.youtube_account,
                    R.string.yt_sync,
                    R.string.sync_status_title,
                    R.string.more_content,
                ),
        ),
        SettingsPage(
            title = R.string.about,
            route = "settings/about",
            entries =
                listOf(
                    R.string.contact_whatsapp,
                    R.string.credits_feedback_group,
                ),
        ),
    )

/** Settings with every word of [query] in their own or their page's name, best matches first. */
internal fun searchSettings(
    query: String,
    pages: List<SettingsPage> = settingsPages,
    getString: (Int) -> String,
): List<SettingsMatch> {
    val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return pages
        .flatMap { page ->
            val pageTitle = getString(page.title)
            (listOf(page.title) + page.entries).map { SettingsMatch(getString(it), pageTitle, page.route) }
        }.filter { match -> words.all { it in match } }
        .sortedBy { match -> words.count { !match.title.contains(it, ignoreCase = true) } }
}

private operator fun SettingsMatch.contains(word: String) =
    title.contains(word, ignoreCase = true) || page.contains(word, ignoreCase = true)

@Composable
internal fun SettingsSearchResults(
    query: String,
    onOpen: (route: String) -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val matches = remember(query, configuration) { searchSettings(query, getString = context::getString) }

    Column(Modifier.fillMaxWidth()) {
        if (matches.isEmpty()) {
            if (query.isNotBlank()) {
                Text(
                    text = stringResource(R.string.settings_search_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
            return@Column
        }
        Material3SettingsGroup(
            items =
                matches.map { match ->
                    Material3SettingsItem(
                        title = { Text(match.title) },
                        description = if (match.title != match.page) ({ Text(match.page) }) else null,
                        onClick = { onOpen(match.route) },
                    )
                },
        )
    }
}
