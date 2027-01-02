// 文件路径: feature/video/ui/components/VideoSettingsPanel.kt
package com.android.purebilibili.feature.video.ui.components

import com.android.purebilibili.core.ui.components.AppTextButton as TextButton
import com.android.purebilibili.core.ui.components.AppSlider as Slider
import com.android.purebilibili.core.ui.AppAlertDialog as AlertDialog

import com.android.purebilibili.core.store.FullscreenActionCount
import com.android.purebilibili.core.store.FullscreenActionCountSettings
import com.android.purebilibili.core.store.ChapterBarPosition
import com.android.purebilibili.core.store.ChapterDisplayMode
import com.android.purebilibili.core.store.player.PlayerMenuConfiguration
import com.android.purebilibili.core.store.player.PlayerMenuStore
import com.android.purebilibili.feature.video.ui.components.FullscreenMoreMenuEntry.*
import com.android.purebilibili.core.theme.AppUiStyle
import com.android.purebilibili.core.theme.LocalAppUiStyle
import com.android.purebilibili.core.ui.AppContentColors
import com.android.purebilibili.core.ui.components.AppIcon
import com.android.purebilibili.core.ui.components.AppRadioButton
import com.android.purebilibili.core.ui.motion.folmeExpandEnterTransition
import com.android.purebilibili.core.ui.motion.folmeExpandExitTransition
import com.android.purebilibili.core.ui.components.AppText
import com.android.purebilibili.core.ui.components.AppHorizontalDivider

import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.android.purebilibili.core.ui.components.appHorizontalScroll as horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import com.android.purebilibili.core.ui.components.AppLazyColumn as LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PhotoCamera
import com.android.purebilibili.core.ui.AppModalBottomSheet
import com.android.purebilibili.core.ui.rememberAppPlayerChromeProfile
import com.android.purebilibili.core.ui.rememberAppCodecIcon
import com.android.purebilibili.core.ui.rememberAppDownloadIcon
import com.android.purebilibili.core.ui.rememberAppFlipHorizontalIcon
import com.android.purebilibili.core.ui.rememberAppFlipVerticalIcon
import com.android.purebilibili.core.ui.rememberAppGestureTapIcon
import com.android.purebilibili.core.ui.rememberAppSettingsIcon
import com.android.purebilibili.core.ui.rememberAppMusicIcon
import com.android.purebilibili.core.ui.rememberAppQualityIcon
import com.android.purebilibili.core.ui.rememberAppSpeedIcon
import com.android.purebilibili.core.ui.components.PlaybackSpeedPreferenceControl
import com.android.purebilibili.core.ui.components.LongPressSpeedPreferenceControl
import com.android.purebilibili.core.ui.components.AppSurface
import com.android.purebilibili.core.ui.components.AppSwitchPreference
import com.android.purebilibili.core.ui.components.formatPlaybackSpeed
import com.android.purebilibili.data.model.response.AiAudioInfo
import com.android.purebilibili.plugin.sdk.CdnLineDiagnostic
import com.android.purebilibili.feature.anime4k.Anime4KBypassReason
import com.android.purebilibili.plugin.sdk.Anime4KPreset
import com.android.purebilibili.plugin.sdk.DEFAULT_FSR_SHARPNESS
import com.android.purebilibili.plugin.sdk.VideoEnhancementAlgorithm
import com.android.purebilibili.feature.video.playback.audio.AudioQualityOption
import com.android.purebilibili.feature.video.viewmodel.normalizeCodecFamilyKey
import com.android.purebilibili.feature.video.ui.overlay.resolvePiliCodecPreferenceOptions
import com.android.purebilibili.core.ui.AppSurfaceTokens
import com.android.purebilibili.core.ui.AppSpacingTokens
import com.android.purebilibili.core.ui.isMiuixNonGlassEnabled
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.purebilibili.core.ui.AppShapes
import com.android.purebilibili.core.ui.ContainerLevel
import com.android.purebilibili.feature.settings.SettingsIconRole
import com.android.purebilibili.feature.settings.rememberSettingsSemanticIcon
import androidx.compose.ui.res.stringResource
import com.android.purebilibili.R

@Composable
private fun piliCodecLabel(codec: String?): String = when (normalizeCodecFamilyKey(codec)) {
    "avc1" -> "AVC (H.264)"
    "hev1" -> "HEVC (H.265)"
    "av01" -> "AV1"
    "dvh1", "dvhe" -> "Dolby Vision"
    else -> codec ?: stringResource(R.string.w9v_unknown)
}

private enum class VideoSettingsPanelTextRole {
    TITLE,
    BODY,
    OPTION,
    DIAGNOSTIC,
}

@Composable
private fun VideoSettingsPanelText(
    text: String,
    role: VideoSettingsPanelTextRole,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    legacyFontWeight: FontWeight? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val style = when (role) {
        VideoSettingsPanelTextRole.TITLE -> MaterialTheme.typography.titleSmall
        VideoSettingsPanelTextRole.BODY -> MaterialTheme.typography.bodySmall
        VideoSettingsPanelTextRole.OPTION -> MaterialTheme.typography.labelMedium
        VideoSettingsPanelTextRole.DIAGNOSTIC -> MaterialTheme.typography.labelSmall
    }
    AppText(
        text = text,
        modifier = modifier,
        color = color,
        style = style,
        fontWeight = legacyFontWeight,
        maxLines = maxLines,
        overflow = overflow,
    )
}

internal data class VideoSettingsPanelVisualSpec(
    val rowHorizontalPadding: androidx.compose.ui.unit.Dp,
    val rowVerticalPadding: androidx.compose.ui.unit.Dp,
    val rowMinHeight: androidx.compose.ui.unit.Dp,
    val iconSize: androidx.compose.ui.unit.Dp,
    val iconGap: androidx.compose.ui.unit.Dp,
    val dividerHorizontalPadding: androidx.compose.ui.unit.Dp,
    val dividerAlpha: Float,
    val chipHeight: androidx.compose.ui.unit.Dp,
    val chipCornerRadius: androidx.compose.ui.unit.Dp,
    val chipHorizontalPadding: androidx.compose.ui.unit.Dp,
    val chipSpacing: androidx.compose.ui.unit.Dp
)

internal fun resolveVideoSettingsPanelVisualSpec(
    usesTonalContainerTreatment: Boolean,
    useMiuixNonGlassPresentation: Boolean,
): VideoSettingsPanelVisualSpec {
    return if (useMiuixNonGlassPresentation) {
        VideoSettingsPanelVisualSpec(
            rowHorizontalPadding = AppSpacingTokens.Large,
            rowVerticalPadding = AppSpacingTokens.Medium,
            rowMinHeight = 56.dp,
            iconSize = 20.dp,
            iconGap = AppSpacingTokens.Medium,
            dividerHorizontalPadding = AppSpacingTokens.Large,
            dividerAlpha = 0.18f,
            chipHeight = 36.dp,
            chipCornerRadius = 10.dp,
            chipHorizontalPadding = AppSpacingTokens.Medium,
            chipSpacing = 9.dp,
        )
    } else if (usesTonalContainerTreatment) {
        VideoSettingsPanelVisualSpec(
            rowHorizontalPadding = 16.dp,
            rowVerticalPadding = 12.dp,
            rowMinHeight = 56.dp,
            iconSize = 20.dp,
            iconGap = 12.dp,
            dividerHorizontalPadding = 16.dp,
            dividerAlpha = 0.18f,
            chipHeight = 34.dp,
            chipCornerRadius = 17.dp,
            chipHorizontalPadding = 13.dp,
            chipSpacing = 7.dp
        )
    } else {
        VideoSettingsPanelVisualSpec(
            rowHorizontalPadding = 16.dp,
            rowVerticalPadding = 14.dp,
            rowMinHeight = 52.dp,
            iconSize = 24.dp,
            iconGap = 16.dp,
            dividerHorizontalPadding = 16.dp,
            dividerAlpha = 0.5f,
            chipHeight = 32.dp,
            chipCornerRadius = 16.dp,
            chipHorizontalPadding = 12.dp,
            chipSpacing = 8.dp
        )
    }
}

@Composable
private fun rememberVideoSettingsPanelVisualSpec(): VideoSettingsPanelVisualSpec {
    val useMiuixNonGlassPresentation = isMiuixNonGlassEnabled()
    val usesTonalContainerTreatment = rememberAppPlayerChromeProfile()
        .effects
        .usesTonalContainerTreatment
    return remember(usesTonalContainerTreatment, useMiuixNonGlassPresentation) {
        resolveVideoSettingsPanelVisualSpec(
            usesTonalContainerTreatment = usesTonalContainerTreatment,
            useMiuixNonGlassPresentation = useMiuixNonGlassPresentation,
        )
    }
}

@Composable
private fun videoSettingsPrimaryTextColor(): Color =
    if (LocalPlayerGlassSettingsSurface.current) Color.White.copy(alpha = 0.96f)
    else AppContentColors.primaryText()

@Composable
private fun videoSettingsSecondaryTextColor(): Color =
    if (LocalPlayerGlassSettingsSurface.current) Color.White.copy(alpha = 0.78f)
    else AppContentColors.secondaryText()

@Composable
private fun videoSettingsIconTint(): Color =
    if (LocalPlayerGlassSettingsSurface.current) Color.White.copy(alpha = 0.84f)
    else AppContentColors.secondaryText()

@Composable
private fun videoSettingsChipContainerColor(isSelected: Boolean): Color {
    if (LocalPlayerGlassSettingsSurface.current) {
        return if (isSelected) MaterialTheme.colorScheme.primaryContainer
        else Color.White.copy(alpha = 0.13f)
    }
    if (isMiuixNonGlassEnabled()) return playerOptionContainerColor(isSelected, AppSurfaceTokens.surfaceContainerHigh())
    val usesTonalContainerTreatment = rememberAppPlayerChromeProfile()
        .effects
        .usesTonalContainerTreatment
    return if (usesTonalContainerTreatment) {
        if (isSelected) AppSurfaceTokens.secondaryContainer() else AppSurfaceTokens.surfaceContainerHigh()
    } else {
        if (isSelected) AppContentColors.accent() else MaterialTheme.colorScheme.surfaceVariant
    }
}

@Composable
private fun videoSettingsChipContentColor(isSelected: Boolean): Color {
    if (LocalPlayerGlassSettingsSurface.current) {
        return if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
        else Color.White.copy(alpha = 0.90f)
    }
    if (isMiuixNonGlassEnabled()) return playerOptionContentColor(isSelected, AppContentColors.secondaryText())
    val usesTonalContainerTreatment = rememberAppPlayerChromeProfile()
        .effects
        .usesTonalContainerTreatment
    return if (usesTonalContainerTreatment) {
        if (isSelected) AppSurfaceTokens.onSecondaryContainer() else AppSurfaceTokens.onSurfaceVariantSummary()
    } else {
        if (isSelected) AppContentColors.onAccent() else AppContentColors.secondaryText()
    }
}

