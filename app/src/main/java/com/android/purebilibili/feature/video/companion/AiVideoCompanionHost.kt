package com.android.purebilibili.feature.video.companion

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.purebilibili.core.plugin.BuiltinPluginIds
import com.android.purebilibili.core.plugin.PluginManager
import com.android.purebilibili.data.model.response.ViewPoint
import com.android.purebilibili.feature.video.note.VideoNoteBlock
import com.android.purebilibili.feature.video.note.VideoNoteUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map

@Immutable
internal data class AiChapterUiState(
    val bvid: String = "",
    val cid: Long = 0L,
    val isGenerating: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val sourceLabel: String = "",
    val hasAiGeneratedChapters: Boolean = false,
)

@Stable
internal class VideoAiAssistantBridge(
    val enabled: Boolean,
    val isOpen: Boolean,
    val openAssistant: () -> Unit,
    val openAssistantForChapters: () -> Unit,
    val triggerModifier: Modifier,
    val aiChapterState: StateFlow<AiChapterUiState>,
    val generateAiChapters: (forceRegenerate: Boolean) -> Unit,
    val cancelAiChapters: () -> Unit,
    val clearAiChapters: () -> Unit,
)

internal val LocalVideoAiAssistantBridge = compositionLocalOf<VideoAiAssistantBridge?> { null }

@Stable
internal class VideoCompanionHostHandle(
    val enabled: Boolean,
    val triggerModifier: Modifier,
    val openCompanion: () -> Unit,
    val openCompanionForChapters: () -> Unit,
    internal val controller: VideoFreeAiChatController,
    internal val focusRequester: FocusRequester,
)

@Composable
internal fun rememberVideoCompanionHostHandle(
    bvid: String,
    cid: Long,
    videoNoteState: VideoNoteUiState,
    captureSnapshot: () -> VideoCompanionPlaybackSnapshot?,
    hasActivePlayer: () -> Boolean,
    seekToPositionMs: (Long) -> Unit,
    appendBlocksToDraft: (List<VideoNoteBlock>, Long) -> Boolean,
    captureFrame: suspend () -> com.android.purebilibili.core.ai.AiImageAttachment? = { null },
    hasOfficialChapters: () -> Boolean = { false },
    applyAiChaptersToPlayer: (bvid: String, cid: Long, chapters: List<ViewPoint>, sourceLabel: String) -> Boolean = { _, _, _, _ -> false },
): VideoCompanionHostHandle {
    val app = LocalContext.current.applicationContext as Application
    val scope = rememberCoroutineScope()
    // 统一跟随唯一的「BiliPai AI」插件开关，无需单独开启或二次授权
    val enabled by remember {
        PluginManager.pluginsFlow.map { plugins ->
            plugins.firstOrNull { it.plugin.id == BuiltinPluginIds.SETTINGS_ASSISTANT }?.enabled == true
        }
    }.collectAsStateWithLifecycle(
        initialValue = PluginManager.plugins.firstOrNull { it.plugin.id == BuiltinPluginIds.SETTINGS_ASSISTANT }?.enabled == true
    )
    val focusRequester = remember { FocusRequester() }

    val latestBvid by rememberUpdatedState(bvid)
    val latestCid by rememberUpdatedState(cid)
    val latestCapture by rememberUpdatedState(captureSnapshot)
    val latestHasActivePlayer by rememberUpdatedState(hasActivePlayer)
    val latestSeek by rememberUpdatedState(seekToPositionMs)
    val latestAppend by rememberUpdatedState(appendBlocksToDraft)
    val latestCaptureFrame by rememberUpdatedState(captureFrame)
    val latestHasOfficialChapters by rememberUpdatedState(hasOfficialChapters)
    val latestApplyAiChapters by rememberUpdatedState(applyAiChaptersToPlayer)

    val controller = remember(app, scope) {
        VideoFreeAiChatController(
            app = app,
            scope = scope,
            captureSnapshot = { latestCapture() },
            currentTargetIdentity = { latestBvid to latestCid },
            hasActivePlayer = { latestHasActivePlayer() },
            seekToPositionMs = { latestSeek(it) },
            appendToNoteDraft = { blocks, token -> latestAppend(blocks, token) },
            captureFrame = { latestCaptureFrame() },
            hasOfficialChapters = { latestHasOfficialChapters() },
            applyAiChaptersToPlayer = { targetBvid, targetCid, chapters, sourceLabel ->
                latestApplyAiChapters(targetBvid, targetCid, chapters, sourceLabel)
            },
        )
    }

    LaunchedEffect(bvid, cid) {
        controller.onVideoTargetChanged(bvid, cid)
    }

    LaunchedEffect(enabled) {
        if (!enabled) controller.dismiss()
    }

    return remember(enabled, controller, focusRequester) {
        VideoCompanionHostHandle(
            enabled = enabled,
            triggerModifier = Modifier.focusRequester(focusRequester),
            openCompanion = { controller.open() },
            openCompanionForChapters = { controller.openAndPromptChapters() },
            controller = controller,
            focusRequester = focusRequester,
        )
    }
}

