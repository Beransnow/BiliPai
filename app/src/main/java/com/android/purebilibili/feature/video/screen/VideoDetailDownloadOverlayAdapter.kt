// 文件路径: feature/video/screen/VideoDetailScreen.kt
package com.android.purebilibili.feature.video.screen

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.purebilibili.R
import com.android.purebilibili.core.ui.AppContentColors
import com.android.purebilibili.core.ui.AppModalBottomSheet
import com.android.purebilibili.core.ui.components.AppIcon
import com.android.purebilibili.core.ui.components.AppText
import com.android.purebilibili.core.ui.rememberAppCollectionIcon
import com.android.purebilibili.core.ui.rememberAppDownloadIcon
import com.android.purebilibili.core.ui.rememberAppMusicIcon
import com.android.purebilibili.core.ui.rememberAppPhotoIcon
import com.android.purebilibili.feature.download.BatchDownloadSheetContent
import com.android.purebilibili.feature.download.DownloadQualitySheetContent
import com.android.purebilibili.feature.download.appendBatchAudioDownloadOption
import com.android.purebilibili.feature.download.downloadAudioBackupUrls
import com.android.purebilibili.feature.download.rememberDownloadPreferenceState
import com.android.purebilibili.feature.video.viewmodel.VideoPlaybackUiState
import com.android.purebilibili.feature.video.viewmodel.VideoPlaybackViewModel
import kotlinx.coroutines.launch

