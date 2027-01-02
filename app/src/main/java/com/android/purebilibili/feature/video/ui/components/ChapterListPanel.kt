package com.android.purebilibili.feature.video.ui.components

import com.android.purebilibili.app.StatusBarScrollableContent

import com.android.purebilibili.core.util.rememberHapticFeedback
import com.android.purebilibili.core.util.HapticType

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import com.android.purebilibili.core.ui.components.AppLazyColumn as LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.purebilibili.core.store.ChapterBarPosition
import com.android.purebilibili.core.ui.AdaptiveLoadingIndicator
import com.android.purebilibili.core.ui.AppContentColors
import com.android.purebilibili.core.ui.components.AppButton
import com.android.purebilibili.core.ui.components.AppIcon
import com.android.purebilibili.core.ui.components.AppOutlinedButton
import com.android.purebilibili.core.ui.components.AppSwitch as Switch
import com.android.purebilibili.core.ui.components.AppText as Text
import com.android.purebilibili.core.ui.components.AppTextButton
import com.android.purebilibili.core.ui.components.appScrollBoundaryHaptics
import com.android.purebilibili.feature.video.companion.AiChapterUiState
import com.android.purebilibili.feature.video.companion.LocalVideoAiAssistantBridge
import com.android.purebilibili.feature.video.companion.hasAiGeneratedChapters
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.android.purebilibili.core.util.FormatUtils
import com.android.purebilibili.data.model.response.ViewPoint
import androidx.compose.ui.res.stringResource
import com.android.purebilibili.R

@Composable
fun ChapterListPanel(
    viewPoints: List<ViewPoint>, currentPositionMs: Long,
    onSeek: (Long) -> Unit, onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    placement: PlayerListPopupPlacement = PlayerListPopupPlacement.START,
    anchorBounds: IntRect? = null,
    isFullscreen: Boolean = false, playerBounds: IntRect? = null,
    showViewPoints: Boolean = true, onShowViewPointsChange: ((Boolean) -> Unit)? = null,
    chapterBarPosition: ChapterBarPosition = ChapterBarPosition.BOTTOM,
    onChapterBarPositionChange: ((ChapterBarPosition) -> Unit)? = null,
    useGlassSurface: Boolean = false,
    currentBvid: String = "",
    currentCid: Long = 0L,
) {
    val selectionHaptic = rememberHapticFeedback(com.android.purebilibili.core.ui.AppHapticScene.PLAYER_SEEK)
    val aiBridge = LocalVideoAiAssistantBridge.current
    val rawAiChapterState = aiBridge?.aiChapterState?.collectAsStateWithLifecycle()?.value ?: AiChapterUiState()
    val aiChapterState = remember(rawAiChapterState, currentBvid, currentCid) {
        val bvidMismatch = currentBvid.isNotBlank() && rawAiChapterState.bvid.isNotBlank() &&
            rawAiChapterState.bvid != currentBvid
        val cidMismatch = currentCid > 0L && rawAiChapterState.cid > 0L &&
            rawAiChapterState.cid != currentCid
        if (bvidMismatch || cidMismatch) AiChapterUiState(bvid = currentBvid, cid = currentCid)
        else rawAiChapterState
    }
    val hasAiChapters = remember(viewPoints) { hasAiGeneratedChapters(viewPoints) }
    val currentIndex = viewPoints.indexOfLast { currentPositionMs >= it.fromMs && currentPositionMs < it.to.toLong() * 1000L }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = currentIndex.coerceAtLeast(0))
    PlayerDetailPanel(
        stringResource(R.string.w9v_chapters_title), isFullscreen, playerBounds, onDismiss,
        draggable = true, useGlassSurface = useGlassSurface,
    ) { requestDismiss ->
        Row(
            modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.w9v_chapters_title), style = MaterialTheme.typography.titleMedium)
                if (hasAiChapters) {
                    Text(
                        text = stringResource(R.string.w9v_chapters_ai_badge),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = AppContentColors.accent(),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(AppContentColors.accent().copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            if (viewPoints.isNotEmpty() && onChapterBarPositionChange != null && showViewPoints) {
                val nextPosition = if (chapterBarPosition == ChapterBarPosition.TOP) {
                    ChapterBarPosition.BOTTOM
                } else {
                    ChapterBarPosition.TOP
                }
                AppTextButton(
                    onClick = {
                        selectionHaptic(HapticType.LIGHT)
                        onChapterBarPositionChange(nextPosition)
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (chapterBarPosition == ChapterBarPosition.TOP) {
                                R.string.pb_enum_chapter_pos_top_label
                            } else {
                                R.string.pb_enum_chapter_pos_bottom_label
                            }
                        ),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            if (viewPoints.isNotEmpty() && onShowViewPointsChange != null) {
                Switch(checked = showViewPoints, onCheckedChange = onShowViewPointsChange)
            }
            PanelAction(Icons.Default.Close, stringResource(R.string.w9v_close), requestDismiss)
        }

        if (viewPoints.isEmpty()) {
            AiEmptyChapterContent(
                aiChapterState = aiChapterState,
                aiEnabled = aiBridge?.enabled == true,
                onGenerate = { aiBridge?.generateAiChapters(false) },
                onCancel = { aiBridge?.cancelAiChapters() },
                onOpenAssistant = {
                    requestDismiss()
                    aiBridge?.openAssistantForChapters()
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        } else {
            if (hasAiChapters && aiBridge != null && aiBridge.enabled) {
                AiGeneratedChapterBanner(
                    sourceLabel = aiChapterState.sourceLabel,
                    isGenerating = aiChapterState.isGenerating,
                    errorMessage = aiChapterState.errorMessage,
                    onRegenerate = { aiBridge.generateAiChapters(true) },
                    onClear = { aiBridge.clearAiChapters() },
                )
            }
            StatusBarScrollableContent(state, overlay = true)
            LazyColumn(
                state = state,
                modifier = Modifier.weight(1f).fillMaxWidth().appScrollBoundaryHaptics(state),
                contentPadding = PaddingValues(top = 7.dp, bottom = 100.dp),
            ) {
                val chapterKeys = com.android.purebilibili.feature.list.resolveCommonListRenderKeys(
                    viewPoints.map { "${it.from}:${it.to}:${it.type}" },
                )
                itemsIndexed(
                    viewPoints,
                    key = { index, _ -> chapterKeys[index] },
                    contentType = { _, _ -> "chapter" },
                ) { index, point ->
                    val range = remember(point.from, point.to) {
                        "${FormatUtils.formatDuration(point.from)} - ${FormatUtils.formatDuration(point.to)}"
                    }
                    PlayerPanelMediaRow(
                        point.content, point.imgUrl, 0, index == currentIndex, range,
                        expandTitle = true,
                    ) {
                        if (index != currentIndex) selectionHaptic(HapticType.LIGHT)
                        onSeek(point.fromMs)
                        requestDismiss()
                    }
                }
            }
        }
    }
}

@Composable
private fun AiGeneratedChapterBanner(
    sourceLabel: String,
    isGenerating: Boolean,
    errorMessage: String?,
    onRegenerate: () -> Unit,
    onClear: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (isGenerating) {
                    stringResource(R.string.w9v_chapters_ai_generating)
                } else {
                    sourceLabel.ifBlank { stringResource(R.string.w9v_chapters_ai_badge) }
                },
                style = MaterialTheme.typography.bodySmall,
                color = AppContentColors.secondaryText(),
                modifier = Modifier.weight(1f),
            )
            AppTextButton(
                enabled = !isGenerating,
                onClick = onRegenerate,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(stringResource(R.string.w9v_chapters_ai_regenerate), style = MaterialTheme.typography.labelMedium)
            }
            AppTextButton(
                enabled = !isGenerating,
                onClick = onClear,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text(stringResource(R.string.w9v_chapters_ai_clear), style = MaterialTheme.typography.labelMedium)
            }
        }
        errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = AppContentColors.error(),
            )
        }
    }
}