@Composable
private fun videoSettingsChipBorder(isSelected: Boolean): BorderStroke? {
    if (!LocalPlayerGlassSettingsSurface.current) return null
    return if (isSelected) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f))
    } else {
        BorderStroke(0.75.dp, Color.White.copy(alpha = 0.16f))
    }
}

private fun videoSettingsPageDepth(page: String): Int = when (page) {
    "main" -> 0
    "playbackSettings", "advanced", "sleep", "quality", "gestureGuide", "actionCounts", "topBarItems" -> 1
    "cdnAdvanced" -> 3
    else -> 2
}

private fun resolveVideoSettingsParentPage(
    page: String,
    customizeFullscreenMoreMenu: Boolean,
): String = when (page) {
    "cdnAdvanced" -> "cdn"
    "abLoop", "enhancement", "cdn", "transform", "audio", "codec" ->
        if (customizeFullscreenMoreMenu) "playbackSettings" else "main"
    else -> "main"
}

@Composable
private fun resolveVideoSettingsPageTitle(page: String): String = when (page) {
    "main" -> stringResource(R.string.w9v_more_actions)
    "playbackSettings" -> stringResource(R.string.w9v_entry_playback_settings)
    "advanced" -> ADVANCED.localizedTitle()
    "quality" -> stringResource(R.string.w9v_entry_quality)
    "audio" -> stringResource(R.string.w9v_entry_audio_quality)
    "codec" -> stringResource(R.string.w9v_entry_codec)
    "cdn" -> stringResource(R.string.w9v_entry_cdn)
    "cdnAdvanced" -> stringResource(R.string.w9v_cdn_diagnostics)
    "transform" -> stringResource(R.string.w9v_entry_transform)
    "abLoop" -> stringResource(R.string.w9v_entry_ab_loop)
    "enhancement" -> stringResource(R.string.w9v_entry_enhancement)
    "sleep" -> stringResource(R.string.w9v_entry_sleep_timer)
    "gestureGuide" -> stringResource(R.string.w9v_gesture_guide_title)
    "actionCounts" -> stringResource(R.string.w9v_entry_action_counts)
    "topBarItems" -> stringResource(R.string.w9v_entry_top_bar_items)
    else -> stringResource(R.string.w9v_more_actions)
}

