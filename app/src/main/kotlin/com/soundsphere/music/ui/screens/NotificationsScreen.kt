/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.soundsphere.music.LocalPlayerAwareWindowInsets
import com.soundsphere.music.R
import com.soundsphere.music.api.SyncService
import com.soundsphere.music.ui.component.ErrorRetryPlaceholder
import com.soundsphere.music.ui.component.IconButton
import com.soundsphere.music.ui.utils.backToMain
import com.soundsphere.music.viewmodels.NotificationsViewModel
import java.time.OffsetDateTime

/** News about the user's Blends. Opening the page marks everything as read. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    navController: NavController,
    viewModel: NotificationsViewModel = hiltViewModel(),
) {
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val loadFailed by viewModel.loadFailed.collectAsStateWithLifecycle()
    val newIds by viewModel.newIds.collectAsStateWithLifecycle()

    if (notifications.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(LocalPlayerAwareWindowInsets.current.asPaddingValues())
                    .padding(32.dp),
        ) {
            when {
                isLoading -> CircularProgressIndicator()

                loadFailed ->
                    ErrorRetryPlaceholder(
                        message = stringResource(R.string.notifications_error),
                        onRetry = viewModel::refresh,
                    )

                else ->
                    Text(
                        text = stringResource(R.string.notifications_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
            }
        }
    } else {
        LazyColumn(contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()) {
            items(notifications, key = { it.id }) { notification ->
                val playlistId = notification.data?.get("playlist_id")?.let(viewModel::localPlaylistId)
                NotificationRow(
                    notification = notification,
                    isNew = notification.id in newIds,
                    onClick = playlistId?.let { { navController.navigate("local_playlist/$it") } },
                )
            }
        }
    }

    TopAppBar(
        title = { Text(stringResource(R.string.notifications)) },
        navigationIcon = {
            IconButton(
                onClick = navController::navigateUp,
                onLongClick = navController::backToMain,
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = stringResource(R.string.back_button_desc),
                )
            }
        },
    )
}

@Composable
private fun NotificationRow(
    notification: SyncService.AppNotification,
    isNew: Boolean,
    onClick: (() -> Unit)?,
) {
    val unreadLabel = stringResource(R.string.notification_unread)
    ListItem(
        headlineContent = { Text(notification.title) },
        supportingContent = { Text(notification.body) },
        overlineContent = notification.timeAgo()?.let { { Text(it) } },
        leadingContent = {
            Icon(
                painter = painterResource(if (notification.type == "blend_joined") R.drawable.group_outlined else R.drawable.queue_music),
                contentDescription = null,
            )
        },
        trailingContent =
            if (isNew) {
                {
                    Box(
                        modifier =
                            Modifier
                                .size(8.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                .semantics { contentDescription = unreadLabel },
                    )
                }
            } else {
                null
            },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
    )
}

private fun SyncService.AppNotification.timeAgo(): String? =
    runCatching { OffsetDateTime.parse(createdAt).toInstant().toEpochMilli() }
        .getOrNull()
        ?.let { DateUtils.getRelativeTimeSpanString(it).toString() }
