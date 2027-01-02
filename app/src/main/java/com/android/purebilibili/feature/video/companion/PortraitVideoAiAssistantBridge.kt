package com.android.purebilibili.feature.video.companion

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.ExoPlayer
import com.android.purebilibili.core.store.TokenManager
import com.android.purebilibili.data.model.response.ViewInfo
import com.android.purebilibili.data.model.response.ViewPoint
import com.android.purebilibili.data.repository.VideoRepository
import com.android.purebilibili.data.repository.videoMetadataAccountScope
import com.android.purebilibili.feature.video.note.VideoNoteUiState
import com.android.purebilibili.feature.video.subtitle.SubtitleTrackMeta
import com.android.purebilibili.feature.video.subtitle.mapPlayerInfoSubtitleTracks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@Composable
internal fun PortraitPageOverlayWithAiAssistant(
    isCurrentPage: Boolean,
    hasMatchingPageState: Boolean,
    bvid: String,
    cid: Long,
    aid: Long,
    upMid: Long,
    title: String,
    detailInfo: ViewInfo?,
    subtitleTracks: List<SubtitleTrackMeta>,
    officialViewPoints: List<ViewPoint>,
    exoPlayer: ExoPlayer,
    durationMs: Long,
    overlayState: com.android.purebilibili.feature.video.ui.overlay.VideoPlayerOverlayState,
    overlayActions: com.android.purebilibili.feature.video.ui.overlay.VideoPlayerOverlayActions,
    onPageAiChaptersChange: (List<ViewPoint>) -> Unit,
    onAssistantOpenChange: (Boolean) -> Unit = {},
) {
    PortraitPageAiAssistantHost(
        isCurrentPage = isCurrentPage,
        hasMatchingPageState = hasMatchingPageState,
        bvid = bvid,
        cid = cid,
        aid = aid,
        upMid = upMid,
        title = title,
        detailInfo = detailInfo,
        subtitleTracks = subtitleTracks,
        officialViewPoints = officialViewPoints,
        exoPlayer = exoPlayer,
        durationMs = durationMs,
        onSeekToMs = { targetMs ->
            overlayActions.onSeekTo?.invoke(targetMs) ?: exoPlayer.seekTo(targetMs)
        },
        onPageAiChaptersChange = onPageAiChaptersChange,
        onAssistantOpenChange = onAssistantOpenChange,
    ) {
        com.android.purebilibili.feature.video.ui.overlay.VideoPlayerOverlay(
            state = overlayState,
            actions = overlayActions,
        )
    }
}

/**
 * 为竖屏分页切换后的独立视频页提供 AI 助手与 AI 章节生成桥接；
 * - 若当前页与详情 ViewModel 身份一致，则直接复用外层共享桥接避免重复实例；
 * - 接入进程+磁盘级 `AiChapterCacheStore`，滑走回滑直接命中本地输出缓存且与详情页共享在途请求合并。
 */
