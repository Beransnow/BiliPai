package com.android.purebilibili.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.android.purebilibili.R
import com.android.purebilibili.core.store.ArcLyricsCurveDirection
import com.android.purebilibili.core.store.ArcLyricsTiltIntensity
import com.android.purebilibili.core.store.SettingsManager
import com.android.purebilibili.core.ui.AppContentColors
import com.android.purebilibili.core.ui.LocalComponentMotionEnabled
import com.android.purebilibili.core.ui.components.AppIcon
import com.android.purebilibili.core.ui.components.AppPreference
import com.android.purebilibili.core.ui.motion.continuityTween
import com.android.purebilibili.core.ui.motion.rememberSystemReduceMotion
import kotlin.math.round

private val COMMENT_VISUAL_TWEAK_SETTING_IDS = setOf(
    "playback.comment_avatar_push_enabled",
    "playback.sub_reply_preview_likes_enabled",
    "playback.comment_member_decorations_enabled",
    "playback.image_preview3d_page_enabled",
)

private val SPEED_HINT_APPEARANCE_SETTING_IDS = setOf(
    "playback.long_press_speed_hint_scale",
    "playback.long_press_speed_hint_alpha",
)

internal fun shouldAutoExpandCommentVisualTweaks(settingId: String?): Boolean =
    settingId != null && settingId in COMMENT_VISUAL_TWEAK_SETTING_IDS

internal fun shouldAutoExpandSpeedHintAppearance(settingId: String?): Boolean =
    settingId != null && settingId in SPEED_HINT_APPEARANCE_SETTING_IDS

internal fun resolveContinuousPreviewSpeed(phaseFraction: Float): Float {
    val clamped = phaseFraction.coerceIn(0f, 1f)
    val raw = 0.5f + clamped * 4.5f
    return (round(raw * 10f) / 10f).coerceIn(0.5f, 5.0f)
}

internal fun resolveArcLyricsPreviewRotationY(
    style: SettingsManager.MusicLyricsUiStyle,
    tiltIntensity: ArcLyricsTiltIntensity,
    curveDirection: ArcLyricsCurveDirection,
): Float {
    if (style != SettingsManager.MusicLyricsUiStyle.ARC) return 0f
    val magnitude = when (tiltIntensity) {
        ArcLyricsTiltIntensity.SOFT -> 8f
        ArcLyricsTiltIntensity.STANDARD -> 14f
        ArcLyricsTiltIntensity.VIVID -> 22f
    }
    return when (curveDirection) {
        ArcLyricsCurveDirection.LEFT -> magnitude
        ArcLyricsCurveDirection.RIGHT -> -magnitude
    }
}

@Composable
internal fun PlaybackAnimatedSection(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val animate = LocalComponentMotionEnabled.current && !rememberSystemReduceMotion()
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (animate) {
            expandVertically(animationSpec = continuityTween(180)) +
                fadeIn(animationSpec = continuityTween(160))
        } else {
            EnterTransition.None
        },
        exit = if (animate) {
            shrinkVertically(animationSpec = continuityTween(150)) +
                fadeOut(animationSpec = continuityTween(120))
        } else {
            ExitTransition.None
        },
    ) {
        content()
    }
}

@Composable
internal fun PlaybackExpandablePreferenceRow(
    icon: ImageVector? = null,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    iconTint: Color = AppContentColors.secondaryText(),
) {
    val animate = LocalComponentMotionEnabled.current && !rememberSystemReduceMotion()
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (animate) continuityTween(180) else androidx.compose.animation.core.snap(),
        label = "expand_chevron_rotation",
    )
    AppPreference(
        icon = icon,
        title = title,
        subtitle = subtitle,
        showChevron = false,
        onClick = onToggle,
        iconTint = iconTint,
        trailingContent = {
            AppIcon(
                imageVector = rememberSettingsVector(
                    R.drawable.ph_caret_down_24,
                    R.drawable.ms_keyboard_arrow_down_24,
                ),
                contentDescription = null,
                tint = AppContentColors.secondaryText().copy(alpha = 0.72f),
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = rotation },
            )
        },
    )
}