private enum class VideoDownloadSheetStep {
    OPTIONS,
    QUALITY,
    BATCH,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VideoDetailDownloadOverlayAdapter(
    viewModel: VideoPlaybackViewModel,
    uiState: VideoPlaybackUiState,
) {
    val showDownloadDialog by viewModel.showDownloadDialog.collectAsStateWithLifecycle()
    val successForDownload = uiState as? VideoPlaybackUiState.Success

    if (showDownloadDialog && successForDownload != null) {
        var step by remember(successForDownload.info.bvid, successForDownload.info.cid) {
            mutableStateOf(VideoDownloadSheetStep.OPTIONS)
        }
        val sortedQualityOptions = remember(successForDownload.qualityIds, successForDownload.qualityLabels) {
            successForDownload.qualityIds
                .zip(successForDownload.qualityLabels)
                .sortedByDescending { it.first }
        }
        val highestQuality = sortedQualityOptions.firstOrNull()?.first ?: successForDownload.currentQuality

        // 下载选项、单集画质、批量缓存统一在单个浮层面板内切换，避免关旧弹新的重复弹窗。
        AppModalBottomSheet(
            onDismissRequest = {
                if (step != VideoDownloadSheetStep.OPTIONS) {
                    step = VideoDownloadSheetStep.OPTIONS
                } else {
                    viewModel.closeDownloadDialog()
                }
            },
            useWindowPredictiveBack = true,
        ) {
            AnimatedContent(
                targetState = step,
                label = "videoDownloadSheetStep",
            ) { currentStep ->
                when (currentStep) {
                    VideoDownloadSheetStep.OPTIONS -> VideoDownloadOptionsSheetStep(
                        viewModel = viewModel,
                        successForDownload = successForDownload,
                        onOpenQuality = { step = VideoDownloadSheetStep.QUALITY },
                        onOpenBatch = { step = VideoDownloadSheetStep.BATCH },
                    )
                    VideoDownloadSheetStep.QUALITY -> DownloadQualitySheetContent(
                        title = successForDownload.info.title,
                        qualityOptions = sortedQualityOptions,
                        currentQuality = highestQuality,
                        vipQualityIds = successForDownload.vipQualityIds,
                        onQualitySelected = { quality, options ->
                            viewModel.downloadWithQuality(quality, options)
                            viewModel.closeDownloadDialog()
                        },
                        onBack = { step = VideoDownloadSheetStep.OPTIONS },
                        onDismiss = { viewModel.closeDownloadDialog() },
                    )
                    VideoDownloadSheetStep.BATCH -> VideoBatchDownloadSheetStep(
                        viewModel = viewModel,
                        successForDownload = successForDownload,
                        sortedQualityOptions = sortedQualityOptions,
                        highestQuality = highestQuality,
                        onBack = { step = VideoDownloadSheetStep.OPTIONS },
                        onDismiss = { viewModel.closeDownloadDialog() },
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoDownloadOptionsSheetStep(
    viewModel: VideoPlaybackViewModel,
    successForDownload: VideoPlaybackUiState.Success,
    onOpenQuality: () -> Unit,
    onOpenBatch: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val batchDownloadCandidates = remember(successForDownload.info) {
        com.android.purebilibili.feature.download.resolveBatchDownloadCandidates(
            successForDownload.info
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 24.dp)
    ) {
        AppText(
            text = stringResource(R.string.w10v_download_options),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )

        // 1. 缓存视频
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenQuality)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                imageVector = rememberAppDownloadIcon(),
                contentDescription = null,
                tint = AppContentColors.accent()
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                AppText(
                    text = stringResource(R.string.w10v_cache_video),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppContentColors.primaryText()
                )
                AppText(
                    text = stringResource(R.string.w10v_cache_video_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = AppContentColors.secondaryText()
                )
            }
        }

        if (batchDownloadCandidates.size > 1 ||
            successForDownload.info.ugc_season?.sections.orEmpty()
                .any { section -> section.episodes.any { it.bvid.isNotBlank() } }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenBatch)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(
                    imageVector = rememberAppCollectionIcon(),
                    contentDescription = null,
                    tint = AppContentColors.accent()
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    AppText(
                        text = stringResource(R.string.w10v_batch_cache),
                        style = MaterialTheme.typography.bodyLarge,
                        color = AppContentColors.primaryText()
                    )
                    val batchSubtitle = when {
                        successForDownload.info.ugc_season != null -> {
                            val seasonCount = successForDownload.info.ugc_season?.sections.orEmpty()
                                .sumOf { it.episodes.size }
                                .coerceAtLeast(batchDownloadCandidates.size)
                            stringResource(R.string.w10v_batch_collection_desc_fmt, seasonCount)
                        }
                        else -> stringResource(R.string.w10v_batch_parts_desc_fmt, batchDownloadCandidates.size)
                    }
                    AppText(
                        text = batchSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppContentColors.secondaryText()
                    )
                }
            }
        }

        // 2. 下载音频
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    val candidate = com.android.purebilibili.feature.download.resolveBatchDownloadCandidate(
                        info = successForDownload.info,
                        targetBvid = successForDownload.info.bvid,
                        targetCid = successForDownload.info.cid,
                    )
                    val task = com.android.purebilibili.feature.download.DownloadTask(
                        aid = successForDownload.info.aid,
                        bvid = successForDownload.info.bvid,
                        cid = successForDownload.info.cid,
                        title = successForDownload.info.title,
                        episodeLabel = candidate?.label?.takeIf {
                            it.isNotBlank() && it != successForDownload.info.title
                        },
                        groupKey = candidate?.groupKey?.takeIf { it.isNotBlank() }?.let { "$it:audio" },
                        groupTitle = candidate?.groupTitle?.takeIf { it.isNotBlank() },
                        episodeSortIndex = candidate?.episodeSortIndex ?: 0,
                        episodeCount = candidate?.episodeCount ?: 1,
                        cover = successForDownload.info.pic,
                        ownerName = successForDownload.info.owner.name,
                        ownerFace = successForDownload.info.owner.face,
                        duration = candidate?.durationSeconds ?: 0,
                        quality = 0,
                        qualityDesc = context.getString(R.string.w10v_audio),
                        videoUrl = "",
                        audioUrl = successForDownload.audioUrl.orEmpty(),
                        audioBackupUrls = successForDownload.cachedDashAudios
                            .downloadAudioBackupUrls(successForDownload.audioUrl.orEmpty()),
                        isAudioOnly = true,
                        isVerticalVideo = successForDownload.info.dimension?.isVertical == true,
                        options = com.android.purebilibili.feature.download.DownloadOptions(
                            includeDanmaku = false,
                            includeSubtitle = false,
                        )
                    )
                    if (task.audioUrl.isNotEmpty()) {
                        viewModel.enqueueAudioDownload(task)
                    } else {
                        viewModel.toast(context.getString(R.string.w10v_audio_url_missing))
                    }
                    viewModel.closeDownloadDialog()
                }
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                imageVector = rememberAppMusicIcon(),
                contentDescription = null,
                tint = AppContentColors.accent()
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                AppText(
                    text = stringResource(R.string.w10v_download_audio),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppContentColors.primaryText()
                )
                AppText(
                    text = stringResource(R.string.w10v_download_audio_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = AppContentColors.secondaryText()
                )
            }
        }

        // 3. 保存封面
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    val coverUrl = successForDownload.info.pic
                    val title = successForDownload.info.title
                    if (coverUrl.isNotEmpty()) {
                        scope.launch {
                            val success = com.android.purebilibili.feature.download.DownloadManager.saveImageToGallery(
                                context,
                                coverUrl,
                                title
                            )
                            if (success) viewModel.notifyCoverSaved(title, coverUrl)
                            else viewModel.toast(context.getString(R.string.w10v_save_failed))
                        }
                    } else {
                        viewModel.toast(context.getString(R.string.w10v_cover_url_missing))
                    }
                    viewModel.closeDownloadDialog()
                }
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppIcon(
                imageVector = rememberAppPhotoIcon(),
                contentDescription = null,
                tint = AppContentColors.accent()
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                AppText(
                    text = stringResource(R.string.w10v_save_cover),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppContentColors.primaryText()
                )
                AppText(
                    text = stringResource(R.string.w10v_save_cover_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = AppContentColors.secondaryText()
                )
            }
        }
    }
}

