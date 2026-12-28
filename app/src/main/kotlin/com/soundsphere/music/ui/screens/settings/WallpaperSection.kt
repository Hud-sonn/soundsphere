/**
 * Soundsphere Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.soundsphere.music.ui.screens.settings

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.soundsphere.music.R
import com.soundsphere.music.constants.WallpaperBackgroundKey
import com.soundsphere.music.constants.WallpaperBlurKey
import com.soundsphere.music.constants.WallpaperDimKey
import com.soundsphere.music.constants.WallpaperUriKey
import com.soundsphere.music.ui.component.DEFAULT_WALLPAPER_BLUR
import com.soundsphere.music.ui.component.DEFAULT_WALLPAPER_DIM
import com.soundsphere.music.ui.component.MAX_WALLPAPER_DIM
import com.soundsphere.music.ui.component.MIN_WALLPAPER_DIM
import com.soundsphere.music.ui.component.WallpaperBackground
import com.soundsphere.music.ui.theme.extractThemeColor
import com.soundsphere.music.utils.rememberPreference
import com.soundsphere.music.utils.safeDataStoreEdit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File

/** Lets the user put their own picture behind the app and adjust how it looks. */
@Composable
internal fun WallpaperSection(
    pureBlack: Boolean,
    onThemeColorChange: (Color) -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val (uri) = rememberPreference(WallpaperUriKey, "")
    val (enabled, onEnabledChange) = rememberPreference(WallpaperBackgroundKey, defaultValue = false)
    val (blur, onBlurChange) = rememberPreference(WallpaperBlurKey, DEFAULT_WALLPAPER_BLUR)
    val (dim, onDimChange) = rememberPreference(WallpaperDimKey, DEFAULT_WALLPAPER_DIM)

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
            if (picked == null) return@rememberLauncherForActivityResult
            coroutineScope.launch {
                val wallpaper = withContext(Dispatchers.IO) { importWallpaper(context, picked) }
                if (wallpaper == null) {
                    Toast.makeText(context, R.string.wallpaper_load_failed, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                context.safeDataStoreEdit {
                    it[WallpaperUriKey] = wallpaper.uri
                    it[WallpaperBackgroundKey] = true
                }
                onThemeColorChange(wallpaper.themeColor)
            }
        }
    val pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.wallpaper_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (uri.isEmpty()) {
            EmptyWallpaper(onClick = pick)
            return@Column
        }

        // The sliders follow the finger; the choice is saved when it lifts.
        var shownBlur by remember(blur) { mutableFloatStateOf(blur) }
        var shownDim by remember(dim) { mutableFloatStateOf(dim) }
        WallpaperPreview(uri = uri, blur = shownBlur, dim = shownDim, onClick = pick)

        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = pick) { Text(stringResource(R.string.wallpaper_change)) }
            TextButton(
                onClick = {
                    coroutineScope.launch {
                        withContext(Dispatchers.IO) { savedWallpaperColor(uri) }?.let(onThemeColorChange)
                    }
                },
            ) { Text(stringResource(R.string.wallpaper_use_colors)) }
            TextButton(
                onClick = {
                    coroutineScope.launch {
                        context.safeDataStoreEdit {
                            it.remove(WallpaperUriKey)
                            it.remove(WallpaperBackgroundKey)
                        }
                        withContext(Dispatchers.IO) { deleteWallpapers(context) }
                    }
                },
            ) { Text(stringResource(R.string.wallpaper_remove)) }
        }

        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = enabled, role = Role.Switch, onValueChange = onEnabledChange),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.wallpaper_background),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = enabled, onCheckedChange = null)
        }
        if (enabled && pureBlack) {
            Text(
                text = stringResource(R.string.wallpaper_pure_black_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LabeledSlider(
            label = stringResource(R.string.wallpaper_blur),
            value = shownBlur,
            range = 0f..1f,
            steps = 3,
            onValueChange = { shownBlur = it },
            onDone = { onBlurChange(shownBlur) },
        )
        // Shown as brightness, which reads better than "dim": right is brighter.
        LabeledSlider(
            label = stringResource(R.string.wallpaper_brightness),
            value = MAX_WALLPAPER_DIM + MIN_WALLPAPER_DIM - shownDim,
            range = MIN_WALLPAPER_DIM..MAX_WALLPAPER_DIM,
            onValueChange = { shownDim = MAX_WALLPAPER_DIM + MIN_WALLPAPER_DIM - it },
            onDone = { onDimChange(shownDim) },
        )
    }
}

@Composable
private fun EmptyWallpaper(onClick: () -> Unit) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Icon(
            painter = painterResource(R.drawable.insert_photo),
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = stringResource(R.string.wallpaper_choose),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The picture as it looks behind the app, with sample text to judge readability. */
@Composable
private fun WallpaperPreview(uri: String, blur: Float, dim: Float, onClick: () -> Unit) {
    val changeLabel = stringResource(R.string.wallpaper_change)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(MaterialTheme.shapes.large)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = changeLabel },
    ) {
        WallpaperBackground(uri = uri, blur = blur, dim = dim, modifier = Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(
                text = stringResource(R.string.wallpaper_preview_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.wallpaper_preview_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
    onDone: () -> Unit,
) {
    Column {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onDone,
            valueRange = range,
            steps = steps,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

private class ImportedWallpaper(
    val uri: String,
    val themeColor: Color,
)

/** Longest side, in pixels, used when sampling a wallpaper for its theme color. */
private const val WALLPAPER_SAMPLE_SIZE = 256

/**
 * Copies the picked image into app-private storage, because the picker's URI
 * grant expires with the process, and extracts its theme color.
 *
 * Each pick gets a new file name so Coil, which caches by URI, never shows the
 * previous image. Older copies are removed only once the new one has decoded, so
 * a failed pick keeps the current wallpaper. Does blocking I/O.
 */
private fun importWallpaper(
    context: Context,
    uri: Uri,
): ImportedWallpaper? {
    val target = File(context.filesDir, "wallpaper_${System.currentTimeMillis()}.jpg")
    return runCatching {
        checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        val themeColor = checkNotNull(wallpaperThemeColor(target))
        context.filesDir
            .listFiles { file -> file.name.startsWith("wallpaper_") && file != target }
            ?.forEach { it.delete() }
        ImportedWallpaper(Uri.fromFile(target).toString(), themeColor)
    }.onFailure {
        Timber.w(it, "Could not import wallpaper")
        target.delete()
    }.getOrNull()
}

private fun deleteWallpapers(context: Context) {
    context.filesDir.listFiles { file -> file.name.startsWith("wallpaper_") }?.forEach { it.delete() }
}

private fun savedWallpaperColor(uri: String): Color? =
    Uri.parse(uri).path?.let { wallpaperThemeColor(File(it)) }

private fun wallpaperThemeColor(file: File): Color? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val options =
        BitmapFactory.Options().apply {
            inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / WALLPAPER_SAMPLE_SIZE).coerceAtLeast(1)
        }
    return BitmapFactory.decodeFile(file.path, options)?.extractThemeColor()
}