@Composable
internal fun rememberVideoAiAssistantBridge(
    handle: VideoCompanionHostHandle,
    aiChapterState: StateFlow<AiChapterUiState> = remember { MutableStateFlow(AiChapterUiState()) },
    onGenerateAiChapters: (forceRegenerate: Boolean) -> Unit = {},
    onCancelAiChapters: () -> Unit = {},
    onClearAiChapters: () -> Unit = {},
): VideoAiAssistantBridge {
    val companionState by handle.controller.state.collectAsStateWithLifecycle()
    val latestGenerate by rememberUpdatedState(onGenerateAiChapters)
    val latestCancel by rememberUpdatedState(onCancelAiChapters)
    val latestClear by rememberUpdatedState(onClearAiChapters)
    return remember(handle, companionState.visible, aiChapterState) {
        VideoAiAssistantBridge(
            enabled = handle.enabled,
            isOpen = companionState.visible,
            openAssistant = handle.openCompanion,
            openAssistantForChapters = handle.openCompanionForChapters,
            triggerModifier = handle.triggerModifier,
            aiChapterState = aiChapterState,
            generateAiChapters = { force -> latestGenerate(force) },
            cancelAiChapters = { latestCancel() },
            clearAiChapters = { latestClear() },
        )
    }
}

@Composable
internal fun VideoCompanionOverlayHost(
    handle: VideoCompanionHostHandle,
    onOpenOfficialSummary: () -> Unit,
) {
    val state by handle.controller.state.collectAsStateWithLifecycle()
    VideoFreeAiChatSheet(
        state = state,
        onDismiss = {
            handle.controller.dismiss()
            runCatching { handle.focusRequester.requestFocus() }
        },
        onEditDraft = handle.controller::editDraft,
        onSend = handle.controller::send,
        onStop = handle.controller::stopGenerating,
        onNewChat = handle.controller::newChat,
        onSelectSession = handle.controller::selectSession,
        onRefreshPosition = handle.controller::refreshSnapshotPosition,
        onToggleSpoilerSafe = handle.controller::toggleSpoilerSafe,
        onSelectInsight = handle.controller::selectInsight,
        onToggleVideoInfo = handle.controller::toggleAttachVideoInfo,
        onToggleSubtitles = handle.controller::toggleAttachSubtitles,
        onCaptureFrame = handle.controller::captureCurrentFrame,
        onAttachImageUri = handle.controller::attachImageFromUri,
        onRemoveAttachedImage = handle.controller::removeAttachedImage,
        onTogglePinnedSkill = handle.controller::togglePinnedSkill,
        onCycleReasoningEffort = handle.controller::cycleReasoningEffort,
        onSeekTimestampSec = handle.controller::seekToTimestampSec,
        onBlockedSeek = handle.controller::notifySeekBlocked,
        onAppendToDraft = handle.controller::appendTurnToNoteDraft,
        onGenerateChapters = handle.controller::requestGenerateChaptersInChat,
        onApplyTurnChapters = handle.controller::applyTurnChaptersToPlayer,
    )
}