@Composable
private fun VideoBatchDownloadSheetStep(
    viewModel: VideoPlaybackViewModel,
    successForDownload: VideoPlaybackUiState.Success,
    sortedQualityOptions: List<Pair<Int, String>>,
    highestQuality: Int,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val downloadTasks by com.android.purebilibili.feature.download.DownloadManager.tasks.collectAsStateWithLifecycle()
    val batchInfo = remember(
        successForDownload.info.bvid,
        successForDownload.info.cid,
        successForDownload.info.ugc_season,
        successForDownload.info.pages,
    ) { successForDownload.info }
    val needsRemoteExpansion = remember(batchInfo) {
        com.android.purebilibili.feature.download.hasMissingBatchDownloadPages(batchInfo)
    }
    var loadedCandidates by remember(batchInfo) {
        mutableStateOf(
            com.android.purebilibili.feature.download.BatchDownloadCandidateLoadResult(
                candidates = com.android.purebilibili.feature.download.resolveBatchDownloadCandidates(batchInfo),
            )
        )
    }
    var isLoadingCandidates by remember(batchInfo) { mutableStateOf(needsRemoteExpansion) }
    var retryGeneration by remember(batchInfo) { mutableIntStateOf(0) }
    LaunchedEffect(batchInfo, retryGeneration) {
        if (!needsRemoteExpansion && retryGeneration == 0) {
            isLoadingCandidates = false
            return@LaunchedEffect
        }
        isLoadingCandidates = true
        loadedCandidates = com.android.purebilibili.feature.download.loadBatchDownloadCandidates(
            info = batchInfo,
            knownDetails = loadedCandidates.detailsByBvid,
            loadDetail = { targetBvid ->
                com.android.purebilibili.data.repository.VideoRepository.getVideoInfoOnly(targetBvid)
            },
        )
        isLoadingCandidates = false
    }
    val downloadedCandidateIds = remember(downloadTasks) {
        downloadTasks.values
            .filter { !it.isFailed && !it.isAudioOnly }
            .map { "${it.bvid}#${it.cid}" }
            .toSet()
    }
    val audioDownloadedIds = remember(downloadTasks) {
        downloadTasks.values
            .filter { !it.isFailed && it.isAudioOnly }
            .map { "${it.bvid}#${it.cid}" }
            .toSet()
    }
    val audioQualityLabel = stringResource(R.string.w12_audio)
    val selectableQualities = remember(sortedQualityOptions, audioQualityLabel) {
        appendBatchAudioDownloadOption(sortedQualityOptions, audioQualityLabel)
    }
    val preferences = rememberDownloadPreferenceState(selectableQualities, highestQuality) ?: return

    BatchDownloadSheetContent(
        title = successForDownload.info.title,
        candidates = loadedCandidates.candidates,
        selectableQualities = selectableQualities,
        preferences = preferences,
        downloadedIds = downloadedCandidateIds,
        audioDownloadedIds = audioDownloadedIds,
        onConfirm = { quality, options, selectedCandidates ->
            viewModel.downloadBatchWithQuality(
                qualityId = quality,
                options = options,
                candidates = selectedCandidates,
            )
            onDismiss()
        },
        onDismiss = onBack,
        isLoadingCandidates = isLoadingCandidates,
        failedExpansionCount = loadedCandidates.failedBvids.size,
        onRetryExpansion = {
            isLoadingCandidates = true
            retryGeneration += 1
        },
        groupPartsByVideo = true,
        vipQualityIds = successForDownload.vipQualityIds,
    )
}