@Composable
private fun VideoSettingsPanelHeader(
    title: String,
    canNavigateBack: Boolean,
    showCloseButton: Boolean,
    onBack: () -> Unit,
    onClose: () -> Unit,
) {
    val primaryColor = videoSettingsPrimaryTextColor()
    val iconColor = videoSettingsIconTint()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(
                    start = if (canNavigateBack) 6.dp else 16.dp,
                    end = if (showCloseButton) 6.dp else 16.dp,
                    top = 4.dp,
                    bottom = 4.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (canNavigateBack) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    AppIcon(
                        imageVector = Icons.Outlined.ArrowBack,
                        contentDescription = stringResource(R.string.w9v_back),
                        tint = primaryColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
            AppText(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = primaryColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (showCloseButton) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    AppIcon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.w9v_close),
                        tint = iconColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        SettingsDivider()
    }
}

@Composable
private fun VideoSettingsSectionHeader(
    icon: ImageVector?,
    title: String,
    badgeText: String? = null,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    iconSize: androidx.compose.ui.unit.Dp,
    iconGap: androidx.compose.ui.unit.Dp,
) {
    val isGlass = LocalPlayerGlassSettingsSurface.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            AppIcon(
                imageVector = icon,
                contentDescription = null,
                tint = videoSettingsIconTint(),
                modifier = Modifier.size(iconSize),
            )
            Spacer(modifier = Modifier.width(iconGap))
        }
        VideoSettingsPanelText(
            text = title,
            role = VideoSettingsPanelTextRole.TITLE,
            legacyFontWeight = FontWeight.Medium,
            color = videoSettingsPrimaryTextColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (!badgeText.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            AppSurface(
                shape = RoundedCornerShape(8.dp),
                color = if (isGlass) Color.White.copy(alpha = 0.14f)
                else AppSurfaceTokens.surfaceContainerHigh().copy(alpha = 0.72f),
            ) {
                VideoSettingsPanelText(
                    text = badgeText,
                    role = VideoSettingsPanelTextRole.DIAGNOSTIC,
                    color = videoSettingsSecondaryTextColor(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun VideoSettingsOptionChip(
    label: String,
    selected: Boolean,
    height: androidx.compose.ui.unit.Dp,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    cornerRadius: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val allowMotion = com.android.purebilibili.core.ui.LocalComponentMotionEnabled.current &&
        !com.android.purebilibili.core.ui.motion.rememberSystemReduceMotion()
    val haptics = com.android.purebilibili.core.ui.rememberAppHapticFeedback(
        com.android.purebilibili.core.ui.AppHapticScene.CONTROLS,
    )
    val containerColor by animateColorAsState(
        targetValue = videoSettingsChipContainerColor(selected),
        animationSpec = if (allowMotion) com.android.purebilibili.core.ui.motion.continuityTween(160)
        else androidx.compose.animation.core.snap(),
        label = "video_settings_chip_bg",
    )
    val contentColor by animateColorAsState(
        targetValue = videoSettingsChipContentColor(selected),
        animationSpec = if (allowMotion) com.android.purebilibili.core.ui.motion.continuityTween(160)
        else androidx.compose.animation.core.snap(),
        label = "video_settings_chip_fg",
    )
    AppSurface(
        onClick = {
            if (!selected) {
                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
            }
            onClick()
        },
        shape = playerOptionShape(RoundedCornerShape(cornerRadius)),
        color = containerColor,
        border = videoSettingsChipBorder(selected),
        modifier = Modifier.height(height),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = horizontalPadding),
        ) {
            VideoSettingsPanelText(
                text = label,
                role = VideoSettingsPanelTextRole.OPTION,
                legacyFontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

/**
 *  视频设置面板 - 竖屏模式下的高级设置底部弹窗
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoSettingsPanel(
    // 定时关闭
    sleepTimerMinutes: Int?,
    onSleepTimerChange: (Int?) -> Unit,
    abLoopState: com.android.purebilibili.feature.video.playback.policy.VideoAbLoopState =
        com.android.purebilibili.feature.video.playback.policy.VideoAbLoopState(),
    onSetAbLoopPointA: () -> Unit = {},
    onSetAbLoopPointB: () -> Unit = {},
    onClearAbLoop: () -> Unit = {},
    isFullscreen: Boolean = false,
    playerBounds: androidx.compose.ui.unit.IntRect? = null,

    // 视频控制
    onReload: () -> Unit,
    onDanmakuSettingsClick: () -> Unit = {},
    onShowDanmakuPool: (() -> Unit)? = null,

    // 画质 - 内联选择
    currentQualityLabel: String,
    qualityLabels: List<String> = emptyList(),
    qualityIds: List<Int> = emptyList(),
    switchableQualityIds: List<Int> = emptyList(),
    isLoggedIn: Boolean = false,
    isVip: Boolean = false,
    onQualitySelected: (Int) -> Unit = {},

    // 倍速
    currentSpeed: Float = 1.0f,
    onSpeedChange: (Float) -> Unit = {},

    // 镜像翻转与缩放
    isFlippedHorizontal: Boolean = false,
    isFlippedVertical: Boolean = false,
    videoScale: Float = 1f,
    onFlipHorizontal: () -> Unit = {},
    onFlipVertical: () -> Unit = {},
    onVideoScaleChange: (Float) -> Unit = {},

    // 音频模式
    isAudioOnly: Boolean = false,
    onAudioOnlyToggle: () -> Unit = {},

    //  CDN 线路切换
    currentCdnIndex: Int = 0,
    cdnCount: Int = 1,
    cdnLineDiagnostics: List<CdnLineDiagnostic> = emptyList(),
    isCdnProbing: Boolean = false,
    onSwitchCdn: () -> Unit = {},
    onSwitchCdnTo: (Int) -> Unit = {},
    onProbeCdnCandidates: () -> Unit = {},

    // [New] Codec & Audio Quality
    // Passed from VideoPlaybackViewModel/SettingsManager
    currentCodec: String = "hev1",
    playingVideoCodec: String? = null,
    onCodecChange: (String) -> Unit = {},
    currentSecondCodec: String = "avc1",
    onSecondCodecChange: (String) -> Unit = {},
    currentAudioQuality: Int = -1,
    audioQualityValue: String? = null,
    availableAudioQualities: List<AudioQualityOption> = emptyList(),
    onAudioQualityChange: (Int) -> Unit = {},
    anime4kEnabled: Boolean = false,
    anime4kAvailable: Boolean = false,
    anime4kBypassReason: Anime4KBypassReason = Anime4KBypassReason.DISABLED,
    videoEnhancementAlgorithm: VideoEnhancementAlgorithm = VideoEnhancementAlgorithm.ANIME4K,
    anime4kPreset: Anime4KPreset = Anime4KPreset.FAST,
    fsrSharpness: Float = DEFAULT_FSR_SHARPNESS,
    onAnime4kToggle: (Boolean) -> Unit = {},
    onVideoEnhancementAlgorithmChange: (VideoEnhancementAlgorithm) -> Unit = {},
    onAnime4kPresetChange: (Anime4KPreset) -> Unit = {},
    onFsrSharpnessChange: (Float) -> Unit = {},
    // [New] 音频语言 (AI Translation)
    aiAudioInfo: AiAudioInfo? = null,
    currentAudioLang: String? = null,
    onAudioLangChange: (String) -> Unit = {},

    // 资源下载
    onSaveCover: () -> Unit = {},
    onCaptureScreenshot: () -> Unit = {},
    onDownloadAudio: () -> Unit = {},
    onOpenClipStudio: (() -> Unit)? = null,
    onOpenInAdjacentWindow: (() -> Unit)? = null,

    onWatchLater: (() -> Unit)? = null,
    onShowNotes: (() -> Unit)? = null,
    onDownloadVideo: (() -> Unit)? = null,
    onEditPlayUrl: (() -> Unit)? = null,
    onSubtitleSettings: (() -> Unit)? = null,
    subtitleValue: String? = null,
    onLoadSubtitle: (() -> Unit)? = null,
    onSaveSubtitle: (() -> Unit)? = null,
    onShowPlaybackInfo: (() -> Unit)? = null,
    onReport: (() -> Unit)? = null,
    onCast: (() -> Unit)? = null,
    onEnterPip: (() -> Unit)? = null,
    enterPipLabel: String? = null,
    onShare: (() -> Unit)? = null,
    playbackOrderLabel: String = stringResource(R.string.w9v_order_sequential_default),
    playbackOrderOptions: List<String> = emptyList(),
    onPlaybackOrderChange: ((Int) -> Unit)? = null,
    playerVolume: Float = 1f,
    onPlayerVolumeChange: ((Float) -> Unit)? = null,
    playerVolumeUnavailableReason: String? = null,
    audioEffectPreset: com.android.purebilibili.core.player.audio.PlayerAudioEffectPreset =
        com.android.purebilibili.core.player.audio.PlayerAudioEffectPreset.OFF,
    onAudioEffectPresetChange: ((com.android.purebilibili.core.player.audio.PlayerAudioEffectPreset) -> Unit)? = null,
    spatialAudioBadge: String? = null,
    audioOutputBadge: String? = null,
    audioOutputIdentity: String? = null,
    monoAudioEnabled: Boolean = false,
    onMonoAudioEnabledChange: ((Boolean) -> Unit)? = null,
    bluetoothSafeGainEnabled: Boolean = true,
    onBluetoothSafeGainEnabledChange: ((Boolean) -> Unit)? = null,
    bluetoothDisconnectRewindEnabled: Boolean = true,
    onBluetoothDisconnectRewindEnabledChange: ((Boolean) -> Unit)? = null,
    bluetoothMediaButtonBehavior: com.android.purebilibili.core.player.audio.BluetoothMediaButtonBehavior =
        com.android.purebilibili.core.player.audio.BluetoothMediaButtonBehavior.QUEUE_TRACK,
    onBluetoothMediaButtonBehaviorChange: ((com.android.purebilibili.core.player.audio.BluetoothMediaButtonBehavior) -> Unit)? = null,
    audioSyncOffsetMs: Int = 0,
    onAudioSyncOffsetMsChange: ((Int) -> Unit)? = null,
    bluetoothHeadphoneHiResPolicyEnabled: Boolean = false,
    onBluetoothHeadphoneHiResPolicyEnabledChange: ((Boolean) -> Unit)? = null,
    initialOpenAudioDialog: Boolean = false,
    isBackgroundPlaybackEnabled: Boolean = false,
    onBackgroundPlaybackChange: ((Boolean) -> Unit)? = null,
    availableCodecIds: List<String> = emptyList(),
    sleepWaitForCurrentVideoEnd: Boolean = false,
    onSleepWaitForCurrentVideoEndChange: ((Boolean) -> Unit)? = null,
    sleepExitApp: Boolean = false,
    onSleepExitAppChange: ((Boolean) -> Unit)? = null,
    cdnServiceLabels: List<String> = emptyList(),
    currentCdnServiceIndex: Int = 0,
    onCdnServiceSelected: ((Int) -> Unit)? = null,
    chapterDisplayMode: ChapterDisplayMode = ChapterDisplayMode.WITH_CONTROLS,
    onChapterDisplayModeChange: ((ChapterDisplayMode) -> Unit)? = null,
    chapterBarPosition: ChapterBarPosition = ChapterBarPosition.BOTTOM,
    onChapterBarPositionChange: ((ChapterBarPosition) -> Unit)? = null,
    // 两种方向与材质共用已有的诊断显示设置；未接入的调用方不显示此入口。
    playerDiagnosticsEnabled: Boolean = false,
    onPlayerDiagnosticsChange: ((Boolean) -> Unit)? = null,
    uiStyle: AppUiStyle = LocalAppUiStyle.current,
    customizeFullscreenMoreMenu: Boolean = false,
    menuConfiguration: PlayerMenuConfiguration? = null,
    topShortcutOnBar: FullscreenMoreMenuEntry? = null,
    bottomControlOverflowEntries: Set<FullscreenMoreMenuEntry> = emptySet(),
    onOpenMovedQualityMenu: (() -> Unit)? = null,
    onOpenMovedSpeedMenu: (() -> Unit)? = null,
    onBpxActions: (() -> Unit)? = null,
    // 关闭面板
    onDismiss: () -> Unit
) {
    PlayerNativeMenuTheme(uiStyle) {
    var page by remember(customizeFullscreenMoreMenu) { mutableStateOf("main") }
    // 编辑页与普通页切换时不能重建退出守卫，否则未保存修改会被静默丢弃。
    val editorExitGuard = remember { PlayerMenuEditorExitGuard() }
    var showPlayerVolumeDialog by remember(initialOpenAudioDialog) { mutableStateOf(initialOpenAudioDialog) }
    val controlCenterMotion: VideoControlCenterMotion? = null
    val useMiuixNonGlassPresentation = isMiuixNonGlassEnabled()
    val panelSpec = rememberVideoSettingsPanelVisualSpec()
    val customSectionHorizontalPadding = if (useMiuixNonGlassPresentation) {
        panelSpec.rowHorizontalPadding
    } else {
        16.dp
    }
    val customSectionVerticalPadding = if (useMiuixNonGlassPresentation) {
        panelSpec.rowVerticalPadding
    } else {
        12.dp
    }
    val customSectionIconSize = if (useMiuixNonGlassPresentation) panelSpec.iconSize else 24.dp
    val customSectionIconGap = if (useMiuixNonGlassPresentation) panelSpec.iconGap else 16.dp
    val customInlineTextGap = if (useMiuixNonGlassPresentation) AppSpacingTokens.Small else 8.dp
    val customTitleToOptionsGap = if (useMiuixNonGlassPresentation) AppSpacingTokens.Medium else 12.dp
    val nearbyHandoff = com.android.purebilibili.feature.nearby.LocalNearbyHandoff.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val codecChoices = remember(availableCodecIds) {
        resolvePiliCodecPreferenceOptions(availableCodecIds)
    }
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val actionPolicy = remember(configuration.screenWidthDp) {
        resolveVideoSettingsPanelActionPolicy(widthDp = configuration.screenWidthDp)
    }
    val scope = rememberCoroutineScope()
    val hideCenterPlayback = com.android.purebilibili.feature.video.ui.overlay.rememberHideCenterPlayback()
    val visibleActionCounts by remember(context) { FullscreenActionCountSettings.getVisibleCounts(context) }
        .collectAsStateWithLifecycle(initialValue = null)
    val visibleTopBarItems by remember(context) {
        com.android.purebilibili.core.store.FullscreenTopBarSettings.getVisibleItems(context)
    }.collectAsStateWithLifecycle(initialValue = null)
    val seekForwardSeconds by com.android.purebilibili.core.store.SettingsManager
        .getSeekForwardSeconds(context)
        .collectAsStateWithLifecycle(initialValue = 10
        )
    val seekBackwardSeconds by com.android.purebilibili.core.store.SettingsManager
        .getSeekBackwardSeconds(context)
        .collectAsStateWithLifecycle(initialValue = 10
        )
    val longPressSpeed by com.android.purebilibili.core.store.SettingsManager
        .getLongPressSpeed(context)
        .collectAsStateWithLifecycle(initialValue = 2.0f
        )
    val playbackSpeedOptions by com.android.purebilibili.core.store.SettingsManager
        .getPlaybackSpeedOptions(context)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val longPressSpeedLockEnabled by com.android.purebilibili.core.store.SettingsManager
        .getLongPressSpeedLockEnabled(context)
        .collectAsStateWithLifecycle(initialValue = false
        )
    val longPressSpeedLockFeedbackEnabled by com.android.purebilibili.core.store.SettingsManager
        .getLongPressSpeedLockFeedbackEnabled(context)
        .collectAsStateWithLifecycle(initialValue = true
        )
    val defaultPlaybackSpeed by com.android.purebilibili.core.store.SettingsManager
        .getDefaultPlaybackSpeed(context)
        .collectAsStateWithLifecycle(initialValue = 1.0f
        )
    val rememberLastPlaybackSpeed by com.android.purebilibili.core.store.SettingsManager
        .getRememberLastPlaybackSpeed(context)
        .collectAsStateWithLifecycle(initialValue = false
        )
    val progressPeakDanmakuEnabled by com.android.purebilibili.core.store.SettingsManager
        .getProgressPeakDanmakuEnabled(context)
        .collectAsStateWithLifecycle(initialValue = false
        )
    val danmakuHotBarEnabled by com.android.purebilibili.core.store.SettingsManager
        .getDanmakuHotBarEnabled(context)
        .collectAsStateWithLifecycle(initialValue = true
        )
    val downloadIcon = rememberAppDownloadIcon()
    val musicIcon = rememberAppMusicIcon()
    val flipHorizontalIcon = rememberAppFlipHorizontalIcon()
    val flipVerticalIcon = rememberAppFlipVerticalIcon()
    val qualityIcon = rememberAppQualityIcon()
    val codecIcon = rememberAppCodecIcon()
    val speedIcon = rememberAppSpeedIcon()
    val gestureTapIcon = rememberAppGestureTapIcon()
    val settingsIcon = rememberAppSettingsIcon()

    val canOpenAudioDialog = onPlayerVolumeChange != null ||
        onAudioEffectPresetChange != null ||
        onMonoAudioEnabledChange != null ||
        onBluetoothSafeGainEnabledChange != null ||
        onBluetoothDisconnectRewindEnabledChange != null ||
        onBluetoothMediaButtonBehaviorChange != null ||
        onAudioSyncOffsetMsChange != null

    if (showPlayerVolumeDialog && canOpenAudioDialog) key(audioOutputIdentity) {
        PlayerAudioBluetoothDialog(
            playerVolume = playerVolume,
            onPlayerVolumeChange = onPlayerVolumeChange,
            audioEffectPreset = audioEffectPreset,
            onAudioEffectPresetChange = onAudioEffectPresetChange,
            spatialAudioBadge = spatialAudioBadge,
            audioOutputBadge = audioOutputBadge,
            monoAudioEnabled = monoAudioEnabled,
            onMonoAudioEnabledChange = onMonoAudioEnabledChange,
            bluetoothSafeGainEnabled = bluetoothSafeGainEnabled,
            onBluetoothSafeGainEnabledChange = onBluetoothSafeGainEnabledChange,
            bluetoothDisconnectRewindEnabled = bluetoothDisconnectRewindEnabled,
            onBluetoothDisconnectRewindEnabledChange = onBluetoothDisconnectRewindEnabledChange,
            bluetoothHeadphoneHiResPolicyEnabled = bluetoothHeadphoneHiResPolicyEnabled,
            onBluetoothHeadphoneHiResPolicyEnabledChange = onBluetoothHeadphoneHiResPolicyEnabledChange,
            bluetoothMediaButtonBehavior = bluetoothMediaButtonBehavior,
            onBluetoothMediaButtonBehaviorChange = onBluetoothMediaButtonBehaviorChange,
            audioSyncOffsetMs = audioSyncOffsetMs,
            onAudioSyncOffsetMsChange = onAudioSyncOffsetMsChange,
            onDismiss = { showPlayerVolumeDialog = false },
            audioEffectUnavailableReason = playerVolumeUnavailableReason,
        )
    }
    PlayerNativeSettingsHost(
        onDismiss = onDismiss,
        allowUserDismiss = { page != "editMenu" || editorExitGuard.allowDismiss(onDismiss) },
        isFullscreen = isFullscreen,
        playerBounds = playerBounds,
    ) {
        val dispatchAfterDismiss = com.android.purebilibili.core.ui.components.LocalAppGlassPanelDismissAction.current
        fun dismissWithAction(action: () -> Unit) {
            val finish = { onDismiss(); action() }
            // 下一层弹窗必须等共用玻璃宿主释放；原生面板保留原来的执行顺序。
            if (dispatchAfterDismiss != null) dispatchAfterDismiss(finish) else finish()
        }
        val mainRows = if (page == "main" || page == "editMenu" || page == "playbackSettings") {
            buildMap<FullscreenMoreMenuEntry, @Composable () -> Unit> {
                nearbyHandoff?.takeIf { com.android.purebilibili.feature.nearby.NEARBY_HANDOFF_ENABLED }?.let { controller ->
                    put(NEARBY_HANDOFF) { PlayerSettingsRow(NEARBY_HANDOFF.title) { dismissWithAction(controller.openDevices) } }
                }
                onWatchLater?.let { action ->
                    put(WATCH_LATER) { PlayerSettingsRow(WATCH_LATER.localizedTitle()) { dismissWithAction(action) } }
                }
                onShowNotes?.let { action ->
                    put(NOTES) { PlayerSettingsRow(NOTES.localizedTitle()) { dismissWithAction(action) } }
                }
                onDownloadVideo?.let { action ->
                    put(DOWNLOAD) { PlayerSettingsRow(DOWNLOAD.localizedTitle()) { dismissWithAction(action) } }
                }
                put(SAVE_COVER) { PlayerSettingsRow(SAVE_COVER.localizedTitle()) { dismissWithAction(onSaveCover) } }
                put(SLEEP_TIMER) {
                    PlayerSettingsRow(
                        SLEEP_TIMER.localizedTitle(),
                        if (sleepWaitForCurrentVideoEnd) stringResource(R.string.w9v_sleep_wait_current_end)
                        else formatPlayerMenuTimerValue(sleepTimerMinutes, context),
                    ) { page = "sleep" }
                }
                put(AB_LOOP) {
                    PlayerSettingsRow(
                        AB_LOOP.localizedTitle(),
                        com.android.purebilibili.feature.video.playback.policy.formatAbLoopSummary(abLoopState),
                    ) { page = "abLoop" }
                }
                onEditPlayUrl?.let { action ->
                    put(PLAY_URL) { PlayerSettingsRow(PLAY_URL.localizedTitle()) { dismissWithAction(action) } }
                }
                onChapterDisplayModeChange?.let { onModeChange ->
                    put(CHAPTERS) {
                        PlayerSettingsPopupRow(
                            title = CHAPTERS.localizedTitle(),
                            current = chapterDisplayMode.label,
                            options = ChapterDisplayMode.entries.map { it.label },
                        ) { index -> onModeChange(ChapterDisplayMode.entries[index]) }
                        if (onChapterBarPositionChange != null && chapterDisplayMode != ChapterDisplayMode.HIDDEN) {
                            PlayerSettingsPopupRow(
                                title = stringResource(R.string.pb_title_chapter_bar_position),
                                current = chapterBarPosition.label,
                                options = ChapterBarPosition.entries.map { it.label },
                            ) { index -> onChapterBarPositionChange(ChapterBarPosition.entries[index]) }
                        }
                    }
                }
                put(CENTER_PLAYBACK) {
                    PlayerSettingsToggleRow(
                        title = CENTER_PLAYBACK.localizedTitle(),
                        checked = !hideCenterPlayback,
                        onCheckedChange = { visible ->
                            scope.launch {
                                com.android.purebilibili.core.store.player.PlayerSettingsStore
                                    .setHideCenterPlayback(context, !visible)
                            }
                        },
                    )
                }
                put(RELOAD) { PlayerSettingsRow(RELOAD.localizedTitle()) { dismissWithAction(onReload) } }
                put(ENHANCEMENT) {
                    PlayerSettingsRow(
                        ENHANCEMENT.localizedTitle(),
                        resolveAnime4KSettingsSubtitle(anime4kEnabled, anime4kAvailable, anime4kBypassReason),
                    ) { page = "enhancement" }
                }
                if (canOpenAudioDialog) {
                    val audioSummary = buildList {
                        if (onPlayerVolumeChange != null) {
                            add("${(playerVolume * 100).toInt()}%")
                        }
                        if (onAudioEffectPresetChange != null &&
                            audioEffectPreset != com.android.purebilibili.core.player.audio.PlayerAudioEffectPreset.OFF
                        ) {
                            add(audioEffectPreset.label)
                        }
                        if (monoAudioEnabled) {
                            add(stringResource(R.string.w9v_mono_short))
                        }
                        com.android.purebilibili.core.player.audio.formatBluetoothAvSyncBadge(audioSyncOffsetMs)?.let(::add)
                        if (!spatialAudioBadge.isNullOrBlank()) {
                            add(spatialAudioBadge)
                        }
                    }.joinToString(" · ").ifBlank { audioOutputBadge ?: stringResource(R.string.w9v_audio_settings_title) }
                    put(VOLUME) {
                        PlayerSettingsRow(VOLUME.localizedTitle(), audioSummary) { showPlayerVolumeDialog = true }
                    }
                } else if (playerVolumeUnavailableReason != null) {
                    put(VOLUME) { PlayerSettingsRow(VOLUME.localizedTitle(), playerVolumeUnavailableReason, onClick = null) }
                }
                if (cdnCount > 0 || cdnServiceLabels.isNotEmpty()) {
                    put(CDN) {
                        val service = cdnServiceLabels.getOrNull(currentCdnServiceIndex) ?: stringResource(R.string.w9v_cdn_line_fmt, currentCdnIndex + 1)
                        PlayerSettingsRow(CDN.localizedTitle(), service) { page = "cdn" }
                    }
                }
                put(TRANSFORM) {
                    val transform = buildList {
                        if (isFlippedHorizontal) add(stringResource(R.string.w9v_flip_horizontal))
                        if (isFlippedVertical) add(stringResource(R.string.w9v_flip_vertical))
                        if (kotlin.math.abs(videoScale - 1f) >= 0.01f) add("${(videoScale * 100).toInt()}%")
                    }.joinToString("、").ifEmpty { stringResource(R.string.w9v_default) }
                    PlayerSettingsRow(TRANSFORM.localizedTitle(), transform) { page = "transform" }
                }
                if (qualityLabels.isNotEmpty()) {
                    put(QUALITY) {
                        PlayerSettingsRow(QUALITY.localizedTitle(), currentQualityLabel.ifBlank { stringResource(R.string.w9v_unknown) }) {
                            if (onOpenMovedQualityMenu != null) {
                                dismissWithAction(onOpenMovedQualityMenu)
                            } else {
                                page = "quality"
                            }
                        }
                    }
                }
                if (availableAudioQualities.isNotEmpty()) {
                    put(AUDIO_QUALITY) {
                        PlayerSettingsRow(AUDIO_QUALITY.localizedTitle(), audioQualityValue ?: stringResource(R.string.w9v_unknown)) { page = "audio" }
                    }
                }
                put(CODEC) {
                    PlayerSettingsRow(CODEC.localizedTitle(), stringResource(R.string.w9v_codec_summary_fmt, piliCodecLabel(currentCodec), piliCodecLabel(playingVideoCodec))) { page = "codec" }
                }
                onPlaybackOrderChange?.let { change ->
                    put(PLAYBACK_ORDER) {
                        PlayerSettingsPopupRow(PLAYBACK_ORDER.localizedTitle(), playbackOrderLabel, playbackOrderOptions, onSelected = change)
                    }
                }
                onShowDanmakuPool?.let { action ->
                    put(DANMAKU_LIST) { PlayerSettingsRow(DANMAKU_LIST.localizedTitle()) { dismissWithAction(action) } }
                }
                put(DANMAKU_SETTINGS) { PlayerSettingsRow(DANMAKU_SETTINGS.localizedTitle()) { dismissWithAction(onDanmakuSettingsClick) } }
                onSubtitleSettings?.let { action ->
                    put(SUBTITLE_SETTINGS) { PlayerSettingsRow(SUBTITLE_SETTINGS.localizedTitle(), subtitleValue) { dismissWithAction(action) } }
                }
                onLoadSubtitle?.let { action ->
                    put(LOAD_SUBTITLES) { PlayerSettingsRow(LOAD_SUBTITLES.localizedTitle()) { dismissWithAction(action) } }
                }
                onSaveSubtitle?.let { action ->
                    put(SAVE_SUBTITLES) { PlayerSettingsRow(SAVE_SUBTITLES.localizedTitle()) { dismissWithAction(action) } }
                }
                onShowPlaybackInfo?.let { action ->
                    put(PLAYBACK_INFO) { PlayerSettingsRow(PLAYBACK_INFO.localizedTitle()) { dismissWithAction(action) } }
                }
                onPlayerDiagnosticsChange?.let { change ->
                    put(DIAGNOSTICS) {
                        PlayerSettingsToggleRow(DIAGNOSTICS.localizedTitle(), playerDiagnosticsEnabled, change)
                    }
                }
                onReport?.let { action ->
                    put(REPORT) { PlayerSettingsRow(REPORT.localizedTitle()) { dismissWithAction(action) } }
                }
                if (isFullscreen) {
                    put(TOP_BAR_ITEMS) {
                        val summary = visibleTopBarItems?.let {
                            "${it.size}/${com.android.purebilibili.core.store.FullscreenTopBarItem.entries.size}"
                        }
                        PlayerSettingsRow(TOP_BAR_ITEMS.localizedTitle(), summary) { page = "topBarItems" }
                    }
                    put(ACTION_COUNTS) { PlayerSettingsRow(ACTION_COUNTS.localizedTitle()) { page = "actionCounts" } }
                }
                put(ADVANCED) { PlayerSettingsRow(ADVANCED.localizedTitle()) { page = "advanced" } }
                if (onOpenMovedSpeedMenu != null) {
                    put(SPEED) {
                        PlayerSettingsRow(SPEED.localizedTitle(), PlaybackSpeed.formatSpeedFull(currentSpeed)) {
                            dismissWithAction(onOpenMovedSpeedMenu)
                        }
                    }
                }
            }
        } else emptyMap()
        // 同窗玻璃菜单自行避让系统栏，原生面板仍保留导航栏内边距。
        val isGlassSurface = LocalPlayerGlassSettingsSurface.current
        val hostHasHeader = LocalPlayerSettingsHostHasHeader.current
        val menuModifier = Modifier.fillMaxWidth().then(
            if (isGlassSurface) Modifier else Modifier.navigationBarsPadding()
        )
        val effectiveActionPolicy = remember(isFullscreen, isGlassSurface, configuration.screenWidthDp) {
            if (isFullscreen || isGlassSurface) {
                resolveLandscapePlayerActionPillPolicy(panelWidthDp = configuration.screenWidthDp.coerceAtMost(480))
            } else {
                actionPolicy
            }
        }
        val effectiveChipHeight = if (isFullscreen || isGlassSurface) 36.dp else panelSpec.chipHeight
        val effectiveChipCornerRadius = if (isGlassSurface) 10.dp else panelSpec.chipCornerRadius
        val effectiveChipHorizontalPadding = if (isFullscreen || isGlassSurface) 12.dp else panelSpec.chipHorizontalPadding
        val effectiveChipSpacing = if (isFullscreen || isGlassSurface) 8.dp else panelSpec.chipSpacing
        val listEndScrollbarPadding = if (isGlassSurface) 6.dp else 0.dp
        val fullscreenMainListState = rememberLazyListState()
        val playbackSettingsListState = rememberLazyListState()
        val settingsListState = rememberLazyListState()
        if (page == "editMenu") {
            PlayerMenuEditor(
                configuration = menuConfiguration,
                defaultEntries = fullscreenMoreMenuEntries,
                availableEntries = mainRows.keys + SPEED,
                onBack = { page = "main" },
                onSave = { PlayerMenuStore.FULLSCREEN.save(context, it) },
                onSaved = { page = "main" },
                exitGuard = editorExitGuard,
                modifier = menuModifier,
                topShortcutEntries = fullscreenTopShortcutEntries,
                bottomControlOptions = fullscreenBottomControlOptions,
                playbackSettingsEntries = fullscreenPlaybackSettingsEntries,
            )
            return@PlayerNativeSettingsHost
        }
        val visibleEntries = if (customizeFullscreenMoreMenu) {
            (menuConfiguration ?: PlayerMenuConfiguration())
                .visibleEntries(fullscreenMoreMenuEntries, mainRows.keys, bottomControlOverflowEntries)
                .filterNot { it == topShortcutOnBar }
        } else emptyList()
        val playbackSettingsEntries = visibleEntries.filter { it in fullscreenPlaybackSettingsEntries }
        val allowPageMotion = com.android.purebilibili.core.ui.LocalComponentMotionEnabled.current &&
            !com.android.purebilibili.core.ui.motion.rememberSystemReduceMotion()
        val showStickyHeader = page != "main" || !hostHasHeader
        Column(modifier = menuModifier) {
            if (showStickyHeader) {
                VideoSettingsPanelHeader(
                    title = resolveVideoSettingsPageTitle(page),
                    canNavigateBack = page != "main",
                    showCloseButton = !hostHasHeader,
                    onBack = {
                        page = resolveVideoSettingsParentPage(
                            page = page,
                            customizeFullscreenMoreMenu = customizeFullscreenMoreMenu,
                        )
                    },
                    onClose = onDismiss,
                )
            }
            AnimatedContent(
                targetState = page,
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                transitionSpec = {
                    if (!allowPageMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        val forward = videoSettingsPageDepth(targetState) >= videoSettingsPageDepth(initialState)
                        val slideOffset: (Int) -> Int = { width ->
                            val shift = (width * 0.14f).toInt().coerceAtLeast(1)
                            if (forward) shift else -shift
                        }
                        (slideInHorizontally(
                            animationSpec = com.android.purebilibili.core.ui.motion.continuityTween(180),
                            initialOffsetX = slideOffset,
                        ) + fadeIn(com.android.purebilibili.core.ui.motion.continuityTween(160))) togetherWith
                            (slideOutHorizontally(
                                animationSpec = com.android.purebilibili.core.ui.motion.continuityTween(150),
                                targetOffsetX = { width -> -slideOffset(width) },
                            ) + fadeOut(com.android.purebilibili.core.ui.motion.continuityTween(120)))
                    }
                },
                label = "video_settings_page_transition",
            ) { currentPage ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(end = listEndScrollbarPadding),
            state = when {
                currentPage == "main" && customizeFullscreenMoreMenu -> fullscreenMainListState
                currentPage == "playbackSettings" -> playbackSettingsListState
                else -> settingsListState
            },
            contentPadding = PaddingValues(
                top = if (isGlassSurface) 4.dp else 8.dp,
                bottom = if (isGlassSurface) 10.dp else 14.dp,
            ),
        ) {
            if (currentPage == "main") {
                if (customizeFullscreenMoreMenu) {
                    item(key = "edit_menu") {
                        PlayerSettingsRow(
                            stringResource(R.string.w9v_menu_editor_title),
                            onClick = { page = "editMenu" },
                        )
                    }
                    val firstPlaybackSetting = playbackSettingsEntries.firstOrNull()
                    visibleEntries.forEach { entry ->
                        when {
                            entry == firstPlaybackSetting -> item(key = "playback_settings") {
                                PlayerSettingsRow(stringResource(R.string.w9v_entry_playback_settings)) { page = "playbackSettings" }
                            }
                            entry !in fullscreenPlaybackSettingsEntries -> item(key = entry.id) {
                                mainRows.getValue(entry)()
                            }
                        }
                    }
                    item(key = "gesture_guide_entry") {
                        PlayerSettingsRow(stringResource(R.string.w9v_gesture_guide_title), stringResource(R.string.w9v_gesture_guide_subtitle)) { page = "gestureGuide" }
                    }
                } else {
                    item {
                        mainRows.values.forEach { row -> row() }
                        PlayerSettingsRow(stringResource(R.string.w9v_gesture_guide_title), stringResource(R.string.w9v_gesture_guide_subtitle)) { page = "gestureGuide" }
                    }
                }
                if (onBpxActions != null) {
                    item(key = "bpx_actions", contentType = "bpx_actions") {
                        PlayerSettingsRow(stringResource(R.string.bpx_actions), onClick = onBpxActions)
                    }
                }
            } else if (currentPage == "playbackSettings") {
                items(playbackSettingsEntries, key = { it.id }) { entry -> mainRows.getValue(entry)() }
                item(key = "playback_gesture_guide_entry") {
                    PlayerSettingsRow(stringResource(R.string.w9v_gesture_guide_title), stringResource(R.string.w9v_gesture_guide_subtitle)) { page = "gestureGuide" }
                }
            } else if (currentPage != "advanced") {
                item {
                    when (currentPage) {
                        "gestureGuide" -> {
                            val doubleTapLikeEnabled by remember(context) {
                                com.android.purebilibili.core.store.SettingsManager.getDoubleTapLike(context)
                            }.collectAsStateWithLifecycle(initialValue = true)
                            val longPressSlideMode by remember(context) {
                                com.android.purebilibili.core.store.SettingsManager.getLongPressSpeedSlideMode(context)
                            }.collectAsStateWithLifecycle(
                                initialValue = com.android.purebilibili.core.store.LongPressSpeedSlideMode.PRESETS,
                            )
                            AppText(
                                text = stringResource(R.string.w9v_quick_toggles),
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                style = com.android.purebilibili.core.ui.appSectionLabelTextStyle(),
                                color = AppContentColors.secondaryText(),
                            )
                            VideoSettingsSwitchRow(
                                icon = Icons.Outlined.ThumbUp,
                                title = stringResource(R.string.w9v_double_tap_like_title),
                                subtitle = stringResource(R.string.w9v_double_tap_like_sub),
                                checked = doubleTapLikeEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch {
                                        com.android.purebilibili.core.store.SettingsManager
                                            .setDoubleTapLike(context, enabled)
                                    }
                                },
                            )
                            PlayerSettingsRow(
                                title = stringResource(R.string.w9v_long_press_slide_title_fmt, longPressSlideMode.label),
                                subtitle = when (longPressSlideMode) {
                                    com.android.purebilibili.core.store.LongPressSpeedSlideMode.OFF ->
                                        stringResource(R.string.w9v_long_press_slide_fixed)
                                    com.android.purebilibili.core.store.LongPressSpeedSlideMode.PRESETS ->
                                        stringResource(R.string.w9v_long_press_slide_stepped)
                                    com.android.purebilibili.core.store.LongPressSpeedSlideMode.CONTINUOUS ->
                                        stringResource(R.string.w9v_long_press_slide_continuous)
                                },
                                onClick = {
                                    val nextMode = when (longPressSlideMode) {
                                        com.android.purebilibili.core.store.LongPressSpeedSlideMode.OFF ->
                                            com.android.purebilibili.core.store.LongPressSpeedSlideMode.PRESETS
                                        com.android.purebilibili.core.store.LongPressSpeedSlideMode.PRESETS ->
                                            com.android.purebilibili.core.store.LongPressSpeedSlideMode.CONTINUOUS
                                        com.android.purebilibili.core.store.LongPressSpeedSlideMode.CONTINUOUS ->
                                            com.android.purebilibili.core.store.LongPressSpeedSlideMode.OFF
                                    }
                                    scope.launch {
                                        com.android.purebilibili.core.store.SettingsManager
                                            .setLongPressSpeedSlideMode(context, nextMode)
                                    }
                                },
                            )
                            AppText(
                                text = stringResource(R.string.w9v_gesture_cheat_sheet),
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
                                style = com.android.purebilibili.core.ui.appSectionLabelTextStyle(),
                                color = AppContentColors.secondaryText(),
                            )
                            val gestureCheatSheet = remember(context) {
                                listOf(
                                    context.getString(R.string.w9v_gesture_swipe_lr) to context.getString(R.string.w9v_gesture_swipe_lr_desc),
                                    context.getString(R.string.w9v_gesture_swipe_left_ud) to context.getString(R.string.w9v_gesture_swipe_left_ud_desc),
                                    context.getString(R.string.w9v_gesture_swipe_right_ud) to context.getString(R.string.w9v_gesture_swipe_right_ud_desc),
                                    context.getString(R.string.w9v_gesture_long_press) to context.getString(R.string.w9v_gesture_long_press_desc),
                                    context.getString(R.string.w9v_gesture_pinch) to context.getString(R.string.w9v_gesture_pinch_desc),
                                    context.getString(R.string.w9v_gesture_swipe_bottom_up) to context.getString(R.string.w9v_gesture_swipe_bottom_up_desc),
                                )
                            }
                            gestureCheatSheet.forEach { (gestureTitle, gestureDesc) ->
                                PlayerSettingsRow(title = gestureTitle, subtitle = gestureDesc, onClick = null)
                            }
                        }
                        "topBarItems" -> {
                            com.android.purebilibili.core.store.FullscreenTopBarItemGroup.entries.forEach { group ->
                                AppText(
                                    text = group.title,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AppContentColors.secondaryText(),
                                )
                                com.android.purebilibili.core.store.FullscreenTopBarItem.entries
                                    .filter { it.group == group }
                                    .forEach { item ->
                                        PlayerSettingsToggleRow(
                                            title = item.title,
                                            modifier = Modifier.fillMaxWidth(),
                                            checked = visibleTopBarItems?.contains(item) == true,
                                            enabled = visibleTopBarItems != null,
                                            onCheckedChange = { visible ->
                                                scope.launch {
                                                    com.android.purebilibili.core.store.FullscreenTopBarSettings.setVisible(context, item, visible)
                                                }
                                            },
                                        )
                                    }
                            }
                            if (visibleTopBarItems != null &&
                                visibleTopBarItems != com.android.purebilibili.core.store.FullscreenTopBarSettings.defaultVisibleItems
                            ) {
                                PlayerSettingsRow(stringResource(R.string.w9v_reset_default)) {
                                    scope.launch {
                                        com.android.purebilibili.core.store.FullscreenTopBarSettings.resetDefaults(context)
                                    }
                                }
                            }
                        }
                        "actionCounts" -> {
                            FullscreenActionCount.entries.forEach { count ->
                                PlayerSettingsToggleRow(
                                    title = count.title,
                                    modifier = Modifier.fillMaxWidth(),
                                    checked = visibleActionCounts?.contains(count) == true,
                                    enabled = visibleActionCounts != null,
                                    onCheckedChange = { visible ->
                                        scope.launch { FullscreenActionCountSettings.setVisible(context, count, visible) }
                                    },
                                )
                            }
                        }
                        "abLoop" -> {
                            PlayerSettingsRow(
                                stringResource(R.string.w9v_ab_current_range),
                                com.android.purebilibili.feature.video.playback.policy.formatAbLoopSummary(abLoopState),
                                onClick = null,
                            )
                            PlayerSettingsRow(stringResource(R.string.w9v_ab_set_a)) { onSetAbLoopPointA() }
                            PlayerSettingsRow(stringResource(R.string.w9v_ab_set_b)) { onSetAbLoopPointB() }
                            if (abLoopState.hasAnyPoint) {
                                PlayerSettingsRow(stringResource(R.string.w9v_ab_clear)) { onClearAbLoop() }
                            }
                        }
                        "transform" -> {
                            VideoSettingsSwitchRow(flipHorizontalIcon, stringResource(R.string.w9v_flip_horizontal), null, isFlippedHorizontal) { onFlipHorizontal() }
                            VideoSettingsSwitchRow(flipVerticalIcon, stringResource(R.string.w9v_flip_vertical), null, isFlippedVertical) { onFlipVertical() }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = AppSpacingTokens.Large, vertical = AppSpacingTokens.Small),
                                verticalArrangement = Arrangement.spacedBy(AppSpacingTokens.Small),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    VideoSettingsPanelText(stringResource(R.string.w9v_video_zoom), VideoSettingsPanelTextRole.TITLE)
                                    VideoSettingsPanelText(
                                        "${(videoScale * 100).toInt()}%",
                                        VideoSettingsPanelTextRole.BODY,
                                        color = if (kotlin.math.abs(videoScale - 1f) >= 0.01f) AppContentColors.accent() else AppContentColors.secondaryText(),
                                    )
                                }
                                Slider(
                                    value = videoScale.coerceIn(0.5f, 2.0f),
                                    onValueChange = { onVideoScaleChange((it * 20f).toInt() / 20f) },
                                    valueRange = 0.5f..2.0f,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    listOf(0.75f to "75%", 1.0f to "100%", 1.15f to "115%", 1.33f to "21:9", 1.5f to "150%").forEach { (preset, label) ->
                                        val selected = kotlin.math.abs(videoScale - preset) < 0.02f
                                        AppSurface(
                                            onClick = { onVideoScaleChange(preset) },
                                            shape = AppShapes.container(ContainerLevel.Chip),
                                            color = if (selected) AppContentColors.accent().copy(alpha = 0.18f)
                                                else AppSurfaceTokens.surfaceContainerHigh().copy(alpha = 0.65f),
                                        ) {
                                            VideoSettingsPanelText(
                                                text = label,
                                                role = VideoSettingsPanelTextRole.OPTION,
                                                color = if (selected) AppContentColors.accent() else AppContentColors.primaryText(),
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            if (isFlippedHorizontal || isFlippedVertical || kotlin.math.abs(videoScale - 1f) >= 0.01f) {
                                PlayerSettingsRow(stringResource(R.string.w9v_reset_default)) {
                                    if (isFlippedHorizontal) onFlipHorizontal()
                                    if (isFlippedVertical) onFlipVertical()
                                    if (kotlin.math.abs(videoScale - 1f) >= 0.01f) onVideoScaleChange(1f)
                                }
                            }
                        }
                        "enhancement" -> {
                            VideoSettingsSwitchRow(
                                icon = qualityIcon,
                                title = stringResource(R.string.w9v_entry_enhancement),
                                subtitle = resolveAnime4KSettingsSubtitle(anime4kEnabled, anime4kAvailable, anime4kBypassReason),
                                checked = anime4kEnabled && anime4kAvailable,
                                enabled = anime4kAvailable,
                                onCheckedChange = { enabled ->
                                    if (anime4kAvailable) onAnime4kToggle(enabled)
                                },
                            )
                            if (anime4kEnabled && anime4kAvailable) {
                                Column(
                                    modifier = Modifier.padding(
                                        horizontal = AppSpacingTokens.Large,
                                        vertical = AppSpacingTokens.Small,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(AppSpacingTokens.Small),
                                ) {
                                    VideoEnhancementAlgorithmOptions(videoEnhancementAlgorithm, onVideoEnhancementAlgorithmChange)
                                    if (videoEnhancementAlgorithm == VideoEnhancementAlgorithm.ANIME4K) {
                                        Anime4KPresetOptions(anime4kPreset, onAnime4kPresetChange)
                                    } else {
                                        FsrSharpnessOptions(fsrSharpness, onFsrSharpnessChange)
                                    }
                                }
                            }
                        }
                        "sleep" -> PlayerSleepTimerSettings(
                            sleepTimerMinutes, onSleepTimerChange,
                            sleepWaitForCurrentVideoEnd, onSleepWaitForCurrentVideoEndChange,
                            sleepExitApp, onSleepExitAppChange, onDismiss,
                        )
                        "quality" -> qualityLabels.forEachIndexed { index, label ->
                            val id = qualityIds.getOrNull(index)
                            PlayerSettingsSelectionRow(
                                title = label,
                                selected = label == currentQualityLabel,
                                enabled = id != null && id in switchableQualityIds,
                            ) { if (label != currentQualityLabel) { onQualitySelected(index); onDismiss() } }
                        }
                        "audio" -> availableAudioQualities.forEach { option ->
                            PlayerSettingsSelectionRow(
                                option.label, option.preferenceId == currentAudioQuality,
                                subtitle = option.codecDescription.takeIf { it.isNotBlank() },
                            ) {
                                onAudioQualityChange(option.preferenceId)
                                onDismiss()
                            }
                        }
                        "codec" -> codecChoices.forEach { family ->
                            val selected = family == normalizeCodecFamilyKey(currentCodec)
                            PlayerSettingsSelectionRow(piliCodecLabel(family), selected) {
                                onCodecChange(family)
                                onDismiss()
                            }
                        }
                        "cdn", "cdnAdvanced" -> {
                            if (currentPage == "cdn") onCdnServiceSelected?.let { select ->
                                cdnServiceLabels.forEachIndexed { index, label ->
                                    PlayerSettingsSelectionRow(label, index == currentCdnServiceIndex) { select(index); onDismiss() }
                                }
                            }
                            if (cdnServiceLabels.isNotEmpty() && currentPage == "cdn") PlayerSettingsRow(stringResource(R.string.w9v_cdn_diagnostics)) { page = "cdnAdvanced" }
                            if (cdnServiceLabels.isEmpty() || currentPage == "cdnAdvanced") {
                            repeat(cdnCount) { index ->
                                val diagnostic = cdnLineDiagnostics.firstOrNull { it.index == index }
                                PlayerSettingsRow(diagnostic?.displayName ?: stringResource(R.string.w9v_cdn_line_fmt, index + 1), if (index == currentCdnIndex) stringResource(R.string.w9v_current) else null) {
                                    com.android.purebilibili.feature.plugin.CdnTransferRuntime.preferHost(diagnostic?.host)
                                    onSwitchCdnTo(index)
                                }
                            }
                            PlaybackCdnDiagnostics(cdnLineDiagnostics, isCdnProbing, cdnCount > 0, onProbeCdnCandidates, onSwitchCdnTo, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            } else {
                val quickActionsCount = listOfNotNull(onCast, onEnterPip, onShare).size
                if (quickActionsCount > 0) {
                    item(key = "advanced_quick_actions") {
                        if (isFullscreen || isGlassSurface) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(
                                        horizontal = customSectionHorizontalPadding,
                                        vertical = 10.dp,
                                    ),
                                horizontalArrangement = Arrangement.spacedBy(effectiveActionPolicy.rowItemSpacingDp.dp),
                            ) {
                                onCast?.let { action ->
                                    SettingsActionPill(
                                        icon = rememberSettingsSemanticIcon(SettingsIconRole.CAST_BUTTON),
                                        label = stringResource(R.string.w9v_entry_cast),
                                        onClick = { dismissWithAction(action) },
                                        policy = effectiveActionPolicy,
                                    )
                                }
                                onEnterPip?.let { action ->
                                    SettingsActionPill(
                                        icon = rememberSettingsSemanticIcon(SettingsIconRole.PORTRAIT_SWIPE_DOWN_MINIMIZE),
                                        label = enterPipLabel ?: stringResource(R.string.w9v_entry_pip),
                                        onClick = { dismissWithAction(action) },
                                        policy = effectiveActionPolicy,
                                    )
                                }
                                onShare?.let { action ->
                                    SettingsActionPill(
                                        icon = rememberSettingsSemanticIcon(SettingsIconRole.SETTINGS_SHARE),
                                        label = stringResource(R.string.w9v_share),
                                        onClick = { dismissWithAction(action) },
                                        policy = effectiveActionPolicy,
                                    )
                                }
                            }
                            SettingsDivider()
                        } else {
                            onCast?.let { action -> PlayerSettingsRow(stringResource(R.string.w9v_entry_cast)) { dismissWithAction(action) } }
                            onEnterPip?.let { action ->
                                PlayerSettingsRow(enterPipLabel ?: stringResource(R.string.w9v_entry_pip)) {
                                    dismissWithAction(action)
                                }
                            }
                            onShare?.let { action -> PlayerSettingsRow(stringResource(R.string.w9v_share)) { dismissWithAction(action) } }
                            SettingsDivider()
                        }
                    }
                }
            val groups = VideoControlCenterGroups(this, controlCenterMotion)


            // [New] 资源下载
            groups.item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = customSectionVerticalPadding)
                ) {
                    VideoSettingsSectionHeader(
                        icon = downloadIcon,
                        title = stringResource(R.string.w9v_resource_download),
                        horizontalPadding = customSectionHorizontalPadding,
                        iconSize = 20.dp,
                        iconGap = 10.dp,
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = customSectionHorizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(effectiveActionPolicy.rowItemSpacingDp.dp)
                    ) {
                        SettingsActionPill(
                            icon = rememberSettingsSemanticIcon(SettingsIconRole.FULLSCREEN_SCREENSHOT),
                            label = stringResource(R.string.w9v_video_screenshot),
                            onClick = { dismissWithAction(onCaptureScreenshot) },
                            policy = effectiveActionPolicy
                        )
                        SettingsActionPill(
                            icon = musicIcon,
                            label = stringResource(R.string.w9v_download_audio),
                            onClick = { dismissWithAction(onDownloadAudio) },
                            policy = effectiveActionPolicy
                        )
                        if (onOpenClipStudio != null) {
                            SettingsActionPill(
                                icon = rememberSettingsSemanticIcon(SettingsIconRole.PROGRESS_FINE_SCRUBBING),
                                label = stringResource(R.string.w9v_clip_segment),
                                onClick = { dismissWithAction(onOpenClipStudio) },
                                policy = effectiveActionPolicy
                            )
                        }
                        if (onOpenInAdjacentWindow != null) {
                            SettingsActionPill(
                                icon = rememberSettingsSemanticIcon(SettingsIconRole.VIDEO_COMPANION),
                                label = stringResource(R.string.w9v_side_by_side_window),
                                onClick = { dismissWithAction(onOpenInAdjacentWindow) },
                                policy = effectiveActionPolicy
                            )
                        }
                    }
                }
                SettingsDivider()
            }

            // [New] 次选编码格式选择
            groups.item {
                val secondCodecLabel = when (currentSecondCodec) {
                    "avc1" -> stringResource(R.string.w9v_codec_avc_compat)
                    "hev1" -> stringResource(R.string.w9v_codec_hevc_eff)
                    "av01" -> stringResource(R.string.w9v_codec_av1_comp)
                    else -> stringResource(R.string.w9v_unknown)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = customSectionVerticalPadding)
                ) {
                    VideoSettingsSectionHeader(
                        icon = codecIcon,
                        title = stringResource(R.string.w9v_secondary_codec),
                        badgeText = secondCodecLabel,
                        horizontalPadding = customSectionHorizontalPadding,
                        iconSize = 20.dp,
                        iconGap = 10.dp,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = customSectionHorizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(effectiveChipSpacing)
                    ) {
                        val codecs = listOf("avc1" to "AVC (H.264)", "hev1" to "HEVC (H.265)", "av01" to "AV1")
                        codecs.forEach { (codec, label) ->
                            VideoSettingsOptionChip(
                                label = label,
                                selected = currentSecondCodec == codec,
                                height = effectiveChipHeight,
                                horizontalPadding = effectiveChipHorizontalPadding,
                                cornerRadius = effectiveChipCornerRadius,
                                onClick = { onSecondCodecChange(codec) },
                            )
                        }
                    }
                }
                SettingsDivider()
            }

             // [New] 音频语言选择 (AI Translation)
            if (aiAudioInfo?.items?.isNotEmpty() == true) {
                groups.item {
                    val currentLangItem = aiAudioInfo.items.find { it.langCode == currentAudioLang }
                    val langLabel = currentLangItem?.langDoc ?: stringResource(R.string.w9v_original_audio)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = customSectionVerticalPadding)
                    ) {
                        VideoSettingsSectionHeader(
                            icon = null,
                            title = stringResource(R.string.w9v_ai_native_translation),
                            badgeText = langLabel,
                            horizontalPadding = customSectionHorizontalPadding,
                            iconSize = 20.dp,
                            iconGap = 10.dp,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = customSectionHorizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(effectiveChipSpacing)
                        ) {
                            aiAudioInfo.items.forEach { item ->
                                VideoSettingsOptionChip(
                                    label = item.langDoc,
                                    selected = currentAudioLang == item.langCode,
                                    height = effectiveChipHeight,
                                    horizontalPadding = effectiveChipHorizontalPadding,
                                    cornerRadius = effectiveChipCornerRadius,
                                    onClick = { onAudioLangChange(item.langCode) },
                                )
                            }
                        }
                    }
                    SettingsDivider()
                }
            }

            //  播放倍速 - 内联选择
            groups.item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = customSectionVerticalPadding)
                ) {
                    VideoSettingsSectionHeader(
                        icon = speedIcon,
                        title = stringResource(R.string.w9v_entry_speed),
                        badgeText = PlaybackSpeed.formatSpeedFull(currentSpeed),
                        horizontalPadding = customSectionHorizontalPadding,
                        iconSize = 20.dp,
                        iconGap = 10.dp,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    SpeedOptions(
                        currentSpeed = currentSpeed,
                        options = playbackSpeedOptions,
                        onSelect = onSpeedChange,
                        compact = isFullscreen || isGlassSurface,
                        horizontalContentPadding = customSectionHorizontalPadding,
                    )
                    Spacer(modifier = Modifier.height(AppSpacingTokens.Small))
                    VideoSettingsPanelText(
                        text = stringResource(R.string.w9v_speed_list_hint),
                        role = VideoSettingsPanelTextRole.BODY,
                        color = videoSettingsSecondaryTextColor(),
                        modifier = Modifier.padding(horizontal = customSectionHorizontalPadding),
                    )
                }
                SettingsDivider()
            }

            groups.item {
                val defaultSpeedChoices = remember(playbackSpeedOptions, defaultPlaybackSpeed) {
                    if (defaultPlaybackSpeed in playbackSpeedOptions) playbackSpeedOptions
                    else (playbackSpeedOptions + defaultPlaybackSpeed).sorted()
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    VideoSettingsSwitchRow(
                        icon = settingsIcon,
                        title = stringResource(R.string.w9v_remember_last_speed),
                        subtitle = if (rememberLastPlaybackSpeed) {
                            stringResource(R.string.w9v_remember_last_speed_on_sub)
                        } else {
                            stringResource(R.string.w9v_default_speed_fmt, formatPlaybackSpeed(defaultPlaybackSpeed))
                        },
                        checked = rememberLastPlaybackSpeed,
                        onCheckedChange = { checked ->
                            scope.launch {
                                com.android.purebilibili.core.store.SettingsManager
                                    .setRememberLastPlaybackSpeed(context, checked)
                            }
                        }
                    )

                    if (isFullscreen || isGlassSurface) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = customSectionVerticalPadding),
                        ) {
                            VideoSettingsSectionHeader(
                                icon = null,
                                title = stringResource(R.string.w9v_default_speed_title),
                                badgeText = formatPlaybackSpeed(defaultPlaybackSpeed),
                                horizontalPadding = customSectionHorizontalPadding,
                                iconSize = 20.dp,
                                iconGap = 10.dp,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            SpeedOptions(
                                currentSpeed = defaultPlaybackSpeed,
                                options = defaultSpeedChoices,
                                onSelect = { speed ->
                                    scope.launch {
                                        com.android.purebilibili.core.store.SettingsManager
                                            .setDefaultPlaybackSpeed(context, speed)
                                    }
                                },
                                compact = true,
                                horizontalContentPadding = customSectionHorizontalPadding,
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.height(AppSpacingTokens.Medium))
                        PlaybackSpeedPreferenceControl(
                            currentSpeed = defaultPlaybackSpeed,
                            options = defaultSpeedChoices,
                            onSpeedChange = { speed ->
                                scope.launch {
                                    com.android.purebilibili.core.store.SettingsManager
                                        .setDefaultPlaybackSpeed(context, speed)
                                }
                            },
                            title = stringResource(R.string.w9v_default_speed_title),
                            subtitle = null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        )
                    }
                }
                SettingsDivider()
            }

            //  [新增] 双击跳转秒数设置 (带开关)
            groups.item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val doubleTapSeekEnabled by com.android.purebilibili.core.store.SettingsManager
                        .getDoubleTapSeekEnabled(context)
                        .collectAsStateWithLifecycle(initialValue = false)

                    VideoSettingsSwitchRow(
                        icon = speedIcon,
                        title = stringResource(R.string.w9v_double_tap_seek_title),
                        subtitle = if (doubleTapSeekEnabled) {
                            stringResource(R.string.w9v_double_tap_seek_fmt, seekForwardSeconds, seekBackwardSeconds)
                        } else {
                            stringResource(R.string.w9v_already_off)
                        },
                        checked = doubleTapSeekEnabled,
                        onCheckedChange = { checked ->
                            scope.launch {
                                com.android.purebilibili.core.store.SettingsManager
                                    .setDoubleTapSeekEnabled(context, checked)
                            }
                        }
                    )

                    // 仅当开启时显示秒数选项
                    AnimatedVisibility(
                        visible = doubleTapSeekEnabled,
                        enter = folmeExpandEnterTransition(useMiuixNonGlassPresentation),
                        exit = folmeExpandExitTransition(useMiuixNonGlassPresentation)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = customSectionVerticalPadding),
                        ) {
                            // 快进秒数选择
                            VideoSettingsPanelText(
                                text = stringResource(R.string.w9v_seek_forward_sec_label),
                                role = VideoSettingsPanelTextRole.BODY,
                                color = videoSettingsSecondaryTextColor(),
                                modifier = Modifier.padding(
                                    start = customSectionHorizontalPadding,
                                    end = customSectionHorizontalPadding,
                                    bottom = AppSpacingTokens.Small,
                                )
                            )
                            SeekSecondsOptions(
                                currentSeconds = seekForwardSeconds,
                                horizontalContentPadding = customSectionHorizontalPadding,
                                onSelect = { seconds ->
                                    scope.launch {
                                        com.android.purebilibili.core.store.SettingsManager.setSeekForwardSeconds(context, seconds)
                                    }
                                }
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            // 后退秒数选择
                            VideoSettingsPanelText(
                                text = stringResource(R.string.w9v_seek_backward_sec_label),
                                role = VideoSettingsPanelTextRole.BODY,
                                color = videoSettingsSecondaryTextColor(),
                                modifier = Modifier.padding(
                                    start = customSectionHorizontalPadding,
                                    end = customSectionHorizontalPadding,
                                    bottom = AppSpacingTokens.Small,
                                )
                            )
                            SeekSecondsOptions(
                                currentSeconds = seekBackwardSeconds,
                                horizontalContentPadding = customSectionHorizontalPadding,
                                onSelect = { seconds ->
                                    scope.launch {
                                        com.android.purebilibili.core.store.SettingsManager.setSeekBackwardSeconds(context, seconds)
                                    }
                                }
                            )
                        }
                    }
                }
                SettingsDivider()
            }

            //  [新增] 长按倍速设置
            groups.item {
                if (isFullscreen || isGlassSurface) {
                    val longPressPresets = remember(longPressSpeed) {
                        val base = listOf(1.5f, 2.0f, 3.0f, 4.0f, 6.0f, 8.0f)
                        if (base.any { kotlin.math.abs(it - longPressSpeed) < 0.01f }) base
                        else (base + longPressSpeed).sorted()
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = customSectionVerticalPadding),
                    ) {
                        VideoSettingsSectionHeader(
                            icon = gestureTapIcon,
                            title = stringResource(R.string.w9v_long_press_speed_section),
                            badgeText = formatPlaybackSpeed(longPressSpeed),
                            horizontalPadding = customSectionHorizontalPadding,
                            iconSize = 20.dp,
                            iconGap = 10.dp,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = customSectionHorizontalPadding),
                            horizontalArrangement = Arrangement.spacedBy(effectiveChipSpacing),
                        ) {
                            longPressPresets.forEach { preset ->
                                VideoSettingsOptionChip(
                                    label = formatPlaybackSpeed(preset),
                                    selected = kotlin.math.abs(longPressSpeed - preset) < 0.01f,
                                    height = effectiveChipHeight,
                                    horizontalPadding = effectiveChipHorizontalPadding,
                                    cornerRadius = effectiveChipCornerRadius,
                                    onClick = {
                                        scope.launch {
                                            com.android.purebilibili.core.store.SettingsManager
                                                .setLongPressSpeed(context, preset)
                                        }
                                    },
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = customSectionHorizontalPadding,
                                vertical = if (useMiuixNonGlassPresentation) {
                                    AppSpacingTokens.Medium
                                } else {
                                    8.dp
                                },
                            )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(
                                imageVector = gestureTapIcon,
                                contentDescription = null,
                                tint = videoSettingsIconTint(),
                                modifier = Modifier.size(customSectionIconSize)
                            )
                            Spacer(modifier = Modifier.width(customSectionIconGap))
                            Column(modifier = Modifier.weight(1f)) {
                                VideoSettingsPanelText(
                                    text = stringResource(R.string.w9v_long_press_speed_section),
                                    role = VideoSettingsPanelTextRole.TITLE,
                                    legacyFontWeight = FontWeight.Medium,
                                    color = videoSettingsPrimaryTextColor()
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(customTitleToOptionsGap))
                        LongPressSpeedPreferenceControl(
                            currentSpeed = longPressSpeed,
                            onSpeedChange = { speed ->
                                scope.launch {
                                    com.android.purebilibili.core.store.SettingsManager.setLongPressSpeed(context, speed)
                                }
                            },
                            title = null,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                SettingsDivider()
            }

            groups.item {
                VideoSettingsSwitchRow(
                    icon = gestureTapIcon,
                    title = stringResource(R.string.w9v_long_press_speed_lock_title),
                    subtitle = stringResource(R.string.w9v_long_press_speed_lock_sub),
                    checked = longPressSpeedLockEnabled,
                    onCheckedChange = { checked ->
                        scope.launch {
                            com.android.purebilibili.core.store.SettingsManager
                                .setLongPressSpeedLockEnabled(context, checked)
                            if (checked) {
                                com.android.purebilibili.core.store.SettingsManager
                                    .setLongPressSpeedLockHintShown(context, true)
                            }
                        }
                    }
                )
                SettingsDivider()
            }

            groups.item {
                VideoSettingsSwitchRow(
                    icon = gestureTapIcon,
                    title = stringResource(R.string.w9v_speed_lock_toast_title),
                    subtitle = stringResource(R.string.w9v_speed_lock_toast_sub),
                    checked = longPressSpeedLockFeedbackEnabled,
                    onCheckedChange = { checked ->
                        scope.launch {
                            com.android.purebilibili.core.store.SettingsManager
                                .setLongPressSpeedLockFeedbackEnabled(context, checked)
                        }
                    }
                )
                SettingsDivider()
            }

            groups.item {
                PlayerTwoFingerSpeedRows(context, scope, flipVerticalIcon, flipHorizontalIcon)
                SettingsDivider()
            }

            groups.item {
                VideoSettingsSwitchRow(
                    icon = rememberSettingsSemanticIcon(SettingsIconRole.PROGRESS_PEAK_DANMAKU),
                    title = stringResource(R.string.w9v_heatmap_trend_title),
                    subtitle = stringResource(if (progressPeakDanmakuEnabled) R.string.w9v_heatmap_trend_on else R.string.w9v_heatmap_trend_off),
                    checked = progressPeakDanmakuEnabled,
                    onCheckedChange = { checked ->
                        scope.launch {
                            com.android.purebilibili.core.store.SettingsManager
                                .setProgressPeakDanmakuEnabled(context, checked)
                        }
                    }
                )
                SettingsDivider()
            }

            groups.item {
                VideoSettingsSwitchRow(
                    icon = rememberSettingsSemanticIcon(SettingsIconRole.PROGRESS_PEAK_DANMAKU),
                    title = stringResource(R.string.w9v_hot_danmaku_title),
                    subtitle = stringResource(if (danmakuHotBarEnabled) R.string.w9v_hot_danmaku_on else R.string.w9v_hot_danmaku_off),
                    checked = danmakuHotBarEnabled,
                    onCheckedChange = { checked ->
                        scope.launch {
                            com.android.purebilibili.core.store.SettingsManager
                                .setDanmakuHotBarEnabled(context, checked)
                        }
                    }
                )
            }
            }
        }
            }
        }
    }
    }
}

/**
 * 设置项组件
 */
@Composable
private fun VideoSettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    AppSwitchPreference(
        icon = icon,
        title = title,
        subtitle = subtitle,
        checked = checked,
        enabled = enabled,
        onCheckedChange = onCheckedChange,
        iconTint = if (LocalPlayerGlassSettingsSurface.current) videoSettingsIconTint()
        else AppSurfaceTokens.onSurfaceVariantActions(),
    )
}


@Composable
private fun SettingsDivider() {
    val spec = rememberVideoSettingsPanelVisualSpec()
    AppHorizontalDivider(
        modifier = Modifier.padding(horizontal = spec.dividerHorizontalPadding),
        thickness = 0.5.dp,
        color = if (LocalPlayerGlassSettingsSurface.current) Color.White.copy(alpha = 0.14f)
        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = spec.dividerAlpha)
    )
}

/**
 * 播放倍速选项
 */
@Composable
private fun SpeedOptions(
    currentSpeed: Float,
    options: List<Float>,
    onSelect: (Float) -> Unit,
    compact: Boolean = false,
    horizontalContentPadding: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val spec = rememberVideoSettingsPanelVisualSpec()
    val isGlass = LocalPlayerGlassSettingsSurface.current
    val displayOptions = remember(options, currentSpeed) {
        if (currentSpeed in options) options else (options + currentSpeed).sorted()
    }
    val chipHeight = if (compact) 36.dp else 44.dp
    val chipCorner = if (isGlass) 10.dp else spec.chipCornerRadius
    val chipSpacing = if (compact) 8.dp else spec.chipSpacing
    val chipPad = if (compact) 12.dp else spec.chipHorizontalPadding

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = horizontalContentPadding),
        horizontalArrangement = Arrangement.spacedBy(chipSpacing)
    ) {
        displayOptions.forEach { speed ->
            VideoSettingsOptionChip(
                label = PlaybackSpeed.formatSpeedFull(speed),
                selected = currentSpeed == speed,
                height = chipHeight,
                horizontalPadding = chipPad,
                cornerRadius = chipCorner,
                onClick = { onSelect(speed) },
            )
        }
    }
}

@Composable
private fun SettingsActionPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    policy: VideoSettingsPanelActionPolicy
) {
    val isGlass = LocalPlayerGlassSettingsSurface.current
    val usesTonalContainerTreatment = rememberAppPlayerChromeProfile()
        .effects
        .usesTonalContainerTreatment
    val containerColor = when {
        isGlass -> Color.White.copy(alpha = 0.15f)
        usesTonalContainerTreatment -> AppSurfaceTokens.secondaryContainer()
        else -> MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isGlass) Color.White.copy(alpha = 0.95f) else MaterialTheme.colorScheme.onSecondaryContainer
    val shape = if (isGlass) RoundedCornerShape(10.dp) else RoundedCornerShape(policy.pillHeightDp.dp)
    AppSurface(
        onClick = onClick,
        shape = shape,
        color = containerColor,
        border = if (isGlass) BorderStroke(0.75.dp, Color.White.copy(alpha = 0.18f)) else null,
        modifier = Modifier
            .height(policy.pillHeightDp.dp)
            .then(
                if (policy.pillMinWidthDp > 0) Modifier.defaultMinSize(minWidth = policy.pillMinWidthDp.dp)
                else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = policy.pillHorizontalPaddingDp.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(policy.pillIconSizeDp.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            VideoSettingsPanelText(
                text = label,
                color = contentColor,
                role = VideoSettingsPanelTextRole.OPTION,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 双击跳转秒数选项
 */
@Composable
private fun SeekSecondsOptions(
    currentSeconds: Int,
    onSelect: (Int) -> Unit,
    horizontalContentPadding: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val spec = rememberVideoSettingsPanelVisualSpec()
    val isGlass = LocalPlayerGlassSettingsSurface.current
    val options = listOf(5, 10, 15, 20, 30)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = horizontalContentPadding),
        horizontalArrangement = Arrangement.spacedBy(if (isGlass) 8.dp else spec.chipSpacing)
    ) {
        options.forEach { seconds ->
            VideoSettingsOptionChip(
                label = "${seconds}s",
                selected = currentSeconds == seconds,
                height = if (isGlass) 36.dp else spec.chipHeight,
                horizontalPadding = if (isGlass) 12.dp else spec.chipHorizontalPadding,
                cornerRadius = if (isGlass) 10.dp else spec.chipCornerRadius,
                onClick = { onSelect(seconds) },
            )
        }
    }
}

@Composable
private fun PlayerTwoFingerSpeedRows(
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    flipVerticalIcon: ImageVector,
    flipHorizontalIcon: ImageVector,
) {
    val twoFingerVerticalSpeedEnabled by com.android.purebilibili.core.store.SettingsManager
        .getTwoFingerVerticalSpeedEnabled(context)
        .collectAsStateWithLifecycle(initialValue = false)
    val twoFingerHorizontalSpeedEnabled by com.android.purebilibili.core.store.SettingsManager
        .getTwoFingerHorizontalSpeedEnabled(context)
        .collectAsStateWithLifecycle(initialValue = false)
    Column(modifier = Modifier.fillMaxWidth()) {
        VideoSettingsSwitchRow(
            icon = flipVerticalIcon,
            title = stringResource(R.string.w9v_two_finger_v_speed_title),
            subtitle = stringResource(R.string.w9v_two_finger_v_speed_sub),
            checked = twoFingerVerticalSpeedEnabled,
            onCheckedChange = { checked ->
                scope.launch {
                    com.android.purebilibili.core.store.SettingsManager
                        .setTwoFingerVerticalSpeedEnabled(context, checked)
                }
            }
        )

        VideoSettingsSwitchRow(
            icon = flipHorizontalIcon,
            title = stringResource(R.string.w9v_two_finger_h_speed_title),
            subtitle = stringResource(R.string.w9v_two_finger_h_speed_sub),
            checked = twoFingerHorizontalSpeedEnabled,
            onCheckedChange = { checked ->
                scope.launch {
                    com.android.purebilibili.core.store.SettingsManager
                        .setTwoFingerHorizontalSpeedEnabled(context, checked)
                }
            }
        )
    }
}
