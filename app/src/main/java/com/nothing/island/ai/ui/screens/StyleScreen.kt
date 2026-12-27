package com.nothing.island.ai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothing.island.ai.data.IslandPreferencesRepository
import com.nothing.island.ai.ui.components.tactileClickable
import com.nothing.island.ai.ui.components.CutoutTypeSegmentedSelector
import com.nothing.island.ai.ui.components.ExpandedPillShape
import com.nothing.island.ai.ui.components.IslandCard
import com.nothing.island.ai.ui.components.MascotPicker
import com.nothing.island.ai.ui.components.MascotSprites
import com.nothing.island.ai.ui.components.mascotByName
import com.nothing.island.ai.ui.components.NothingStepperSlider
import com.nothing.island.ai.ui.components.NothingSwitch
import com.nothing.island.ai.ui.components.SectionHeader
import com.nothing.island.ai.ui.theme.AppThemeMode
import com.nothing.island.ai.ui.theme.IslandSignatureTheme
import com.nothing.island.ai.ui.theme.LocalAppTheme
import com.nothing.island.ai.ui.theme.NothingSuccess
import com.nothing.island.ai.ui.theme.PillThemeMode
import com.nothing.island.ai.ui.theme.PillThemeResolver
import com.nothing.island.ai.ui.theme.pillThemeSurface
import kotlinx.coroutines.launch

/**
 * Visual Style Screen
 *
 * Implements:
 * 1. 2-column visual grid of live theme preview cards (Frosted Glass, AMOLED Pitch, Nothing Dot, etc.)
 * 2. 2-column tap-to-equip Pixel Mascot cards showing each mascot perched on a mini pill
 * 3. Clean accent color swatches
 */
