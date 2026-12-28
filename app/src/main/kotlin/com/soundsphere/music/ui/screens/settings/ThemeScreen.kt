package com.soundsphere.music.ui.screens.settings

import android.content.res.Configuration
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme
import com.soundsphere.music.LocalPlayerAwareWindowInsets
import com.soundsphere.music.R
import com.soundsphere.music.constants.DarkModeKey
import com.soundsphere.music.constants.DynamicThemeKey
import com.soundsphere.music.constants.PaletteMode
import com.soundsphere.music.constants.PaletteModeKey
import com.soundsphere.music.constants.PureBlackKey
import com.soundsphere.music.constants.PureBlackMiniPlayerKey
import com.soundsphere.music.constants.SelectedThemeColorKey
import com.soundsphere.music.constants.ThemeVariant
import com.soundsphere.music.constants.ThemeVariantKey
import com.soundsphere.music.ui.theme.DefaultThemeColor
import com.soundsphere.music.ui.theme.EarthyDarkColorScheme
import com.soundsphere.music.ui.theme.EarthyLightColorScheme
import com.soundsphere.music.ui.theme.LegacyDefaultThemeColor
import com.soundsphere.music.ui.theme.SoundsphereTheme
import com.soundsphere.music.utils.rememberEnumPreference
import com.soundsphere.music.utils.rememberPreference
import com.soundsphere.music.utils.safeDataStoreEdit
import kotlinx.coroutines.launch

data class ThemePalette(
    val nameRes: Int,
    val seedColor: Color,
    val labelColor: Color = Color(0xFF0A0908), // Default dark label for most palettes
)

data class ColorCombo(
    val nameRes: Int,
    val primary: Color,
    val accent: Color,
    val surface: Color,
    val labelColor: Color = Color(0xFF0A0908),
)

val PaletteColors = listOf(
    ThemePalette(R.string.palette_dynamic, Color.Transparent), // Sentinel for System/Dynamic colors
    ThemePalette(R.string.palette_default_brand, Color(0xFF5E503F)), // Earthy brown
    ThemePalette(R.string.palette_acid_lime, Color(0xFFC0CA33), Color(0xFF0A0908)), // Lime
    ThemePalette(R.string.palette_teal_charcoal, Color(0xFF00897B), Color(0xFF424242)), // Teal + Charcoal
    ThemePalette(R.string.palette_crimson, Color(0xFFEC5464)), // Crimson
    ThemePalette(R.string.palette_rose, Color(0xFFD81B60)), // Rose
    ThemePalette(R.string.palette_purple, Color(0xFF8E24AA)), // Purple
    ThemePalette(R.string.palette_deep_purple, Color(0xFF5E35B1)), // Deep Purple
    ThemePalette(R.string.palette_indigo, Color(0xFF3949AB)), // Indigo
    ThemePalette(R.string.palette_blue, Color(0xFF1E88E5)), // Blue
    ThemePalette(R.string.palette_amber, Color(0xFFFFB300)), // Amber
    ThemePalette(R.string.palette_spotify_green, Color(0xFF1DB954)), // Spotify green
    ThemePalette(R.string.palette_cyan, Color(0xFF00ACC1)), // Cyan
    ThemePalette(R.string.palette_deep_orange, Color(0xFFF4511E)), // Deep Orange
    ThemePalette(R.string.palette_charcoal_grey, Color(0xFF424242)), // Charcoal Grey
    ThemePalette(R.string.palette_grey, Color(0xFF757575)), // Grey
    ThemePalette(R.string.palette_cool_grey, Color(0xFF9E9E9E)), // Cool Grey
    ThemePalette(R.string.palette_blue_grey, Color(0xFF546E7A)), // Blue Grey
    ThemePalette(R.string.palette_pure_black, Color(0xFF000000), Color(0xFFFFFFFF)), // Pure Black (white label)
)