@Composable
private fun AiEmptyChapterContent(
    aiChapterState: AiChapterUiState,
    aiEnabled: Boolean,
    onGenerate: () -> Unit,
    onCancel: () -> Unit,
    onOpenAssistant: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        if (aiChapterState.isGenerating) {
            AdaptiveLoadingIndicator(size = 28.dp)
            Text(
                text = aiChapterState.statusMessage?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.w9v_chapters_ai_generating),
                style = MaterialTheme.typography.bodyMedium,
                color = AppContentColors.primaryText(),
                textAlign = TextAlign.Center,
            )
            AppOutlinedButton(
                onClick = onCancel,
                modifier = Modifier.heightIn(min = 44.dp),
            ) {
                Text(stringResource(android.R.string.cancel))
            }
        } else {
            AppIcon(
                imageVector = Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = AppContentColors.accent(),
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = stringResource(R.string.w9v_chapters_empty_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = AppContentColors.primaryText(),
                textAlign = TextAlign.Center,
            )
            val detailText = aiChapterState.errorMessage?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.w9v_chapters_empty_hint)
            Text(
                text = detailText,
                style = MaterialTheme.typography.bodySmall,
                color = if (!aiChapterState.errorMessage.isNullOrBlank()) {
                    AppContentColors.error()
                } else {
                    AppContentColors.secondaryText()
                },
                textAlign = TextAlign.Center,
            )
            if (aiEnabled) {
                Spacer(modifier = Modifier.height(4.dp))
                AppButton(
                    onClick = onGenerate,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    AppIcon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.w9v_chapters_ai_generate))
                }
                AppOutlinedButton(
                    onClick = onOpenAssistant,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                ) {
                    Text(stringResource(R.string.w9v_chapters_open_ai_assistant))
                }
            }
        }
    }
}