@Composable
fun StyleScreen(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val repository = remember { IslandPreferencesRepository.getInstance(context) }
    val prefs by repository.livePreferences.collectAsState()
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val appTheme = LocalAppTheme.current

    val currentPreset = prefs.presetName.ifBlank { "Nothing Classic" }
    val selectedMascot = mascotByName(prefs.mascotSpriteName)
    val currentMascotName = selectedMascot.name
    val currentAccentHex = prefs.accentColorHex
    val effectivePreviewAccent = if (prefs.syncPillAccentWithAppTheme) {
        appTheme.accent
    } else {
        Color(currentAccentHex)
    }
    var isFineTuneExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(appTheme.background)
            .verticalScroll(scrollState)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(appTheme.accent)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "STYLE & THEMES",
                        color = appTheme.textPrimary,
                        fontSize = 18.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                }
                Text(
                    text = "APP APPEARANCE, PILL SURFACE & MASCOTS",
                    color = appTheme.textMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 0A. IN-APP THEME HORIZONTAL CAROUSEL
        SectionHeader(
            title = "APP THEME",
            badgeText = prefs.appTheme.displayName.uppercase(),
            badgeColor = appTheme.accent
        )
        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppThemeMode.entries.forEach { mode ->
                AppThemeSwatchCard(
                    mode = mode,
                    isSelected = prefs.appTheme == mode,
                    onSelect = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            repository.updateAppTheme(mode)
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 0B. PILL / OVERLAY THEME HORIZONTAL CAROUSEL
        SectionHeader(
            title = "PILL THEME",
            badgeText = prefs.pillTheme.displayName.uppercase(),
            badgeColor = appTheme.accent
        )
        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PillThemeMode.entries.forEach { mode ->
                PillThemeSwatchCard(
                    mode = mode,
                    liveAccent = effectivePreviewAccent,
                    showSnowPreview = prefs.holidaySnowfallEnabled,
                    isSelected = prefs.pillTheme == mode,
                    onSelect = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            repository.updatePillThemeMode(mode)
                            if (mode == PillThemeMode.PITCH_BLACK &&
                                IslandSignatureTheme.resolve(currentPreset) != IslandSignatureTheme.NOTHING_CLASSIC
                            ) {
                                repository.updatePillTheme(
                                    backgroundHex = mode.backgroundColorHex,
                                    accentHex = prefs.accentColorHex,
                                    presetName = IslandSignatureTheme.NOTHING_CLASSIC.displayName
                                )
                            }
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        IslandCard(contentPadding = 14.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .tactileClickable(pressedScale = 0.985f, hapticFeedback = true) {
                        coroutineScope.launch {
                            repository.updateSyncPillAccentWithAppTheme(!prefs.syncPillAccentWithAppTheme)
                        }
                    },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sync Pill Accent with App Theme",
                        color = appTheme.textPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Matches the floating island accent ring and indicators to your active app theme.",
                        color = appTheme.textSecondary,
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                NothingSwitch(
                    checked = prefs.syncPillAccentWithAppTheme,
                    onCheckedChange = { enabled ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            repository.updateSyncPillAccentWithAppTheme(enabled)
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 0C. CHRISTMAS EDITION (OPT-IN SEASONAL EFFECTS)
        SectionHeader(
            title = "CHRISTMAS EDITION",
            badgeText = "HOLIDAY",
            badgeColor = Color(0xFFD71921)
        )
        Spacer(modifier = Modifier.height(6.dp))

        IslandCard(contentPadding = 14.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactileClickable(pressedScale = 0.985f, hapticFeedback = true) {
                            coroutineScope.launch {
                                repository.updateHolidaySnowfallEnabled(!prefs.holidaySnowfallEnabled)
                            }
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Falling Snowflakes on Pill",
                            color = appTheme.textPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Gentle pixel snow drifting across compact pill wings & expanded dashboard.",
                            color = appTheme.textSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    NothingSwitch(
                        checked = prefs.holidaySnowfallEnabled,
                        onCheckedChange = { enabled ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            coroutineScope.launch {
                                repository.updateHolidaySnowfallEnabled(enabled)
                            }
                        }
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(appTheme.divider)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactileClickable(pressedScale = 0.985f, hapticFeedback = true) {
                            coroutineScope.launch {
                                repository.updateHolidaySantaHatEnabled(!prefs.holidaySantaHatEnabled)
                            }
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.nothing.island.ai.ui.components.ChibiCharacterPreviewCanvas(
                        variant = com.nothing.island.ai.ui.components.resolveChibiVariant(prefs.mascotSpriteName),
                        reducedMotion = prefs.reducedMotionEnabled,
                        holidaySantaHatEnabled = prefs.holidaySantaHatEnabled,
                        sizeDp = 30.dp,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Santa Hat on Companion",
                            color = appTheme.textPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Adds a Nothing Red Santa cap & pom-pom onto Matrix Dot Cat or any chibi.",
                            color = appTheme.textSecondary,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    NothingSwitch(
                        checked = prefs.holidaySantaHatEnabled,
                        onCheckedChange = { enabled ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            coroutineScope.launch {
                                repository.updateHolidaySantaHatEnabled(enabled)
                            }
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 1. ACCENT COLOR SWATCHES
        SectionHeader(
            title = "ACCENT COLOR",
            badgeText = "SURGICAL",
            badgeColor = appTheme.accent
        )
        Spacer(modifier = Modifier.height(6.dp))

        IslandCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Select alert highlights and active glyph color:",
                    color = appTheme.textSecondary,
                    fontSize = 12.sp
                )

                val accentSwatches = listOf(
                    "Nothing Red" to 0xFFD71921L,
                    "Glyph White" to 0xFFFFFFFFL,
                    "Cyber Cyan" to 0xFF00E5FFL,
                    "Electric Amber" to 0xFFFF6B00L,
                    "Acid Green" to 0xFF30D158L,
                    "Electric Violet" to 0xFFB388FFL,
                    "Solar Yellow" to 0xFFFFD60AL
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    accentSwatches.forEach { (name, hex) ->
                        val isSelected = currentAccentHex == hex
                        val swatchColor = Color(hex)

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    coroutineScope.launch {
                                        repository.updateLiveCalibration(accentColorHex = hex)
                                        repository.persistCurrentCalibration()
                                    }
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                                    .border(
                                        width = if (isSelected) 3.dp else 1.dp,
                                        color = if (isSelected) appTheme.textPrimary else appTheme.borderProminent,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (hex == 0xFFFFFFFFL) Color.Black else Color.White)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = name.split(" ").last(),
                                color = if (isSelected) appTheme.textPrimary else appTheme.textMuted,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 2. 2-COLUMN VISUAL GRID OF LIVE THEME PREVIEW CARDS
        SectionHeader(
            title = "ISLAND THEMES",
            badgeText = "LIVE PREVIEWS",
            badgeColor = appTheme.accent
        )
        Spacer(modifier = Modifier.height(6.dp))

        val themes = listOf(
            ThemePresentation(
                key = "Glassmorphic Frosted",
                displayName = "Frosted Glass",
                subtitle = "Translucent acrylic with specular rim",
                bgPreview = Color(0xD6222222),
                borderPreview = Color(0x80FFFFFF),
                accentPreview = Color.White
            ),
            ThemePresentation(
                key = "High-Contrast Inverted",
                displayName = "AMOLED Pitch",
                subtitle = "Pure pitch canvas & high-contrast punch",
                bgPreview = Color(0xFF000000),
                borderPreview = Color(0xFF2B2B30),
                accentPreview = Color(0xFFD71921)
            ),
            ThemePresentation(
                key = "Nothing Classic",
                displayName = "Nothing Dot",
                subtitle = "Monochrome dot matrix with surgical red",
                bgPreview = Color(0xFF000000),
                borderPreview = Color(0xFF333333),
                accentPreview = Color(0xFFD71921),
                isDotMatrix = true
            ),
            ThemePresentation(
                key = "Glyph Arc",
                displayName = "Glyph Arc",
                subtitle = "Dual illuminated arcs with LED meters",
                bgPreview = Color(0xFF050505),
                borderPreview = Color(0xFF444444),
                accentPreview = Color.White
            ),
            ThemePresentation(
                key = "Tape Deck",
                displayName = "Tape Deck",
                subtitle = "Charcoal finish with analog cassette vibe",
                bgPreview = Color(0xFF1E1E1E),
                borderPreview = Color(0xFF444444),
                accentPreview = Color(0xFFD71921)
            )
        )

        // 2-Column Grid of Theme Cards
        for (i in themes.indices step 2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ThemeCard(
                    theme = themes[i],
                    isSelected = currentPreset.equals(themes[i].key, ignoreCase = true) ||
                            (themes[i].displayName == "Nothing Dot" && currentPreset == "Nothing Classic") ||
                            (themes[i].displayName == "Frosted Glass" && currentPreset.contains("Frosted", ignoreCase = true)),
                    onSelect = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            val sigTheme = IslandSignatureTheme.resolve(themes[i].key)
                            repository.updatePillTheme(
                                backgroundHex = sigTheme.pillBackgroundColorHex,
                                accentHex = sigTheme.accentColorHex,
                                presetName = sigTheme.displayName
                            )
                        }
                    },
                    modifier = Modifier.weight(1f)
                )

                if (i + 1 < themes.size) {
                    ThemeCard(
                        theme = themes[i + 1],
                        isSelected = currentPreset.equals(themes[i + 1].key, ignoreCase = true) ||
                                (themes[i + 1].displayName == "Nothing Dot" && currentPreset == "Nothing Classic") ||
                                (themes[i + 1].displayName == "Frosted Glass" && currentPreset.contains("Frosted", ignoreCase = true)),
                        onSelect = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            coroutineScope.launch {
                                val sigTheme = IslandSignatureTheme.resolve(themes[i + 1].key)
                                repository.updatePillTheme(
                                    backgroundHex = sigTheme.pillBackgroundColorHex,
                                    accentHex = sigTheme.accentColorHex,
                                    presetName = sigTheme.displayName
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 3. 2-COLUMN TAP-TO-EQUIP CHIBI & PIXEL COMPANION CARDS
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionHeader(
                title = "COMPANIONS",
                badgeText = if (prefs.mascotEnabled) "ON" else "OFF",
                badgeColor = if (prefs.mascotEnabled) NothingSuccess else appTheme.textMuted
            )
            NothingSwitch(
                checked = prefs.mascotEnabled,
                onCheckedChange = { enabled ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    coroutineScope.launch {
                        repository.updateMascot(enabled, currentMascotName)
                    }
                }
            )
        }

        IslandCard {
            Text(
                text = "Matrix Dot Cat plus 11 Chibi Anime companions. Tap any character to equip—each reacts to music, charging, and incoming calls.",
                color = appTheme.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        MascotPicker(
            selected = selectedMascot,
            onSelect = { sprite ->
                coroutineScope.launch {
                    repository.updateMascot(true, sprite.name)
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(18.dp))

        // 4. FINE-TUNE SHAPE & MASCOT EXPANDABLE CARD
        SectionHeader(
            title = "FINE-TUNE SHAPE & MOTION",
            badgeText = "CUSTOM",
            badgeColor = appTheme.accent
        )
        Spacer(modifier = Modifier.height(6.dp))

        IslandCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val fineTuneRotation by animateFloatAsState(
                    targetValue = if (isFineTuneExpanded) 180f else 0f,
                    animationSpec = tween(180),
                    label = "fineTuneChevron"
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isFineTuneExpanded = !isFineTuneExpanded
                        }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Fine-Tune Shape & Mascot",
                            color = appTheme.textPrimary,
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Pill height, corner radius rounding, cutout avoidance & motion",
                            color = appTheme.textSecondary,
                            fontSize = 12.sp
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(appTheme.elevatedSurface)
                            .border(1.dp, appTheme.divider, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "▼",
                            color = appTheme.textPrimary,
                            fontSize = 11.sp,
                            modifier = Modifier.rotate(fineTuneRotation)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = isFineTuneExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        CutoutTypeSegmentedSelector(
                            selected = prefs.cutoutType,
                            onSelect = { selectedType ->
                                coroutineScope.launch {
                                    repository.applyCutoutPreset(selectedType)
                                }
                            },
                        )

                        // 1. Pill Height Stepper
                        NothingStepperSlider(
                            value = prefs.compactHeightDp,
                            onValueChange = { heightVal ->
                                repository.updateLiveCalibration(compactHeightDp = heightVal)
                                coroutineScope.launch {
                                    repository.persistCurrentCalibration()
                                }
                            },
                            valueRange = 28f..48f,
                            stepSize = 1f,
                            label = "Capsule Height",
                            formattedValue = "${prefs.compactHeightDp.toInt()} DP"
                        )

                        // 2. Corner Radius Stepper
                        NothingStepperSlider(
                            value = prefs.cornerRadiusDp,
                            onValueChange = { radiusVal ->
                                repository.updateLiveCalibration(cornerRadiusDp = radiusVal)
                                coroutineScope.launch {
                                    repository.persistCurrentCalibration()
                                }
                            },
                            valueRange = 10f..26f,
                            stepSize = 1f,
                            label = "Corner Rounding Radius",
                            formattedValue = "${prefs.cornerRadiusDp.toInt()} DP"
                        )

                        // 3. Avoid Camera Cutout
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tactileClickable(pressedScale = 0.985f, hapticFeedback = true) {
                                    val newCutout = !prefs.isCameraCutoutEnabled
                                    repository.updateLiveCalibration(isCameraCutoutEnabled = newCutout)
                                    coroutineScope.launch {
                                        repository.updateCameraCutoutEnabled(newCutout)
                                        repository.persistCurrentCalibration()
                                    }
                                }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Expanded Card U-Notch",
                                    color = appTheme.textPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Contours expanded cards into a U-notch around the front camera lens.",
                                    color = appTheme.textSecondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            NothingSwitch(
                                checked = prefs.isCameraCutoutEnabled,
                                onCheckedChange = { isChecked ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    repository.updateLiveCalibration(isCameraCutoutEnabled = isChecked)
                                    coroutineScope.launch {
                                        repository.updateCameraCutoutEnabled(isChecked)
                                        repository.persistCurrentCalibration()
                                    }
                                }
                            )
                        }

                        AnimatedVisibility(
                            visible = prefs.isCameraCutoutEnabled,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) {
                            val formattedNotchX = if (prefs.expandedOffsetX > 0f) {
                                "+${prefs.expandedOffsetX.toInt()} DP"
                            } else {
                                "${prefs.expandedOffsetX.toInt()} DP"
                            }
                            NothingStepperSlider(
                                value = prefs.expandedOffsetX,
                                onValueChange = { offsetVal ->
                                    repository.updateLiveCalibration(expandedOffsetX = offsetVal)
                                    coroutineScope.launch {
                                        repository.persistCurrentCalibration()
                                    }
                                },
                                valueRange = -60f..60f,
                                stepSize = 1f,
                                label = "U-Notch Alignment (X)",
                                formattedValue = formattedNotchX,
                            )
                        }

                        // 3B. Expanded Card Shape (Standard vs Curved Drop)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column {
                                Text(
                                    text = "Expanded Card Shape",
                                    color = appTheme.textPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Optional Curved Drop U-arc silhouette with a corner-hinge sweep on expand.",
                                    color = appTheme.textSecondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ExpandedPillShape.entries.forEach { shapeOption ->
                                    val isSelected = prefs.expandedPillShape == shapeOption
                                    val bg by animateColorAsState(
                                        targetValue = if (isSelected) appTheme.accent.copy(alpha = 0.22f) else appTheme.elevatedSurface,
                                        animationSpec = tween(180),
                                        label = "expandedShapeBg_${shapeOption.name}",
                                    )
                                    val border by animateColorAsState(
                                        targetValue = if (isSelected) appTheme.accent else appTheme.divider,
                                        animationSpec = tween(180),
                                        label = "expandedShapeBorder_${shapeOption.name}",
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(bg)
                                            .border(1.dp, border, RoundedCornerShape(10.dp))
                                            .tactileClickable(pressedScale = 0.97f, hapticFeedback = true) {
                                                coroutineScope.launch {
                                                    repository.updateExpandedPillShape(shapeOption)
                                                }
                                            }
                                            .padding(vertical = 10.dp, horizontal = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = shapeOption.displayName,
                                            color = if (isSelected) appTheme.textPrimary else appTheme.textSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }

                        // 3C. Nothing-OS Dot-Matrix Expand Ripple Toggle
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tactileClickable(pressedScale = 0.985f, hapticFeedback = true) {
                                    coroutineScope.launch {
                                        repository.updateDotMatrixRippleEnabled(!prefs.dotMatrixRippleEnabled)
                                    }
                                }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Dot-Matrix Expand Ripple",
                                    color = appTheme.textPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Radiates a subtle radial dot-matrix shimmer behind cards when expanding.",
                                    color = appTheme.textSecondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            NothingSwitch(
                                checked = prefs.dotMatrixRippleEnabled,
                                onCheckedChange = { isChecked ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    coroutineScope.launch {
                                        repository.updateDotMatrixRippleEnabled(isChecked)
                                    }
                                }
                            )
                        }

                        // 4. Reduced Motion Animation Toggle
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .tactileClickable(pressedScale = 0.985f, hapticFeedback = true) {
                                    coroutineScope.launch {
                                        repository.updateReducedMotion(!prefs.reducedMotionEnabled)
                                    }
                                }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Reduced Motion Animations",
                                    color = appTheme.textPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Replaces spring physics with instant mechanical fades to maximize battery life.",
                                    color = appTheme.textSecondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            NothingSwitch(
                                checked = prefs.reducedMotionEnabled,
                                onCheckedChange = { isChecked ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    coroutineScope.launch {
                                        repository.updateReducedMotion(isChecked)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}

private data class ThemePresentation(
    val key: String,
    val displayName: String,
    val subtitle: String,
    val bgPreview: Color,
    val borderPreview: Color,
    val accentPreview: Color,
    val isDotMatrix: Boolean = false
)

@Composable
private fun AppThemeSwatchCard(
    mode: AppThemeMode,
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    val activeTheme = LocalAppTheme.current
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) activeTheme.accent else activeTheme.divider,
        animationSpec = tween(180),
        label = "appThemeCardBorder"
    )

    Column(
        modifier = Modifier
            .width(146.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(activeTheme.cardSurface)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
            .tactileClickable(pressedScale = 0.96f, hapticFeedback = true) { onSelect() }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Mini Companion App Surface Preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(mode.background)
                .border(1.dp, mode.divider, RoundedCornerShape(10.dp))
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(mode.accent)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Box(
                            modifier = Modifier
                                .size(width = 36.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(mode.textPrimary.copy(alpha = 0.85f))
                        )
                    }
                    Text(
                        text = "::",
                        color = mode.textSecondary,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Mini Elevated Card inside Preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(mode.cardSurface)
                        .border(1.dp, mode.divider, RoundedCornerShape(7.dp))
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 48.dp, height = 4.dp)
                                .clip(CircleShape)
                                .background(mode.textSecondary.copy(alpha = 0.7f))
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 14.dp, height = 7.dp)
                                .clip(CircleShape)
                                .background(mode.accent)
                        )
                    }
                }
            }
        }

        Column {
            Text(
                text = mode.displayName,
                color = activeTheme.textPrimary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = mode.subtitle,
                color = activeTheme.textSecondary,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun PillThemeSwatchCard(
    mode: PillThemeMode,
    liveAccent: Color,
    showSnowPreview: Boolean = false,
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    val activeTheme = LocalAppTheme.current
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) activeTheme.accent else activeTheme.divider,
        animationSpec = tween(180),
        label = "pillThemeCardBorder"
    )
    val previewStyle = PillThemeResolver.resolve(
        pillTheme = mode,
        appTheme = activeTheme,
        syncPillAccentWithAppTheme = false,
        customAccentHex = activeTheme.accentHex,
    )

    Column(
        modifier = Modifier
            .width(156.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(activeTheme.cardSurface)
            .border(if (isSelected) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
            .tactileClickable(pressedScale = 0.96f, hapticFeedback = true) { onSelect() }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Mini Wallpaper/Bezel Stage Preview showing opacity, dual rim, dot grid & contrast
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    when (mode) {
                        PillThemeMode.FROSTED_GLASS -> androidx.compose.ui.graphics.Brush.linearGradient(
                            colors = listOf(Color(0xFF222A38), Color(0xFF56657A), Color(0xFF1A1E24))
                        )
                        PillThemeMode.MATTE_CERAMIC -> androidx.compose.ui.graphics.Brush.linearGradient(
                            colors = listOf(Color(0xFFDADCE2), Color(0xFFC8CCD4))
                        )
                        PillThemeMode.WINTER_FROST -> androidx.compose.ui.graphics.Brush.linearGradient(
                            colors = listOf(Color(0xFF0A1628), Color(0xFF1E3A5F), Color(0xFF080E18))
                        )
                        else -> androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(Color(0xFF06070A), Color(0xFF12141A))
                        )
                    }
                )
                .border(1.dp, activeTheme.divider, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(width = 116.dp, height = 30.dp)
                    .pillThemeSurface(
                        style = previewStyle,
                        shape = RoundedCornerShape(15.dp),
                        showActiveGlyphDot = true,
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (mode == PillThemeMode.WINTER_FROST || showSnowPreview) {
                    com.nothing.island.ai.ui.components.HolidaySnowfallOverlay(
                        isCompact = true,
                        skipCenterCutout = false,
                        reducedMotionEnabled = false,
                        lightSurface = mode.isLightSurface,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(
                                when (mode) {
                                    PillThemeMode.NOTHING_GLYPH -> Color(0xFFD71921)
                                    PillThemeMode.MATTE_CERAMIC -> Color(0xFF111113)
                                    PillThemeMode.WINTER_FROST -> Color(0xFF7DD3FC)
                                    else -> liveAccent.copy(alpha = 0.9f)
                                }
                            )
                    )
                    Text(
                        text = when (mode) {
                            PillThemeMode.DOT_MATRIX -> ":: ◉ ::"
                            PillThemeMode.NOTHING_GLYPH -> "── ◉ ──"
                            PillThemeMode.WINTER_FROST -> "❄ ◉ ❄"
                            else -> "• ◉ •"
                        },
                        color = mode.textPrimary.copy(alpha = 0.92f),
                        fontSize = 8.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(mode.textSecondary)
                    )
                }
            }
        }

        Column {
            Text(
                text = mode.displayName,
                color = activeTheme.textPrimary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = mode.subtitle,
                color = activeTheme.textSecondary,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun ThemeCard(
    theme: ThemePresentation,
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val appTheme = LocalAppTheme.current
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) appTheme.accent else appTheme.divider,
        animationSpec = tween(180),
        label = "themeBorder"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(appTheme.elevatedSurface)
            .border(width = if (isSelected) 1.5.dp else 1.dp, color = borderColor, shape = RoundedCornerShape(16.dp))
            .clickable { onSelect() }
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Live Mini-Pill Preview Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF070707)),
                contentAlignment = Alignment.Center
            ) {
                // Mini Pill Capsule
                Box(
                    modifier = Modifier
                        .size(width = 100.dp, height = 28.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(theme.bgPreview)
                        .border(1.dp, theme.borderPreview, RoundedCornerShape(14.dp))
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(theme.accentPreview)
                        )
                        Text(
                            text = if (theme.isDotMatrix) ":: ::" else "● ●",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 8.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.6f))
                        )
                    }
                }
            }

            // Theme details
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = theme.displayName,
                        color = appTheme.textPrimary,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(appTheme.accent)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = theme.subtitle,
                    color = appTheme.textSecondary,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp
                )
            }

            // Equip Badge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) appTheme.accent else Color.Transparent)
                    .border(1.dp, if (isSelected) appTheme.accent else appTheme.divider, RoundedCornerShape(8.dp))
                    .padding(vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isSelected) "EQUIPPED ✓" else "EQUIP",
                    color = if (isSelected) appTheme.onAccent else appTheme.textSecondary,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