val ColorCombos = listOf(
    // Movie poster blue + orange (muted complementary)
    ColorCombo(
        R.string.combo_ocean_sunset,
        primary = Color(0xFF264653),
        accent = Color(0xFFF4A261),
        surface = Color(0xFF1A2F3A),
    ),
    // Teal + coral (nature-inspired complementary)
    ColorCombo(
        R.string.combo_teal_coral,
        primary = Color(0xFF008080),
        accent = Color(0xFFFF6F61),
        surface = Color(0xFF0A1F1F),
    ),
    // Digital lavender + deep plum (2025 trend)
    ColorCombo(
        R.string.combo_lavender_plum,
        primary = Color(0xFFCEB4E1),
        accent = Color(0xFF4B0150),
        surface = Color(0xFF1A1020),
    ),
    // Midnight blue + electric mint (futuristic dark)
    ColorCombo(
        R.string.combo_midnight_mint,
        primary = Color(0xFF191970),
        accent = Color(0xFF00FFA3),
        surface = Color(0xFF0D0D3A),
    ),
    // Mustard + indigo (warm accent complementary)
    ColorCombo(
        R.string.combo_mustard_indigo,
        primary = Color(0xFFD4A017),
        accent = Color(0xFF3F37C9),
        surface = Color(0xFF1A1608),
    ),
    // Terracotta + sage (earthy natural)
    ColorCombo(
        R.string.combo_terrastta_sage,
        primary = Color(0xFFB85042),
        accent = Color(0xFFA7BEAE),
        surface = Color(0xFF2A1A16),
    ),
    // Peach + dusty blue (soft elegant)
    ColorCombo(
        R.string.combo_peach_dusty_blue,
        primary = Color(0xFFFFCBA4),
        accent = Color(0xFF6E8898),
        surface = Color(0xFF2A1E14),
    ),
    // Neon coral + space black (bold gaming)
    ColorCombo(
        R.string.combo_coral_black,
        primary = Color(0xFFFF6F61),
        accent = Color(0xFF121212),
        surface = Color(0xFF0A0A0A),
    ),
    // Ocean teal + sand beige (calm grounded)
    ColorCombo(
        R.string.combo_ocean_sand,
        primary = Color(0xFF009688),
        accent = Color(0xFFF5EBDD),
        surface = Color(0xFF0A1F1D),
    ),
    // Purple + gold (royal bold)
    ColorCombo(
        R.string.combo_royal_purple_gold,
        primary = Color(0xFF552583),
        accent = Color(0xFFFDB927),
        surface = Color(0xFF1A0E2E),
    ),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeScreen(
    navController: NavController,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val (darkMode) = rememberEnumPreference(DarkModeKey, DarkMode.AUTO)
    val (pureBlack) = rememberPreference(PureBlackKey, defaultValue = false)
    val (storedThemeColor) = rememberPreference(SelectedThemeColorKey, DefaultThemeColor.toArgb())
    val (followArtwork) = rememberPreference(DynamicThemeKey, defaultValue = true)
    val (paletteMode, onPaletteModeChange) = rememberEnumPreference(PaletteModeKey, PaletteMode.HAND_PICKED)
    val (themeVariant, onThemeVariantChange) = rememberEnumPreference(ThemeVariantKey, ThemeVariant.EARTHY)

    // Old installs may still store the crimson default, which renders as Earthy.
    val selectedThemeColor =
        Color(storedThemeColor).let { if (it == LegacyDefaultThemeColor) DefaultThemeColor else it }

    // Related keys are written in a single edit so the app never renders a
    // half-applied theme (e.g. dark but not yet pure black).
    val onModeChange: (DarkMode, Boolean) -> Unit = { mode, black ->
        coroutineScope.launch {
            context.safeDataStoreEdit {
                it[DarkModeKey] = mode.name
                it[PureBlackKey] = black
                it[PureBlackMiniPlayerKey] = black
            }
        }
    }
    val onThemeColorChange: (Color, Boolean) -> Unit = { color, matchArtwork ->
        coroutineScope.launch {
            context.safeDataStoreEdit {
                it[SelectedThemeColorKey] = color.toArgb()
                it[DynamicThemeKey] = matchArtwork
            }
        }
    }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Clears the top app bar, navigation bar and mini player.
    val contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()

    if (isLandscape) {
        LandscapeThemeLayout(
            innerPadding = contentPadding,
            darkMode = darkMode,
            pureBlack = pureBlack,
            onModeChange = onModeChange,
            selectedThemeColor = selectedThemeColor,
            followArtwork = followArtwork,
            onThemeColorChange = onThemeColorChange,
            paletteMode = paletteMode,
            onPaletteModeChange = onPaletteModeChange,
            themeVariant = themeVariant,
            onThemeVariantChange = onThemeVariantChange,
        )
    } else {
        PortraitThemeLayout(
            innerPadding = contentPadding,
            darkMode = darkMode,
            pureBlack = pureBlack,
            onModeChange = onModeChange,
            selectedThemeColor = selectedThemeColor,
            followArtwork = followArtwork,
            onThemeColorChange = onThemeColorChange,
            paletteMode = paletteMode,
            onPaletteModeChange = onPaletteModeChange,
            themeVariant = themeVariant,
            onThemeVariantChange = onThemeVariantChange,
        )
    }

    TopAppBar(
        title = { Text(stringResource(R.string.theme_colors)) },
        navigationIcon = {
            IconButton(onClick = { navController.navigateUp() }) {
                Icon(
                    painter = painterResource(R.drawable.arrow_back),
                    contentDescription = stringResource(R.string.cd_back)
                )
            }
        }
    )
}

@Composable
fun PortraitThemeLayout(
    innerPadding: PaddingValues,
    darkMode: DarkMode,
    pureBlack: Boolean,
    onModeChange: (DarkMode, Boolean) -> Unit,
    selectedThemeColor: Color,
    followArtwork: Boolean,
    onThemeColorChange: (Color, Boolean) -> Unit,
    paletteMode: PaletteMode,
    onPaletteModeChange: (PaletteMode) -> Unit,
    themeVariant: ThemeVariant,
    onThemeVariantChange: (ThemeVariant) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(innerPadding),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .width(120.dp)
                .height(240.dp),
            contentAlignment = Alignment.Center
        ) {
            ThemeMockup(
                darkMode = darkMode,
                pureBlack = pureBlack,
                themeColor = selectedThemeColor,
                themeVariant = themeVariant,
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        ThemeControls(
            darkMode = darkMode,
            pureBlack = pureBlack,
            onModeChange = onModeChange,
            selectedThemeColor = selectedThemeColor,
            followArtwork = followArtwork,
            onThemeColorChange = onThemeColorChange,
            paletteMode = paletteMode,
            onPaletteModeChange = onPaletteModeChange,
            themeVariant = themeVariant,
            onThemeVariantChange = onThemeVariantChange,
        )

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun LandscapeThemeLayout(
    innerPadding: PaddingValues,
    darkMode: DarkMode,
    pureBlack: Boolean,
    onModeChange: (DarkMode, Boolean) -> Unit,
    selectedThemeColor: Color,
    followArtwork: Boolean,
    onThemeColorChange: (Color, Boolean) -> Unit,
    paletteMode: PaletteMode,
    onPaletteModeChange: (PaletteMode) -> Unit,
    themeVariant: ThemeVariant,
    onThemeVariantChange: (ThemeVariant) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
    ) {
        Column(
            modifier = Modifier
                .weight(0.4f)
                .fillMaxHeight()
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .heightIn(max = 240.dp)
                    .fillMaxHeight()
                    .aspectRatio(0.5f, matchHeightConstraintsFirst = true),
                contentAlignment = Alignment.Center
            ) {
                ThemeMockup(
                    darkMode = darkMode,
                    pureBlack = pureBlack,
                    themeColor = selectedThemeColor,
                    themeVariant = themeVariant,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(0.6f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(end = 16.dp, top = 16.dp, bottom = 16.dp)
        ) {
            ThemeControls(
                darkMode = darkMode,
                pureBlack = pureBlack,
                onModeChange = onModeChange,
                selectedThemeColor = selectedThemeColor,
                followArtwork = followArtwork,
                onThemeColorChange = onThemeColorChange,
                paletteMode = paletteMode,
                onPaletteModeChange = onPaletteModeChange,
                themeVariant = themeVariant,
                onThemeVariantChange = onThemeVariantChange,
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
fun ThemeControls(
    darkMode: DarkMode,
    pureBlack: Boolean,
    onModeChange: (DarkMode, Boolean) -> Unit,
    selectedThemeColor: Color,
    followArtwork: Boolean,
    onThemeColorChange: (Color, Boolean) -> Unit,
    paletteMode: PaletteMode,
    onPaletteModeChange: (PaletteMode) -> Unit,
    themeVariant: ThemeVariant,
    onThemeVariantChange: (ThemeVariant) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            // Look section (Material U variant)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.theme_look),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ThemeVariantChip(
                        label = stringResource(R.string.look_earthy),
                        isSelected = themeVariant == ThemeVariant.EARTHY,
                        onClick = { onThemeVariantChange(ThemeVariant.EARTHY) },
                        modifier = Modifier.weight(1f)
                    )
                    ThemeVariantChip(
                        label = stringResource(R.string.look_material_u),
                        isSelected = themeVariant == ThemeVariant.MATERIAL_U,
                        onClick = { onThemeVariantChange(ThemeVariant.MATERIAL_U) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.theme_mode),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    ModeOption(
                        label = stringResource(R.string.cd_system_mode),
                        isSelected = darkMode == DarkMode.AUTO,
                        isDark = isSystemInDarkTheme(),
                        isPureBlack = false,
                        showSystemIcon = true,
                        // Keeps the pure black choice for when the system is dark.
                        onClick = { onModeChange(DarkMode.AUTO, pureBlack) },
                        modifier = Modifier.weight(1f),
                    )
                    ModeOption(
                        label = stringResource(R.string.cd_light_mode),
                        isSelected = darkMode == DarkMode.OFF,
                        isDark = false,
                        isPureBlack = false,
                        onClick = { onModeChange(DarkMode.OFF, false) },
                        modifier = Modifier.weight(1f),
                    )
                    ModeOption(
                        label = stringResource(R.string.cd_dark_mode),
                        isSelected = darkMode == DarkMode.ON && !pureBlack,
                        isDark = true,
                        isPureBlack = false,
                        onClick = { onModeChange(DarkMode.ON, false) },
                        modifier = Modifier.weight(1f),
                    )
                    ModeOption(
                        label = stringResource(R.string.pure_black),
                        isSelected = darkMode == DarkMode.ON && pureBlack,
                        isDark = true,
                        isPureBlack = true,
                        onClick = { onModeChange(DarkMode.ON, true) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.color_palette),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        PaletteMode.HAND_PICKED to R.string.palette_hand_picked,
                        PaletteMode.PRE_SELECTED_COMBOS to R.string.palette_pre_selected,
                    ).forEach { (mode, labelRes) ->
                        ThemeVariantChip(
                            label = stringResource(labelRes),
                            isSelected = mode == paletteMode ||
                                (mode == PaletteMode.HAND_PICKED && paletteMode == PaletteMode.AUTO_GENERATED),
                            onClick = { onPaletteModeChange(mode) }
                        )
                    }
                }

                when (paletteMode) {
                    // AUTO_GENERATED was the wallpaper picker, which now has its own section.
                    PaletteMode.HAND_PICKED, PaletteMode.AUTO_GENERATED -> {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            items(PaletteColors) { palette ->
                                val isDynamicPalette = palette.seedColor == Color.Transparent
                                val isSelected = if (isDynamicPalette) {
                                    selectedThemeColor == DefaultThemeColor && followArtwork
                                } else {
                                    selectedThemeColor == palette.seedColor && !followArtwork
                                }
                                
                                PaletteItem(
                                    palette = palette,
                                    isSelected = isSelected,
                                    onClick = { 
                                        val colorToSave = if (isDynamicPalette) DefaultThemeColor else palette.seedColor
                                        onThemeColorChange(colorToSave, isDynamicPalette)
                                    }
                                )
                            }
                        }
                    }
                    
                    PaletteMode.PRE_SELECTED_COMBOS -> {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            contentPadding = PaddingValues(horizontal = 4.dp)
                        ) {
                            items(ColorCombos) { combo ->
                                ComboItem(
                                    combo = combo,
                                    isSelected = selectedThemeColor == combo.primary,
                                    onClick = { 
                                        onThemeColorChange(combo.primary, false)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            WallpaperSection(
                pureBlack = pureBlack,
                onThemeColorChange = { onThemeColorChange(it, false) },
            )
        }
    }
}

@Composable
private fun ModeOption(
    label: String,
    isSelected: Boolean,
    isDark: Boolean,
    isPureBlack: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showSystemIcon: Boolean = false,
) {
    val swatch = if (isDark) EarthyDarkColorScheme else EarthyLightColorScheme
    val borderColor =
        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline

    Column(
        modifier =
            modifier
                .clip(MaterialTheme.shapes.medium)
                .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
                .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(if (isPureBlack) Color.Black else swatch.surface)
                    .border(if (isSelected) 3.dp else 1.dp, borderColor, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (isSelected || showSystemIcon) {
                Icon(
                    painter = painterResource(if (isSelected) R.drawable.check else R.drawable.sync),
                    contentDescription = null,
                    tint = swatch.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color =
                if (isSelected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun ThemeVariantChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow
            )
            .border(
                width = 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outlineVariant,
                shape = MaterialTheme.shapes.medium
            )
            .selectable(
                selected = isSelected,
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun PaletteItem(
    palette: ThemePalette,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    // Follow the app's mode, which can differ from the system's.
    val isAppDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val colorScheme = rememberDynamicColorScheme(
        seedColor = palette.seedColor,
        isDark = isAppDark,
        style = PaletteStyle.TonalSpot
    )
    
    val cornerRadius by animateDpAsState(
        targetValue = if (isSelected) 48.dp * 0.25f else 24.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "cornerRadius"
    )
    
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 3.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "borderWidth"
    )
    
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.08f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "scale"
    )
    
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    
    val paletteName = stringResource(palette.nameRes)
    val contentDesc = stringResource(R.string.cd_palette_item, paletteName)
    
    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .then(
                if (borderWidth > 0.dp) {
                    Modifier.border(
                        width = borderWidth,
                        color = MaterialTheme.colorScheme.primary,
                        shape = shape
                    )
                } else {
                    Modifier
                }
            )
            .selectable(
                selected = isSelected,
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics {
                contentDescription = contentDesc
            }
    ) {
        if (palette.seedColor == Color.Transparent) {
            // Draw Dynamic/System icon using Material Design icon
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.palette),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val width = size.width
                val height = size.height
                
                drawRect(
                    color = palette.seedColor,
                    topLeft = Offset(0f, 0f),
                    size = Size(width, height / 2)
                )
                
                drawRect(
                    color = colorScheme.secondary,
                    topLeft = Offset(0f, height / 2),
                    size = Size(width / 2, height / 2)
                )
                
                drawRect(
                    color = colorScheme.tertiary,
                    topLeft = Offset(width / 2, height / 2),
                    size = Size(width / 2, height / 2)
                )
            }
        }
    }
}

@Composable
fun ComboItem(
    combo: ColorCombo,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val cornerRadius by animateDpAsState(
        targetValue = if (isSelected) 48.dp * 0.25f else 24.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "cornerRadius"
    )
    
    val borderWidth by animateDpAsState(
        targetValue = if (isSelected) 3.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "borderWidth"
    )
    
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.08f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "scale"
    )
    
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    
    val comboName = stringResource(combo.nameRes)
    val contentDesc = stringResource(R.string.cd_palette_item, comboName)
    
    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .then(
                if (borderWidth > 0.dp) {
                    Modifier.border(
                        width = borderWidth,
                        color = MaterialTheme.colorScheme.primary,
                        shape = shape
                    )
                } else {
                    Modifier
                }
            )
            .selectable(
                selected = isSelected,
                interactionSource = interactionSource,
                indication = ripple(),
                role = Role.RadioButton,
                onClick = onClick
            )
            .semantics {
                contentDescription = contentDesc
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            
            // Primary color (top half)
            drawRect(
                color = combo.primary,
                topLeft = Offset(0f, 0f),
                size = Size(width, height / 2)
            )
            
            // Accent color (bottom half)
            drawRect(
                color = combo.accent,
                topLeft = Offset(0f, height / 2),
                size = Size(width, height / 2)
            )
        }
    }
}

@Composable
fun ThemeMockup(
    darkMode: DarkMode,
    pureBlack: Boolean,
    themeColor: Color,
    themeVariant: ThemeVariant = ThemeVariant.EARTHY,
) {
    val isSystemDark = isSystemInDarkTheme()
    val useDark = when (darkMode) {
        DarkMode.AUTO -> isSystemDark
        DarkMode.ON -> true
        DarkMode.OFF -> false
    }

    SoundsphereTheme(
        darkTheme = useDark,
        pureBlack = pureBlack,
        themeColor = themeColor,
        themeVariant = themeVariant,
    ) {
        Card(
            modifier = Modifier
                .fillMaxSize(),
            shape = MaterialTheme.shapes.medium,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Header (20% of height)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.2f)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(6.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .background(MaterialTheme.colorScheme.secondary, CircleShape)
                        )
                    }
                }

                // Main Content (60% of height)
                Column(
                    modifier = Modifier
                        .weight(0.6f)
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                    )
                    
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1.2f),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(4.dp))
                        )
                        
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.tertiary, RoundedCornerShape(4.dp))
                        )
                    }
                }

                // FAB Area (20% of height)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(0.2f)
                        .padding(6.dp),
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                    )
                }
            }
        }
    }
}