@Composable
internal fun PortraitPageAiAssistantHost(
    isCurrentPage: Boolean,
    hasMatchingPageState: Boolean,
    bvid: String,
    cid: Long,
    aid: Long,
    upMid: Long,
    title: String,
    detailInfo: ViewInfo?,
    subtitleTracks: List<SubtitleTrackMeta>,
    officialViewPoints: List<ViewPoint>,
    exoPlayer: ExoPlayer,
    durationMs: Long,
    onSeekToMs: (Long) -> Unit,
    onPageAiChaptersChange: (List<ViewPoint>) -> Unit,
    onAssistantOpenChange: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val parentBridge = LocalVideoAiAssistantBridge.current
    if (!isCurrentPage || (hasMatchingPageState && parentBridge != null)) {
        val open = isCurrentPage && parentBridge?.isOpen == true
        LaunchedEffect(open) { onAssistantOpenChange(open) }
        DisposableEffect(Unit) { onDispose { onAssistantOpenChange(false) } }
        content()
        return
    }

    val app = LocalContext.current.applicationContext as Application
    val scope = rememberCoroutineScope()
    val latestOfficialViewPoints by rememberUpdatedState(officialViewPoints)
    val latestOnPageAiChaptersChange by rememberUpdatedState(onPageAiChaptersChange)
    val latestTitle by rememberUpdatedState(title)
    val latestDetailInfo by rememberUpdatedState(detailInfo)
    val latestSubtitleTracks by rememberUpdatedState(subtitleTracks)
    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestOnSeekToMs by rememberUpdatedState(onSeekToMs)

    val aiChapterState = remember(bvid, cid) {
        MutableStateFlow(AiChapterUiState(bvid = bvid, cid = cid))
    }
    var generatedChapters by remember(bvid, cid) { mutableStateOf<List<ViewPoint>>(emptyList()) }
    var fetchedFallbackTracks by remember(bvid, cid) { mutableStateOf<List<SubtitleTrackMeta>>(emptyList()) }
    var fetchedFallbackOfficialViewPoints by remember(bvid, cid) { mutableStateOf<List<ViewPoint>>(emptyList()) }
    var chapterJob by remember(bvid, cid) { mutableStateOf<Job?>(null) }

    fun currentAccountCacheKey(): AiChapterCacheKey = AiChapterCacheKey(
        bvid = bvid,
        cid = cid,
        accountScope = videoMetadataAccountScope(),
        accountGeneration = TokenManager.accountIdentity.value.generation,
    )

    // 切入无官方章节的新页时先尝试恢复本地缓存（内存 + 磁盘），避免滑走再滑回重复调用模型
    LaunchedEffect(bvid, cid, officialViewPoints) {
        if (hasOfficialOrExternalChapters(officialViewPoints)) {
            chapterJob?.cancel()
            generatedChapters = emptyList()
            latestOnPageAiChaptersChange(emptyList())
            aiChapterState.value = AiChapterUiState(bvid = bvid, cid = cid)
        } else if (bvid.isNotBlank() && cid > 0L) {
            val cached = AiChapterCacheStore.getCached(app, currentAccountCacheKey())
            if (cached != null && cached.chapters.isNotEmpty() && !hasOfficialOrExternalChapters(latestOfficialViewPoints)) {
                generatedChapters = cached.chapters
                latestOnPageAiChaptersChange(cached.chapters)
                aiChapterState.value = AiChapterUiState(
                    bvid = bvid,
                    cid = cid,
                    statusMessage = "已恢复 ${cached.chapters.size} 个 AI 章节",
                    sourceLabel = cached.sourceLabel,
                    hasAiGeneratedChapters = true,
                )
            }
        }
    }

    DisposableEffect(bvid, cid) {
        onDispose {
            chapterJob?.cancel()
            latestOnPageAiChaptersChange(emptyList())
            onAssistantOpenChange(false)
        }
    }

    val captureSnapshot = remember(bvid, cid, aid, upMid, exoPlayer) {
        {
            val resolvedDurationMs = exoPlayer.duration.takeIf { it > 0L }
                ?: latestDurationMs.takeIf { it > 0L }
                ?: ((latestDetailInfo?.pages?.firstOrNull { it.cid == cid }?.duration ?: 0L) * 1000L)
            val mergedSubtitleTracks = latestSubtitleTracks.ifEmpty { fetchedFallbackTracks }
            val resolvedTracks = mergedSubtitleTracks.map { track ->
                CompanionTrack(track.trackKey, track.lanDoc.ifBlank { track.lan }) {
                    VideoRepository.getSubtitleCues(
                        track.subtitleUrl, bvid, cid, track.id, track.idStr, track.lan,
                    ).getOrThrow()
                }
            }
            val effectiveOfficial = latestOfficialViewPoints.ifEmpty { fetchedFallbackOfficialViewPoints }
            val currentChapters = effectiveOfficial.ifEmpty { generatedChapters }
            val needsLoadSource = mergedSubtitleTracks.isEmpty() && effectiveOfficial.isEmpty() &&
                bvid.isNotBlank() && cid > 0L
            VideoCompanionPlaybackSnapshot(
                aid = aid,
                upMid = upMid,
                bvid = bvid,
                cid = cid,
                pageIndex = latestDetailInfo?.pages?.indexOfFirst { it.cid == cid }?.coerceAtLeast(0) ?: 0,
                cidCount = latestDetailInfo?.pages?.size?.coerceAtLeast(1) ?: 1,
                pageTitle = latestDetailInfo?.pages?.firstOrNull { it.cid == cid }?.part.orEmpty(),
                videoTitle = latestDetailInfo?.title?.takeIf { it.isNotBlank() } ?: latestTitle,
                videoDescription = latestDetailInfo?.desc.orEmpty(),
                positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                trackKey = "",
                trackLabel = "",
                cues = emptyList(),
                hasAlternateSubtitleTracks = resolvedTracks.size > 1,
                hasOfficialSummary = false,
                dataAccountScope = videoMetadataAccountScope(),
                durationMs = resolvedDurationMs,
                tracks = resolvedTracks,
                loadSource = if (needsLoadSource) {
                    suspend {
                        val playerInfo = VideoRepository.getPlayerInfo(bvid, cid).getOrNull()
                        if (playerInfo != null) {
                            fetchedFallbackTracks = mapPlayerInfoSubtitleTracks(
                                playerInfo.subtitle?.subtitles.orEmpty()
                            )
                            if (playerInfo.viewPoints.isNotEmpty()) {
                                fetchedFallbackOfficialViewPoints = playerInfo.viewPoints
                            }
                        }
                    }
                } else null,
                chapters = companionChapters(resolvedDurationMs, currentChapters.map { it.fromMs to it.content }),
            )
        }
    }

    val applyChapters: (String, Long, List<ViewPoint>, String) -> Boolean = remember(bvid, cid) {
        { targetBvid, targetCid, chapters, sourceLabel ->
            if (targetBvid != bvid || targetCid != cid || chapters.isEmpty() ||
                hasOfficialOrExternalChapters(latestOfficialViewPoints)
            ) {
                false
            } else {
                val normalized = chapters.map { point ->
                    if (isAiGeneratedViewPoint(point)) point else point.copy(type = AI_GENERATED_VIEW_POINT_TYPE)
                }
                val cacheKey = currentAccountCacheKey()
                AiChapterCacheStore.putCachedMemoryOnly(cacheKey, normalized, sourceLabel)
                scope.launch {
                    AiChapterCacheStore.putCached(app, cacheKey, normalized, sourceLabel)
                }
                generatedChapters = normalized
                latestOnPageAiChaptersChange(normalized)
                aiChapterState.value = AiChapterUiState(
                    bvid = bvid,
                    cid = cid,
                    statusMessage = "已生成 ${normalized.size} 个 AI 章节，点击可跳转",
                    sourceLabel = sourceLabel,
                    hasAiGeneratedChapters = true,
                )
                true
            }
        }
    }

    val companionHost = rememberVideoCompanionHostHandle(
        bvid = bvid,
        cid = cid,
        videoNoteState = VideoNoteUiState(),
        captureSnapshot = captureSnapshot,
        hasActivePlayer = { true },
        seekToPositionMs = { targetMs -> latestOnSeekToMs(targetMs) },
        appendBlocksToDraft = { _, _ -> false },
        hasOfficialChapters = {
            hasOfficialOrExternalChapters(latestOfficialViewPoints.ifEmpty { fetchedFallbackOfficialViewPoints })
        },
        applyAiChaptersToPlayer = applyChapters,
    )

    val aiBridge = rememberVideoAiAssistantBridge(
        handle = companionHost,
        aiChapterState = aiChapterState,
        onGenerateAiChapters = { forceRegenerate ->
            if (hasOfficialOrExternalChapters(latestOfficialViewPoints)) return@rememberVideoAiAssistantBridge
            if (!forceRegenerate && generatedChapters.isNotEmpty()) {
                latestOnPageAiChaptersChange(generatedChapters)
                return@rememberVideoAiAssistantBridge
            }
            if (aiChapterState.value.isGenerating) return@rememberVideoAiAssistantBridge
            val cacheKey = currentAccountCacheKey()
            val initialSnapshot = captureSnapshot()
            chapterJob?.cancel()
            aiChapterState.value = AiChapterUiState(
                bvid = bvid,
                cid = cid,
                isGenerating = true,
                statusMessage = "正在借助 AI 助手分析字幕与视频信息…",
                hasAiGeneratedChapters = generatedChapters.isNotEmpty(),
            )
            chapterJob = scope.launch {
                fun isValid(): Boolean =
                    TokenManager.accountIdentity.value.generation == cacheKey.accountGeneration &&
                        videoMetadataAccountScope() == cacheKey.accountScope &&
                        !hasOfficialOrExternalChapters(latestOfficialViewPoints)
                try {
                    val outcome = AiChapterCacheStore.getOrGenerate(
                        context = app,
                        key = cacheKey,
                        forceRegenerate = forceRegenerate,
                    ) {
                        generateVideoAiChapters(
                            app = app,
                            initialSnapshot = initialSnapshot,
                            refreshSnapshot = captureSnapshot,
                            officialSummaryText = null,
                            isCurrent = {
                                TokenManager.accountIdentity.value.generation == cacheKey.accountGeneration &&
                                    videoMetadataAccountScope() == cacheKey.accountScope
                            },
                        )
                    }
                    if (!isValid()) return@launch
                    when (outcome) {
                        is AiChapterGenerationOutcome.Success -> {
                            generatedChapters = outcome.chapters
                            latestOnPageAiChaptersChange(outcome.chapters)
                            aiChapterState.value = AiChapterUiState(
                                bvid = bvid,
                                cid = cid,
                                statusMessage = "已生成 ${outcome.chapters.size} 个 AI 章节，点击可跳转",
                                sourceLabel = outcome.sourceLabel,
                                hasAiGeneratedChapters = true,
                            )
                        }
                        is AiChapterGenerationOutcome.Failure -> {
                            aiChapterState.value = AiChapterUiState(
                                bvid = bvid,
                                cid = cid,
                                errorMessage = outcome.message,
                                hasAiGeneratedChapters = generatedChapters.isNotEmpty(),
                            )
                        }
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    if (isValid()) {
                        aiChapterState.value = AiChapterUiState(
                            bvid = bvid,
                            cid = cid,
                            errorMessage = error.message?.take(120) ?: "生成章节失败，请稍后重试。",
                            hasAiGeneratedChapters = generatedChapters.isNotEmpty(),
                        )
                    }
                }
            }
        },
        onCancelAiChapters = {
            chapterJob?.cancel()
            chapterJob = null
            AiChapterCacheStore.cancelInFlight(currentAccountCacheKey())
            aiChapterState.value = AiChapterUiState(
                bvid = bvid,
                cid = cid,
                hasAiGeneratedChapters = generatedChapters.isNotEmpty(),
            )
        },
        onClearAiChapters = {
            chapterJob?.cancel()
            chapterJob = null
            val cacheKey = currentAccountCacheKey()
            AiChapterCacheStore.cancelInFlight(cacheKey)
            scope.launch { AiChapterCacheStore.removeCached(app, cacheKey) }
            generatedChapters = emptyList()
            latestOnPageAiChaptersChange(emptyList())
            aiChapterState.value = AiChapterUiState(bvid = bvid, cid = cid)
        },
    )

    val companionState by companionHost.controller.state.collectAsStateWithLifecycle()
    LaunchedEffect(companionState.visible) {
        onAssistantOpenChange(companionState.visible)
    }

    CompositionLocalProvider(
        LocalVideoAiAssistantBridge provides aiBridge,
    ) {
        content()
        VideoCompanionOverlayHost(
            handle = companionHost,
            onOpenOfficialSummary = {},
        )
    }
}
