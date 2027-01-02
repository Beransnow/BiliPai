// 文件路径: feature/video/MiniPlayerOverlay.kt
package com.android.purebilibili.feature.video.ui.overlay

import com.android.purebilibili.core.ui.MediaContrastPalette

import com.android.purebilibili.core.ui.AppContentColors
import com.android.purebilibili.core.ui.components.AppIcon
import com.android.purebilibili.core.ui.components.AppText

import com.android.purebilibili.feature.video.player.MiniPlayerManager
import com.android.purebilibili.core.util.Logger
import com.android.purebilibili.core.util.layoutHinges

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import com.android.purebilibili.core.util.HapticType
import com.android.purebilibili.core.util.rememberHapticFeedback
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import com.android.purebilibili.core.ui.rememberAppPlayerChromeProfile
import com.android.purebilibili.core.ui.AppSurfaceTokens
import com.android.purebilibili.core.ui.rememberAppClearIcon
import com.android.purebilibili.core.ui.components.AppCard
import com.android.purebilibili.core.ui.components.AppCardDefaults
import com.android.purebilibili.core.ui.components.AppCardShape
import com.android.purebilibili.core.ui.components.AppLinearProgressIndicator
import com.android.purebilibili.core.ui.components.AppDropdownMenu
import com.android.purebilibili.core.ui.components.AppDropdownMenuItem
import com.android.purebilibili.core.ui.components.AppIconButton
import com.android.purebilibili.core.ui.components.AppSurface
import com.android.purebilibili.feature.video.usecase.seekPlayerFromUserAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.android.purebilibili.core.ui.findHostActivity
import com.android.purebilibili.core.ui.rememberVisualWorkActive
import com.android.purebilibili.core.ui.animation.gl.ThanosEffectView
import com.android.purebilibili.core.ui.animation.gl.isThanosEffectSupported
import com.android.purebilibili.feature.audio.screen.captureAudioNowPlayingWindowSnapshot
import com.android.purebilibili.feature.video.util.captureVideoScreenshot
import kotlin.math.roundToInt
import com.android.purebilibili.core.ui.appDirectionalHairlineBorder
import com.android.purebilibili.core.ui.AppShapes
import com.android.purebilibili.core.ui.ContainerLevel
import com.android.purebilibili.core.ui.motion.AppMotionEasing
import com.android.purebilibili.core.ui.motion.iosMorphTween
import com.android.purebilibili.core.ui.motion.rememberSystemReduceMotion
import androidx.compose.ui.res.stringResource
import com.android.purebilibili.R

private const val TAG = "MiniPlayerOverlay"
private const val MINI_PLAYER_VISIBILITY_DURATION_MILLIS = 280

/**
 *  小窗播放器覆盖层
 *
 * 交互说明：
 * - 拖动画面空白区域 → 移动小窗位置
 * - 前后 10 秒按钮 → 调节播放进度；双指缩放 → 调整小窗尺寸
 * - 单击 → 显示/隐藏控制按钮
 * - 双击 → 展开到全屏
 * - 点击关闭按钮(×) → 关闭小窗
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun MiniPlayerOverlay(
    miniPlayerManager: MiniPlayerManager,
    onExpandClick: () -> Unit,
    /** 三个点里的「返回播放详情」：回详情页但不强制全屏。 */
    onOpenDetailClick: () -> Unit = onExpandClick,
    onPictureInPictureClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    /**
     * 系统 PIP 期间保持本 overlay 挂载但渲染空占位：视频 surface 让位给专用
     * PIP 渲染面，同时 AnimatedVisibility 不经历 exit/enter，退出 PIP 时
     * 迷你播放器不再重放飞入动画。
     */
    suppressContentForPip: Boolean = false,
) {
    key(miniPlayerManager.miniPlayerSessionId) {
        MiniPlayerSessionOverlay(
            miniPlayerManager, onExpandClick, onPictureInPictureClick, modifier,
            suppressContentForPip, onOpenDetailClick,
        )
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun MiniPlayerSessionOverlay(
    miniPlayerManager: MiniPlayerManager,
    onExpandClick: () -> Unit,
    onPictureInPictureClick: (() -> Unit)?,
    modifier: Modifier,
    suppressContentForPip: Boolean,
    onOpenDetailClick: () -> Unit = onExpandClick,
) {
    val clearIcon = rememberAppClearIcon()
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    val hostLifecycleStarted = lifecycleState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)

    //  [调试] 仅在状态变化时记录，避免组合阶段高频日志
    val currentMode = miniPlayerManager.getCurrentMode()
    LaunchedEffect(currentMode, miniPlayerManager.isMiniMode, miniPlayerManager.isActive) {
        Logger.d(
            "MiniPlayerOverlay",
            "Overlay state changed: mode=$currentMode, isMiniMode=${miniPlayerManager.isMiniMode}, isActive=${miniPlayerManager.isActive}"
        )
    }

    //  [简化] 小窗可见性由 AnimatedVisibility 的 isMiniMode && isActive 控制
    // 不再需要额外的模式检查


    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val playerChromeProfile = rememberAppPlayerChromeProfile()
    val reduceMotion = rememberSystemReduceMotion()
    val visualWorkActive = rememberVisualWorkActive()
    var miniPlayerInViewport by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val layoutPolicy = remember(configuration.screenWidthDp) {
        resolveMiniPlayerOverlayLayoutPolicy(
            widthDp = configuration.screenWidthDp
        )
    }
    val shellVisual = remember(layoutPolicy, playerChromeProfile) {
        resolveMiniPlayerOverlayShellVisual(
            layout = layoutPolicy,
            chromeProfile = playerChromeProfile,
        )
    }
    val accentColor = if (shellVisual.useThemePrimaryAccent) {
        AppSurfaceTokens.primary()
    } else {
        AppContentColors.accent()
    }

    val padding = layoutPolicy.outerPaddingDp.dp
    val resizeBounds = remember(configuration.screenWidthDp, configuration.screenHeightDp, layoutPolicy, miniPlayerManager.videoAspectRatio) {
        resolveMiniPlayerResizeBounds(
            defaultWidthDp = layoutPolicy.miniPlayerWidthDp,
            defaultHeightDp = layoutPolicy.miniPlayerHeightDp,
            screenWidthDp = configuration.screenWidthDp,
            screenHeightDp = configuration.screenHeightDp,
            outerPaddingDp = layoutPolicy.outerPaddingDp,
            topInsetDp = layoutPolicy.dragTopInsetDp,
            bottomInsetDp = layoutPolicy.dragBottomInsetDp,
            videoAspectRatio = miniPlayerManager.videoAspectRatio,
        )
    }
    var miniPlayerWidthDp by rememberSaveable(configuration.screenWidthDp) {
        mutableFloatStateOf(
            (miniPlayerManager.lastMiniPlayerWidthDp ?: layoutPolicy.miniPlayerWidthDp.toFloat())
                .coerceIn(resizeBounds.minWidthDp, resizeBounds.maxWidthDp)
        )
    }
    LaunchedEffect(resizeBounds) {
        miniPlayerWidthDp = miniPlayerWidthDp.coerceIn(
            resizeBounds.minWidthDp,
            resizeBounds.maxWidthDp
        )
    }
    val adaptiveDimensions = remember(miniPlayerManager.videoAspectRatio, miniPlayerWidthDp, layoutPolicy,
        configuration.screenWidthDp, configuration.screenHeightDp) {
        layoutPolicy.dimensionsForWindow(
            videoAspectRatio = miniPlayerManager.videoAspectRatio,
            widthDp = miniPlayerWidthDp.coerceIn(resizeBounds.minWidthDp, resizeBounds.maxWidthDp),
            screenWidthDp = configuration.screenWidthDp,
            screenHeightDp = configuration.screenHeightDp,
        )
    }
    var isResizing by remember { mutableStateOf(false) }
    val miniPlayerAspectRatio = adaptiveDimensions.aspectRatio
    val miniPlayerWidthDpEffective = adaptiveDimensions.widthDp
    val miniPlayerHeightDp = adaptiveDimensions.heightDp
    val animatedMiniPlayerWidthDp by animateFloatAsState(
        targetValue = miniPlayerWidthDpEffective,
        animationSpec = if (isResizing || reduceMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
        },
        label = "miniPlayerWidth",
    )
    val animatedMiniPlayerHeightDp by animateFloatAsState(
        targetValue = miniPlayerHeightDp,
        animationSpec = if (isResizing || reduceMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
        },
        label = "miniPlayerHeight",
    )
    val miniPlayerWidth = animatedMiniPlayerWidthDp.dp
    val miniPlayerHeight = animatedMiniPlayerHeightDp.dp

    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    val miniPlayerWidthPx = with(density) { miniPlayerWidthDpEffective.dp.toPx() }
    val miniPlayerHeightPx = with(density) { miniPlayerHeightDp.dp.toPx() }
    val paddingPx = with(density) { padding.toPx() }
    val dragTopInsetPx = with(density) { layoutPolicy.dragTopInsetDp.dp.toPx() }
    val dragBottomInsetPx = with(density) { layoutPolicy.dragBottomInsetDp.dp.toPx() }

    //  [新增] 获取卡片位置信息，用于初始落位和动画适配
    val cardBounds = com.android.purebilibili.core.util.CardPositionManager.lastClickedCardBounds
    val cardPosition = com.android.purebilibili.core.util.CardPositionManager.cardHorizontalPosition
    val entryFromLeft = miniPlayerManager.entryFromLeft

    val miniAdaptiveInfo = com.android.purebilibili.core.util.LocalAppWindowAdaptiveInfo.current
    val miniPlayerHingeSafeRegions = remember(
        miniAdaptiveInfo.foldingFeature,
        miniAdaptiveInfo.shouldAvoidHinge,
        screenWidthPx,
        screenHeightPx,
        paddingPx,
    ) {
        if (!miniAdaptiveInfo.shouldAvoidHinge) {
            emptyList()
        } else {
            com.android.purebilibili.core.util.resolveHingeSafeContentRegions(
                containerWidthPx = screenWidthPx.toInt(),
                containerHeightPx = screenHeightPx.toInt(),
                hinges = miniAdaptiveInfo.foldingFeature.layoutHinges(),
                clearancePx = paddingPx.toInt(),
            )
        }
    }

    val initialOverlayOffset = remember(
        entryFromLeft,
        cardBounds,
        screenWidthPx,
        screenHeightPx,
        miniPlayerWidthPx,
        miniPlayerHeightPx,
        paddingPx,
        dragTopInsetPx,
        dragBottomInsetPx,
        miniPlayerHingeSafeRegions,
    ) {
        resolveMiniPlayerInitialOverlayOffset(
            cardLeftPx = cardBounds?.left,
            entryFromLeft = entryFromLeft,
            screenWidthPx = screenWidthPx,
            screenHeightPx = screenHeightPx,
            miniPlayerWidthPx = miniPlayerWidthPx,
            miniPlayerHeightPx = miniPlayerHeightPx,
            outerPaddingPx = paddingPx,
            topInsetPx = dragTopInsetPx,
            bottomInsetPx = dragBottomInsetPx,
            hingeSafeRegions = miniPlayerHingeSafeRegions,
            preferredDockOnLeft = miniPlayerManager.lastMiniPlayerDockOnLeft,
            preferredVerticalFraction = miniPlayerManager.lastMiniPlayerVerticalFraction,
        )
    }

    //  [修复] 首次打开前先夹进可见区域，避免右侧按钮跑出屏幕
    var offsetX by remember { mutableFloatStateOf(initialOverlayOffset.x) }
    var offsetY by remember { mutableFloatStateOf(initialOverlayOffset.y) }

    // 控制按钮显示状态
    var showControls by remember { mutableStateOf(true) }
    var lastInteractionTime by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // [新增] 贴边隐藏状态
    var isStashed by remember { mutableStateOf(false) }
    // 记录隐藏在哪一侧 (Left or Right), 默认为 Right，后续根据位置计算
    var stashSide by remember { mutableStateOf(com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.RIGHT) }

    // [新增] Stashed 状态下的 Y 轴偏移量（允许在隐藏时上下拖动）
    var stashedOffsetY by remember { mutableFloatStateOf(initialOverlayOffset.y) }


    // 位置拖动状态
    var isDraggingPosition by remember { mutableStateOf(false) }
    var rawDragOffsetX by remember { mutableStateOf<Float?>(null) }
    var edgeStashSide by remember { mutableStateOf<MiniPlayerEdgeStashSide?>(null) }
    val edgeStashThresholdPx = with(density) { 28.dp.toPx() }
    val edgeRubberBandMaxPx = with(density) { 22.dp.toPx() }
    val stashHaptic = rememberHapticFeedback(com.android.purebilibili.core.ui.AppHapticScene.PLAYER_GESTURES)
    val stashProgress = animateFloatAsState(
        targetValue = if (isStashed) 1f else 0f,
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMedium)
        },
        label = "miniPlayerEdgeCollapse",
    )
    val dragScale = animateFloatAsState(
        targetValue = if (isDraggingPosition && !isStashed && !reduceMotion) 1.025f else 1f,
        animationSpec = if (reduceMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "miniPlayerDragScale",
    )
    val showExpandedPlayer by remember { derivedStateOf { stashProgress.value < 0.999f } }
    val showStashHandle by remember { derivedStateOf { stashProgress.value > 0.001f } }

    var moreExpanded by remember { mutableStateOf(false) }
    var seekFeedbackSeconds by remember { mutableIntStateOf(0) }
    var seekFeedbackToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(seekFeedbackToken) {
        if (seekFeedbackToken == 0) return@LaunchedEffect
        delay(750L)
        seekFeedbackSeconds = 0
    }
    val chrome = resolveMiniPlayerOverlayChrome(
        showControls = showControls || moreExpanded,
        isDraggingPosition = isDraggingPosition,
        isResizing = isResizing
    )

    // 播放器状态
    //  [修复] 在退出动画期间保持旧 Player 引用，防止画面跳变
    // 当 isMiniMode 为 false (正在退出) 时，不再更新 player，保持最后一帧画面
    val rawPlayer = miniPlayerManager.player
    val miniPlayerMotion = LocalVideoMiniPlayerMotion.current
    val navigationHandoff = miniPlayerMotion?.handoff?.takeIf {
        it.player === rawPlayer && it.commitPose != null && it.nowPlayingLanding == null &&
            !suppressContentForPip
    }
    val enteredViaNavigationMorph = remember { navigationHandoff != null }
    val enteredViaSharedContainerLanding = remember {
        navigationHandoff == null && miniPlayerMotion?.sharedMiniLandingPending == true
    }
    val awaitingSharedContainerLanding = miniPlayerMotion?.sharedMiniLandingPending == true
    val sharedLandingAlpha = animateFloatAsState(
        targetValue = if (awaitingSharedContainerLanding) 0f else 1f,
        animationSpec = if (reduceMotion) snap() else tween(durationMillis = 120),
        label = "miniPlayerSharedLandingAlpha",
    )
    val landingBounceScale = remember { Animatable(1f) }
    val landingBounceToken = miniPlayerMotion?.sharedMiniLandingBounceToken ?: 0
    LaunchedEffect(landingBounceToken, reduceMotion) {
        if (landingBounceToken == 0 || reduceMotion) return@LaunchedEffect
        landingBounceScale.snapTo(0.95f)
        landingBounceScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        )
    }
    var retainedHandoff by remember { mutableStateOf(navigationHandoff) }
    val landingVideo = remember { miniPlayerManager.currentBvid to miniPlayerManager.currentCid }
    val landingCover = retainedHandoff?.takeIf {
        it.player === rawPlayer && landingVideo.first == miniPlayerManager.currentBvid &&
            landingVideo.second == miniPlayerManager.currentCid
    }
    val awaitingMorphLanding = navigationHandoff != null && !navigationHandoff.landed
    val landingCoverAlpha = if (landingCover != null) remember(landingCover) { Animatable(1f) } else null
    DisposableEffect(landingCover) {
        onDispose { landingCover?.stopObservingFirstFrame() }
    }
    LaunchedEffect(landingCover, navigationHandoff, visualWorkActive, suppressContentForPip, reduceMotion) {
        val cover = landingCover
        if (cover == null || (!cover.landed && navigationHandoff == null) ||
            !visualWorkActive || suppressContentForPip || reduceMotion
        ) {
            retainedHandoff = null
            return@LaunchedEffect
        }
        kotlinx.coroutines.withTimeoutOrNull(400L) {
            snapshotFlow {
                cover.firstFrameRendered && miniPlayerMotion?.handoff !== cover
            }.first { it }
        }
        withFrameNanos { }
        landingCoverAlpha?.animateTo(0f, iosMorphTween(80))
        retainedHandoff = null
    }
    var player by remember { mutableStateOf(rawPlayer) }

    SideEffect {
        if (miniPlayerManager.isMiniMode && rawPlayer != null && player !== rawPlayer) player = rawPlayer
    }

    var isPlaying by remember { mutableStateOf(player?.isPlaying ?: false) }
    var currentProgress by remember { mutableFloatStateOf(0f) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var isSeekable by remember { mutableStateOf(false) }
    DisposableEffect(player) {
        val observedPlayer = player
        fun syncPlaybackState() {
            isPlaying = observedPlayer?.let {
                it.playWhenReady && it.playbackState != Player.STATE_ENDED && it.playbackState != Player.STATE_IDLE
            } == true
            duration = observedPlayer?.duration?.coerceAtLeast(0L) ?: 0L
            isSeekable = observedPlayer?.isCurrentMediaItemSeekable == true && duration > 0L
        }
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = syncPlaybackState()
        }
        observedPlayer?.addListener(listener)
        syncPlaybackState()
        onDispose { observedPlayer?.removeListener(listener) }
    }

    val controlLayout = resolveMiniPlayerControlLayout(
        widthDp = miniPlayerWidthDpEffective,
        heightDp = miniPlayerHeightDp,
        seekEnabled = !miniPlayerManager.isLiveMode && isSeekable
    )

    fun toggleMiniPlayback() {
        lastInteractionTime = System.currentTimeMillis()
        player?.let { com.android.purebilibili.feature.video.usecase.togglePlayerPlaybackFromUserAction(it) }
    }

    val sessionId = miniPlayerManager.miniPlayerSessionId
    val dismissScope = rememberCoroutineScope()
    val closeCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val cardCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val playerViewRef = remember { arrayOfNulls<PlayerView>(1) }
    var dismissing by remember { mutableStateOf(false) }
    var contentHidden by remember { mutableStateOf(false) }
    var dismissJob by remember { mutableStateOf<Job?>(null) }
    var particleView by remember { mutableStateOf<ThanosEffectView?>(null) }

    fun finishDismiss() {
        if (!dismissing) return
        dismissJob?.cancel()
        dismissJob = null
        particleView?.dispose()
        particleView = null
        if (miniPlayerManager.miniPlayerSessionId == sessionId && miniPlayerManager.isMiniMode) {
            // Closing has its own particle handoff; avoid a second sliding exit.
            miniPlayerManager.exitMiniMode(animate = false)
            miniPlayerManager.dismiss()
        }
    }

    fun dismissMiniPlayer(fromCloseButton: Boolean = false) {
        if (dismissing) return
        val origin = if (fromCloseButton) {
            closeCoordinates[0]?.takeIf { it.isAttached }?.boundsInWindow()?.center
                ?.let { android.graphics.PointF(it.x, it.y) }
        } else null
        dismissing = true
        moreExpanded = false
        showControls = false
        player?.pause()
        val window = context.findHostActivity()?.window
        if (reduceMotion || !visualWorkActive || suppressContentForPip || window == null ||
            !isThanosEffectSupported(context)
        ) {
            finishDismiss()
            return
        }
        dismissJob = dismissScope.launch {
            try {
                withFrameNanos { }
                val bounds = cardCoordinates[0]?.takeIf { it.isAttached }?.boundsInWindow()
                val view = playerViewRef[0]
                val videoSurface = view?.videoSurfaceView
                if (bounds == null || bounds.isEmpty || view == null || videoSurface == null ||
                    videoSurface.width <= 0 || videoSurface.height <= 0
                ) {
                    finishDismiss()
                    return@launch
                }
                val snapshot = withTimeoutOrNull(500L) {
                    captureAudioNowPlayingWindowSnapshot(
                        window, bounds, with(density) { shellVisual.cardCornerRadiusDp.dp.toPx() },
                    )
                }
                if (snapshot == null) { finishDismiss(); return@launch }
                val bitmap = snapshot.bitmap
                var transferred = false
                try {
                    // SurfaceView is a separate layer; copy the actual player frame into the
                    // window snapshot so both surface types dissolve with the visible video.
                    val frame = withTimeoutOrNull(500L) {
                        captureVideoScreenshot(view, videoSurface.width, videoSurface.height)
                    }
                    if (frame == null) { finishDismiss(); return@launch }
                    try {
                        val location = IntArray(2)
                        videoSurface.getLocationInWindow(location)
                        val left = (location[0] - snapshot.windowBounds.left).toFloat()
                        val top = (location[1] - snapshot.windowBounds.top).toFloat()
                        val radius = with(density) { shellVisual.cardCornerRadiusDp.dp.toPx() }
                        val path = android.graphics.Path().apply {
                            addRoundRect(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), radius, radius, android.graphics.Path.Direction.CW)
                        }
                        android.graphics.Canvas(bitmap).apply {
                            clipPath(path)
                            drawBitmap(frame, null, android.graphics.RectF(left, top, left + videoSurface.width, top + videoSurface.height),
                                android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                        }
                    } finally { frame.recycle() }
                    if (!dismissing || miniPlayerManager.miniPlayerSessionId != sessionId || !visualWorkActive) return@launch
                    particleView = ThanosEffectView.attach(
                        window = window,
                        bitmap = bitmap,
                        windowBounds = android.graphics.RectF(snapshot.windowBounds),
                        originInWindow = origin,
                        onFirstFrame = {
                            contentHidden = true
                            playerViewRef[0]?.visibility = android.view.View.INVISIBLE
                        },
                        onComplete = { finishDismiss() },
                    )
                    transferred = particleView != null
                    if (!transferred) { finishDismiss(); return@launch }
                    delay(5_000L)
                    finishDismiss()
                } finally {
                    if (!transferred && !bitmap.isRecycled) bitmap.recycle()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Logger.w(TAG, "Mini player dissolve failed: ${error.message}")
                finishDismiss()
            }
        }
    }

    LaunchedEffect(dismissing, visualWorkActive, suppressContentForPip, reduceMotion) {
        if (dismissing && (!visualWorkActive || suppressContentForPip || reduceMotion)) finishDismiss()
    }
    DisposableEffect(sessionId) {
        onDispose {
            dismissJob?.cancel()
            particleView?.dispose()
            if (dismissing && miniPlayerManager.miniPlayerSessionId == sessionId && miniPlayerManager.isMiniMode) {
                miniPlayerManager.exitMiniMode(animate = false)
                miniPlayerManager.dismiss()
            }
        }
    }


    val shouldPollProgress = shouldPollMiniPlayerProgress(
        playerExists = player != null,
        hostLifecycleStarted = hostLifecycleStarted && visualWorkActive && !suppressContentForPip && !dismissing && !isStashed,
        isMiniMode = miniPlayerManager.isMiniMode,
        isActive = miniPlayerManager.isActive,
        isLiveMode = miniPlayerManager.isLiveMode  // 📺 直播不轮询进度
    )
    // 仅在小窗真实可用时轮询播放器状态，避免后台空转。
    LaunchedEffect(player, shouldPollProgress) {
        if (!shouldPollProgress) return@LaunchedEffect
        while (true) {
            val currentPlayer = player ?: break
            val currentIsPlaying = currentPlayer.isPlaying
            duration = currentPlayer.duration.coerceAtLeast(0L)
            val currentPosition = currentPlayer.currentPosition.coerceAtLeast(0L)
            currentPositionMs = currentPosition
            currentProgress = if (duration > 0L) (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
            delay(resolveMiniPlayerPollingIntervalMs(isPlaying = currentIsPlaying))
        }
    }

    // Any gesture/menu change cancels the old timer. Restart only after interaction ends.
    val autoHide = rememberPlayerControlsAutoHide(3_000L)
    val interactionBusy = isDraggingPosition || isResizing || moreExpanded
    LaunchedEffect(showControls, lastInteractionTime, interactionBusy, isStashed, hostLifecycleStarted, isPlaying, autoHide.timeoutMillis) {
        val timeout = autoHide.timeoutMillis ?: return@LaunchedEffect
        if (showControls && isPlaying && !interactionBusy && !isStashed && hostLifecycleStarted) {
            delay(timeout)
            if (autoHide.canHide()) showControls = false
        }
    }

    // 动画 - 只有在非拖动时才使用动画
    // 如果是 Stashed 状态，TargetX 应该在屏幕边缘外只露一点，或者贴在边缘
    val targetOffsetXProvider: () -> Float = {
        if (isStashed) {
            if (stashSide == com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.LEFT) {
                0f // 左侧贴边
            } else {
                // 右侧贴边
                with(density) { screenWidthPx - layoutPolicy.stashedWidthDp.dp.toPx() }
            }
        } else {
            offsetX
        }
    }
    val targetOffsetYProvider: () -> Float = { if (isStashed) stashedOffsetY else offsetY }

    fun clampCurrentOffset() {
        val clamped = resolveMiniPlayerOffsetAfterSizeChanged(
            offsetX = offsetX,
            offsetY = offsetY,
            screenWidthPx = screenWidthPx,
            screenHeightPx = screenHeightPx,
            miniPlayerWidthPx = miniPlayerWidthPx,
            miniPlayerHeightPx = miniPlayerHeightPx,
            outerPaddingPx = paddingPx,
            topInsetPx = dragTopInsetPx,
            bottomInsetPx = dragBottomInsetPx,
            hingeSafeRegions = miniPlayerHingeSafeRegions,
        )
        offsetX = clamped.x
        offsetY = clamped.y
    }

    LaunchedEffect(miniPlayerHingeSafeRegions) {
        if (miniPlayerHingeSafeRegions.size > 1 && !isDraggingPosition && !isStashed) {
            clampCurrentOffset()
        }
    }

    fun moveMiniPlayerBy(deltaX: Float, deltaY: Float) {
        val rawX = (rawDragOffsetX ?: offsetX) + deltaX
        rawDragOffsetX = rawX
        val maxBoundX = (screenWidthPx - miniPlayerWidthPx - paddingPx).coerceAtLeast(paddingPx)
        val nextSide = resolveMiniPlayerEdgeStashSide(
            rawX, paddingPx, maxBoundX,
            edgeStashThresholdPx, edgeStashSide,
        )
        if (nextSide != null && nextSide != edgeStashSide) stashHaptic(HapticType.LIGHT)
        edgeStashSide = nextSide
        val clamped = clampMiniPlayerOverlayOffset(
            offsetX = rawX,
            offsetY = offsetY + deltaY,
            screenWidthPx = screenWidthPx,
            screenHeightPx = screenHeightPx,
            miniPlayerWidthPx = miniPlayerWidthPx,
            miniPlayerHeightPx = miniPlayerHeightPx,
            outerPaddingPx = paddingPx,
            topInsetPx = dragTopInsetPx,
            bottomInsetPx = dragBottomInsetPx
        )
        offsetX = if (reduceMotion) {
            clamped.x
        } else {
            resolveMiniPlayerRubberBandOffsetX(
                rawOffsetX = rawX,
                minOffsetX = paddingPx,
                maxOffsetX = maxBoundX,
                maxOvershootPx = edgeRubberBandMaxPx,
            )
        }
        offsetY = clamped.y
    }

    // 2D 速度注入状态：声明须先于局部释放函数，Kotlin 局部函数不能前向引用局部 val。
    val offsetXAnimatable = remember { Animatable(targetOffsetXProvider()) }
    val offsetYAnimatable = remember { Animatable(targetOffsetYProvider()) }
    var pendingSnapVelocityX by remember { mutableFloatStateOf(0f) }
    var pendingSnapVelocityY by remember { mutableFloatStateOf(0f) }
    val dragVelocityTracker = remember { VelocityTracker() }
    val flingStashVelocityPxPerSec = with(density) { MINI_PLAYER_FLING_STASH_VELOCITY_DP_PER_SEC.dp.toPx() }

    fun stashMiniPlayer(side: com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition) {
        stashSide = side
        val stashHeightPx = with(density) { layoutPolicy.stashedHeightDp.dp.toPx() }
        val minY = paddingPx + dragTopInsetPx
        val maxY = (screenHeightPx - stashHeightPx - paddingPx - dragBottomInsetPx).coerceAtLeast(minY)
        stashedOffsetY = (offsetY + (miniPlayerHeightPx - stashHeightPx) / 2f).coerceIn(minY, maxY)
        rawDragOffsetX = null
        edgeStashSide = null
        isDraggingPosition = false
        showControls = false
        pendingSnapVelocityX = 0f
        pendingSnapVelocityY = 0f
        dragVelocityTracker.resetTracking()
        isStashed = true
    }

    fun beginPositionDrag() {
        rawDragOffsetX = offsetX
        edgeStashSide = null
        isDraggingPosition = true
        showControls = true
        lastInteractionTime = System.currentTimeMillis()
        dragVelocityTracker.resetTracking()
    }

    fun finishPositionDrag(cancelled: Boolean) {
        val currentSide = if (cancelled) null else edgeStashSide
        val releaseVelocity = if (cancelled) androidx.compose.ui.unit.Velocity.Zero else dragVelocityTracker.calculateVelocity()
        dragVelocityTracker.resetTracking()
        isDraggingPosition = false
        rawDragOffsetX = null
        edgeStashSide = null
        if (cancelled) {
            pendingSnapVelocityX = 0f
            pendingSnapVelocityY = 0f
            clampCurrentOffset()
        } else {
            val decision = resolveMiniPlayerReleaseTarget(
                offsetX = offsetX,
                offsetY = offsetY,
                velocityXPxPerSec = releaseVelocity.x,
                velocityYPxPerSec = releaseVelocity.y,
                screenWidthPx = screenWidthPx,
                screenHeightPx = screenHeightPx,
                miniPlayerWidthPx = miniPlayerWidthPx,
                miniPlayerHeightPx = miniPlayerHeightPx,
                outerPaddingPx = paddingPx,
                topInsetPx = dragTopInsetPx,
                bottomInsetPx = dragBottomInsetPx,
                edgeStashThresholdPx = edgeStashThresholdPx,
                flingStashVelocityPxPerSec = flingStashVelocityPxPerSec,
                currentEdgeStashSide = currentSide,
                hingeSafeRegions = miniPlayerHingeSafeRegions,
            )
            val stashTarget = decision.stashSide
            if (stashTarget != null) {
                if (currentSide == null) stashHaptic(HapticType.LIGHT)
                stashMiniPlayer(
                    if (stashTarget == MiniPlayerEdgeStashSide.LEFT) {
                        com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.LEFT
                    } else {
                        com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.RIGHT
                    },
                )
            } else {
                pendingSnapVelocityX = decision.initialVelocityX
                pendingSnapVelocityY = decision.initialVelocityY
                offsetX = decision.targetX
                offsetY = decision.targetY
                miniPlayerManager.lastMiniPlayerDockOnLeft =
                    decision.targetX + miniPlayerWidthPx * 0.5f < screenWidthPx * 0.5f
                miniPlayerManager.lastMiniPlayerVerticalFraction = resolveMiniPlayerVerticalFraction(
                    offsetY = decision.targetY,
                    screenHeightPx = screenHeightPx,
                    miniPlayerHeightPx = miniPlayerHeightPx,
                    outerPaddingPx = paddingPx,
                    topInsetPx = dragTopInsetPx,
                    bottomInsetPx = dragBottomInsetPx,
                )
            }
        }
        lastInteractionTime = System.currentTimeMillis()
    }

    // Pointer owners survive recomposition: geometry and navigation callbacks must stay current.
    val latestMoveMiniPlayer by rememberUpdatedState(::moveMiniPlayerBy)
    val latestBeginPositionDrag by rememberUpdatedState(::beginPositionDrag)
    val latestFinishPositionDrag by rememberUpdatedState(::finishPositionDrag)
    val latestClampMiniPlayer by rememberUpdatedState(::clampCurrentOffset)
    val fullscreenDisplay = com.android.purebilibili.core.util.LocalAppWindowAdaptiveInfo.current.displayContext
    val fullscreenOrientationPolicy = com.android.purebilibili.core.util.resolvePlayerWindowOrientationPolicy(fullscreenDisplay)
    val animateFullscreenExpansion = visualWorkActive && !reduceMotion && !suppressContentForPip &&
        configuration.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT &&
        !fullscreenDisplay.isInMultiWindowMode && !fullscreenOrientationPolicy.isTabletopPosture &&
        !fullscreenOrientationPolicy.usesInWindowFullscreen &&
        (android.os.Build.VERSION.SDK_INT < 36 ||
            fullscreenDisplay.smallestScreenWidthDp < com.android.purebilibili.core.util.LARGE_SCREEN_SMALLEST_WIDTH_DP)
    val onExpand by rememberUpdatedState(onExpandClick)
    val onOpenDetail by rememberUpdatedState(onOpenDetailClick)
    val latestExpandFullscreen by rememberUpdatedState<() -> Unit> {
        val view = playerViewRef[0]
        val bounds = cardCoordinates[0]?.takeIf { it.isAttached }?.boundsInWindow()
        val started = animateFullscreenExpansion && !miniPlayerManager.isLiveMode &&
            view != null && bounds != null && !bounds.isEmpty && miniPlayerMotion?.expandFullscreen(
                view = view,
                card = MiniPlayerMotionTarget(bounds, with(density) { shellVisual.cardCornerRadiusDp.dp.toPx() }),
                isCurrent = {
                    miniPlayerManager.isMiniMode && miniPlayerManager.miniPlayerSessionId == sessionId &&
                        view.player === miniPlayerManager.player && playerViewRef[0] === view
                },
                onExpand = { onExpand() },
            ) == true
        if (!started) onExpand()
    }
    val latestReturnToDetail by rememberUpdatedState<() -> Unit> {
        val bounds = cardCoordinates[0]?.takeIf { it.isAttached }?.boundsInWindow()
        val bvid = miniPlayerManager.currentBvid
        if (!miniPlayerManager.isLiveMode && !miniPlayerManager.isBangumiMode &&
            !bvid.isNullOrBlank() && bounds != null && !bounds.isEmpty
        ) {
            miniPlayerMotion?.recordDetailOpenAnchor(
                MiniPlayerSharedReturnAnchor(
                    bvid = bvid,
                    cid = miniPlayerManager.currentCid,
                    windowBounds = bounds,
                    cornerRadiusDp = shellVisual.cardCornerRadiusDp.toFloat(),
                )
            )
        }
        onOpenDetail()
    }

    LaunchedEffect(
        miniPlayerWidthPx,
        miniPlayerHeightPx,
        screenWidthPx,
        screenHeightPx
    ) {
        latestClampMiniPlayer()
        val minY = paddingPx + dragTopInsetPx
        val maxY = (screenHeightPx - with(density) { layoutPolicy.stashedHeightDp.dp.toPx() } - paddingPx - dragBottomInsetPx)
            .coerceAtLeast(minY)
        stashedOffsetY = stashedOffsetY.coerceIn(minY, maxY)
    }

    LaunchedEffect(
        isDraggingPosition,
        isResizing,
        isStashed,
        stashSide,
        screenWidthPx,
        layoutPolicy,
        reduceMotion,
    ) {
        snapshotFlow { targetOffsetXProvider() }
            .distinctUntilChanged()
            .collectLatest { target ->
                if (isDraggingPosition || isResizing || reduceMotion) {
                    offsetXAnimatable.snapTo(target)
                    pendingSnapVelocityX = 0f
                } else {
                    val initialVelocity = pendingSnapVelocityX
                    pendingSnapVelocityX = 0f
                    offsetXAnimatable.animateTo(
                        targetValue = target,
                        animationSpec = spring(
                            dampingRatio = if (isStashed) 0.86f else 0.84f,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        initialVelocity = initialVelocity,
                    )
                }
            }
    }
    LaunchedEffect(
        isDraggingPosition,
        isResizing,
        isStashed,
        reduceMotion,
    ) {
        snapshotFlow { targetOffsetYProvider() }
            .distinctUntilChanged()
            .collectLatest { target ->
                if (isDraggingPosition || isResizing || reduceMotion) {
                    offsetYAnimatable.snapTo(target)
                    pendingSnapVelocityY = 0f
                } else {
                    val initialVelocity = pendingSnapVelocityY
                    pendingSnapVelocityY = 0f
                    offsetYAnimatable.animateTo(
                        targetValue = target,
                        animationSpec = spring(
                            dampingRatio = if (isStashed) 0.86f else 0.84f,
                            stiffness = Spring.StiffnessMedium,
                        ),
                        initialVelocity = initialVelocity,
                    )
                }
            }
    }

    // 回报小窗真实窗口坐标，供 PIP sourceRectHint 做无缝过渡；使用 snapshotFlow 避免每帧重启协程与重组。
    LaunchedEffect(
        offsetXAnimatable,
        offsetYAnimatable,
        miniPlayerWidthPx,
        miniPlayerHeightPx,
        suppressContentForPip,
        isStashed,
    ) {
        if (suppressContentForPip || isStashed) {
            miniPlayerManager.miniPlayerSourceBoundsPx = null
            return@LaunchedEffect
        }
        snapshotFlow {
            offsetXAnimatable.value.roundToInt() to offsetYAnimatable.value.roundToInt()
        }.collect { (x, y) ->
            val windowBounds = cardCoordinates[0]?.takeIf { it.isAttached }?.boundsInWindow()
            miniPlayerManager.miniPlayerSourceBoundsPx = if (windowBounds != null && !windowBounds.isEmpty) {
                android.graphics.Rect(
                    windowBounds.left.roundToInt(),
                    windowBounds.top.roundToInt(),
                    windowBounds.right.roundToInt(),
                    windowBounds.bottom.roundToInt(),
                )
            } else {
                android.graphics.Rect(
                    x,
                    y,
                    (x + miniPlayerWidthPx).roundToInt(),
                    (y + miniPlayerHeightPx).roundToInt(),
                )
            }
        }
    }

    val visibilitySlideSpec: FiniteAnimationSpec<IntOffset> =
        iosMorphTween(MINI_PLAYER_VISIBILITY_DURATION_MILLIS)
    val visibilityFadeSpec: FiniteAnimationSpec<Float> =
        iosMorphTween(if (reduceMotion) 160 else MINI_PLAYER_VISIBILITY_DURATION_MILLIS)
    val enterTransition = if (enteredViaNavigationMorph || enteredViaSharedContainerLanding) {
        EnterTransition.None
    } else if (reduceMotion) {
        fadeIn(animationSpec = visibilityFadeSpec)
    } else {
        (when (cardPosition) {
            com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.LEFT ->
                slideInHorizontally(animationSpec = visibilitySlideSpec, initialOffsetX = { -it })
            com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.RIGHT ->
                slideInHorizontally(animationSpec = visibilitySlideSpec, initialOffsetX = { it })
            com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.MIDDLE ->
                slideInVertically(animationSpec = visibilitySlideSpec, initialOffsetY = { -it })
        }) + fadeIn(animationSpec = visibilityFadeSpec)
    }
    val exitTransition = if (!miniPlayerManager.shouldAnimateExit) {
        ExitTransition.None
    } else if (reduceMotion) {
        fadeOut(animationSpec = visibilityFadeSpec)
    } else {
        (when (cardPosition) {
            com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.LEFT ->
                slideOutHorizontally(animationSpec = visibilitySlideSpec, targetOffsetX = { -it })
            com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.RIGHT ->
                slideOutHorizontally(animationSpec = visibilitySlideSpec, targetOffsetX = { it })
            com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.MIDDLE ->
                slideOutVertically(animationSpec = visibilitySlideSpec, targetOffsetY = { -it })
        }) + fadeOut(animationSpec = visibilityFadeSpec)
    }

    AnimatedVisibility(
        visible = miniPlayerManager.isMiniMode && miniPlayerManager.isActive,
        enter = enterTransition,
        exit = exitTransition,
            modifier = modifier.zIndex(100f)
    ) {
        val haptic = rememberHapticFeedback()
        if (isDraggingPosition && !isStashed && !suppressContentForPip) {
            val previewHeightPx = with(density) { layoutPolicy.stashedHeightDp.dp.toPx() }
            val previewWidthPx = with(density) { layoutPolicy.stashedWidthDp.dp.toPx() }
            val previewMinY = paddingPx + dragTopInsetPx
            val previewMaxY = (screenHeightPx - previewHeightPx - paddingPx - dragBottomInsetPx).coerceAtLeast(previewMinY)
            val edgePreviewState by remember(
                screenWidthPx,
                miniPlayerWidthPx,
                paddingPx,
                edgeStashThresholdPx,
            ) {
                derivedStateOf {
                    val raw = rawDragOffsetX ?: return@derivedStateOf null
                    val side = when {
                        raw < paddingPx -> MiniPlayerEdgeStashSide.LEFT
                        raw > screenWidthPx - miniPlayerWidthPx - paddingPx -> MiniPlayerEdgeStashSide.RIGHT
                        else -> null
                    } ?: return@derivedStateOf null
                    val progress = when (side) {
                        MiniPlayerEdgeStashSide.LEFT -> (paddingPx - raw) / edgeStashThresholdPx
                        MiniPlayerEdgeStashSide.RIGHT -> (raw - (screenWidthPx - miniPlayerWidthPx - paddingPx)) / edgeStashThresholdPx
                    }.coerceIn(0f, 1f)
                    if (progress > 0.1f) side to progress else null
                }
            }
            edgePreviewState?.let { (previewSide, previewProgress) ->
                MiniPlayerEdgeStashPreview(
                    side = previewSide,
                    progress = previewProgress,
                    armed = edgeStashSide != null,
                    isPlaying = isPlaying,
                    reduceMotion = reduceMotion,
                    accentColor = accentColor,
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                if (previewSide == MiniPlayerEdgeStashSide.LEFT) 0 else
                                    (screenWidthPx - previewWidthPx).roundToInt(),
                                (offsetY + (miniPlayerHeightPx - previewHeightPx) / 2f).coerceIn(previewMinY, previewMaxY).roundToInt(),
                            )
                        }
                        .size(layoutPolicy.stashedWidthDp.dp, layoutPolicy.stashedHeightDp.dp)
                        .zIndex(102f),
                )
            }
        }
        if (showStashHandle && !suppressContentForPip) {
            // [新增] 贴边隐藏的小胶囊视图
            StashedMiniPlayerView(
                modifier = Modifier
                    .offset { IntOffset(offsetXAnimatable.value.roundToInt(), offsetYAnimatable.value.roundToInt()) }
                    .zIndex(101f)
                    .graphicsLayer { alpha = ((stashProgress.value - 0.2f) / 0.6f).coerceIn(0f, 1f) },
                layoutPolicy = layoutPolicy,
                accentColor = accentColor,
                isPlaying = isPlaying,
                reduceMotion = reduceMotion,
                side = stashSide,
                onUnstash = {
                    haptic(HapticType.LIGHT)
                    isStashed = false
                    // 恢复时，X 坐标应该弹回正常位置
                    offsetX = if (stashSide == com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.LEFT) {
                        paddingPx
                    } else {
                        screenWidthPx - miniPlayerWidthPx - paddingPx
                    }
                    // Y 坐标保持同步
                    offsetY = stashedOffsetY - (miniPlayerHeightPx - with(density) { layoutPolicy.stashedHeightDp.dp.toPx() }) / 2f
                    showControls = true
                    lastInteractionTime = System.currentTimeMillis()
                    latestClampMiniPlayer()
                },
                onDrag = { deltaY ->
                    stashedOffsetY = (stashedOffsetY + deltaY).coerceIn(
                        paddingPx + dragTopInsetPx,
                        (screenHeightPx - with(density) { layoutPolicy.stashedHeightDp.dp.toPx() } - paddingPx - dragBottomInsetPx)
                            .coerceAtLeast(paddingPx + dragTopInsetPx)
                    )
                }
            )
        }
        if (suppressContentForPip) {
            // PIP 占位：保持组合与可见状态，不渲染视频 surface 和控件。
            Box(modifier = Modifier.fillMaxSize())
        } else if (showExpandedPlayer) {
            // 正常播放器视图
            val miniPlayerCornerRadius = shellVisual.cardCornerRadiusDp.dp
            val miniPlayerShape = RoundedCornerShape(miniPlayerCornerRadius)
            val borderWidth by animateDpAsState(
                targetValue = if (isResizing) 1.5.dp else 0.8.dp,
                animationSpec = if (reduceMotion) snap() else tween(160),
                label = "miniPlayerBorderWidth",
            )
            val borderColor by animateColorAsState(
                targetValue = if (isResizing) accentColor.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f),
                animationSpec = if (reduceMotion) snap() else tween(160),
                label = "miniPlayerBorderColor",
            )
            AppCard(
                modifier = Modifier
                    .then(autoHide.focusModifier)
                    .offset { IntOffset(offsetXAnimatable.value.roundToInt(), offsetYAnimatable.value.roundToInt()) }
                    .width(miniPlayerWidth)
                    .height(miniPlayerHeight)
                    .onVisibilityChanged(minFractionVisible = 0f) { miniPlayerInViewport = it }
                    .onGloballyPositioned { coordinates ->
                        cardCoordinates[0] = coordinates
                        val bounds = coordinates.boundsInWindow()
                        if (!bounds.isEmpty && !suppressContentForPip && !isStashed) {
                            miniPlayerManager.miniPlayerSourceBoundsPx = android.graphics.Rect(
                                bounds.left.roundToInt(),
                                bounds.top.roundToInt(),
                                bounds.right.roundToInt(),
                                bounds.bottom.roundToInt(),
                            )
                        }
                        if (navigationHandoff != null) {
                            if (!bounds.isEmpty) navigationHandoff.target = MiniPlayerMotionTarget(
                                bounds = bounds,
                                cornerRadiusPx = with(density) { miniPlayerCornerRadius.toPx() },
                            )
                        }
                    }
                    .graphicsLayer {
                        val progress = stashProgress.value
                        val liftScale = (1f + (dragScale.value - 1f) * (1f - progress)) * landingBounceScale.value
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = (1f + (layoutPolicy.stashedWidthDp / animatedMiniPlayerWidthDp - 1f) * progress) * liftScale
                        scaleY = (1f + (layoutPolicy.stashedHeightDp / animatedMiniPlayerHeightDp - 1f) * progress) * liftScale
                        translationX = -size.width * (liftScale - 1f) * 0.5f
                        translationY = -size.height * (liftScale - 1f) * 0.5f
                        alpha = if (contentHidden || awaitingMorphLanding) {
                            0f
                        } else {
                            ((1f - progress * 1.25f) * sharedLandingAlpha.value).coerceIn(0f, 1f)
                        }
                    }
                    .shadow(
                        shellVisual.cardShadowDp.dp,
                        miniPlayerShape,
                    )
                    .then(
                        if (shellVisual.cardElevationDp > 0) {
                            // MD3 keeps its existing card elevation; the MIUIX policy resolves to 0.
                            Modifier.shadow(shellVisual.cardElevationDp.dp, miniPlayerShape)
                        } else {
                            Modifier
                        },
                    )
                    .pointerInput(resizeBounds, isStashed, dismissing) {
                        if (isStashed || dismissing) return@pointerInput
                        awaitEachGesture {
                            var isPinching = false
                            try {
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val activePointers = event.changes.filter { it.pressed }
                                    if (activePointers.size >= 2) {
                                        isPinching = true
                                        isResizing = true
                                        showControls = true
                                        val zoom = event.calculateZoom()
                                        if (zoom != 1f) {
                                            val oldDims = layoutPolicy.dimensionsForWindow(
                                                videoAspectRatio = miniPlayerManager.videoAspectRatio,
                                                widthDp = miniPlayerWidthDp,
                                                screenWidthDp = configuration.screenWidthDp,
                                                screenHeightDp = configuration.screenHeightDp,
                                            )
                                            val nextWidthDp = (miniPlayerWidthDp * zoom).coerceIn(
                                                resizeBounds.minWidthDp,
                                                resizeBounds.maxWidthDp
                                            )
                                            if (nextWidthDp != miniPlayerWidthDp) {
                                                val newDims = layoutPolicy.dimensionsForWindow(
                                                    videoAspectRatio = miniPlayerManager.videoAspectRatio,
                                                    widthDp = nextWidthDp,
                                                    screenWidthDp = configuration.screenWidthDp,
                                                    screenHeightDp = configuration.screenHeightDp,
                                                )
                                                val centered = resolveMiniPlayerCenteredResizeOffset(
                                                    offsetX = offsetX,
                                                    offsetY = offsetY,
                                                    oldWidthPx = with(density) { oldDims.widthDp.dp.toPx() },
                                                    oldHeightPx = with(density) { oldDims.heightDp.dp.toPx() },
                                                    newWidthPx = with(density) { newDims.widthDp.dp.toPx() },
                                                    newHeightPx = with(density) { newDims.heightDp.dp.toPx() },
                                                    screenWidthPx = screenWidthPx,
                                                    screenHeightPx = screenHeightPx,
                                                    outerPaddingPx = paddingPx,
                                                    topInsetPx = dragTopInsetPx,
                                                    bottomInsetPx = dragBottomInsetPx,
                                                    hingeSafeRegions = miniPlayerHingeSafeRegions,
                                                )
                                                miniPlayerWidthDp = nextWidthDp
                                                offsetX = centered.x
                                                offsetY = centered.y
                                            }
                                        }
                                        event.changes.forEach { it.consume() }
                                    } else if (isPinching) {
                                        // 抬指释放阶段也一并消费，防止松手事件漏传给单击/双击手势。
                                        event.changes.forEach { it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })

                            } finally {
                                if (isPinching) {
                                    isResizing = false
                                    miniPlayerManager.lastMiniPlayerWidthDp = miniPlayerWidthDp
                                    latestClampMiniPlayer()
                                    lastInteractionTime = System.currentTimeMillis()
                                }
                            }
                        }
                    }
                    .border(
                        width = borderWidth,
                        color = borderColor,
                        shape = miniPlayerShape,
                    ),
                shape = AppCardShape.Uniform(miniPlayerCornerRadius),
                colors = AppCardDefaults.colors(containerColor = Color.Black),
            ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 空白画面统一用于移动，进度由独立按钮控制，避免横拖误跳播。
                    .pointerInput(isStashed, dismissing) {
                        if (isStashed || dismissing) return@pointerInput
                        var cumulativeDragX = 0f
                        var cumulativeDragY = 0f
                        detectDragGestures(
                            onDragStart = {
                                cumulativeDragX = 0f
                                cumulativeDragY = 0f
                                latestBeginPositionDrag()
                            },
                            onDragEnd = { latestFinishPositionDrag(false) },
                            onDragCancel = { latestFinishPositionDrag(true) },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                // 小窗自身随手指实时平移，必须用累计增量而非随容器移动的局部坐标计算甩动速度。
                                cumulativeDragX += dragAmount.x
                                cumulativeDragY += dragAmount.y
                                dragVelocityTracker.addPosition(
                                    change.uptimeMillis,
                                    Offset(cumulativeDragX, cumulativeDragY),
                                )
                                latestMoveMiniPlayer(dragAmount.x, dragAmount.y)
                            }
                        )
                    }
                    .pointerInput(isStashed, dismissing) {
                        if (isStashed || dismissing) return@pointerInput
                        detectTapGestures(
                            onTap = {
                                showControls = !showControls
                                if (showControls) {
                                    lastInteractionTime = System.currentTimeMillis()
                                }
                            },
                            onDoubleTap = { latestReturnToDetail() }
                        )
                    }
            ) {
                // 首帧封面底图：在 PlayerView 刚挂载或切 Surface 的 1~2 帧内承接视觉，避免露出黑框。
                val miniCoverUrl = miniPlayerManager.currentCover
                if (miniCoverUrl.isNotBlank() && !awaitingMorphLanding) {
                    com.android.purebilibili.core.ui.components.PageAwareAsyncImage(
                        model = com.android.purebilibili.core.util.FormatUtils.fixImageUrl(miniCoverUrl),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(miniPlayerShape),
                    )
                }

                // 视频画面（共享容器或导航 Morph 落地前延迟挂载，避免提前抢走正在缩拢的详情页 Surface）
                player?.takeUnless { awaitingMorphLanding || awaitingSharedContainerLanding }?.let { exoPlayer ->
                    val useTextureSurface = com.android.purebilibili.feature.video.ui.components.rememberCompatibleVideoTextureSurface(
                        exoPlayer, miniPlayerManager.cachedUiState?.currentQuality ?: 0,
                    )
                    key(exoPlayer, useTextureSurface) {
                    AndroidView(
                        factory = { ctx ->
                            com.android.purebilibili.feature.video.ui.components.createVideoPlayerView(ctx, useTextureSurface).apply {
                                playerViewRef[0] = this
                                landingCover?.observeFirstFrame()
                                this.player = exoPlayer
                                useController = false
                                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                                if (exoPlayer.playWhenReady && !exoPlayer.isPlaying &&
                                    exoPlayer.playbackState == Player.STATE_READY
                                ) {
                                    exoPlayer.play()
                                }
                            }
                        },
                        update = { view -> view.player = exoPlayer },
                        onRelease = { view ->
                            if (playerViewRef[0] === view) playerViewRef[0] = null
                            view.player = null
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(shellVisual.cardCornerRadiusDp.dp))
                    )
                    }
                }

                if (landingCover?.landed == true) {
                    Image(
                        bitmap = landingCover.image,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                            .clip(miniPlayerShape)
                            .graphicsLayer { alpha = landingCoverAlpha?.value ?: 1f }
                            .onGloballyPositioned { landingCover.destinationCoverLaidOut = true },
                    )
                }

                player?.let { currentPlayer ->
                    // 退出小窗/落地过渡期间不再叠一层缓冲动画，避免详情页起播前先闪一个小圈。
                    if (miniPlayerManager.isMiniMode && miniPlayerManager.isActive &&
                        visualWorkActive && miniPlayerInViewport && !contentHidden &&
                        !awaitingMorphLanding && !awaitingSharedContainerLanding &&
                        !isStashed && !dismissing && !suppressContentForPip && landingCover == null
                    ) {
                        PlayerBufferingIndicator(player = currentPlayer, modifier = Modifier.align(Alignment.Center))
                    }
                }

                // 控件直接叠在视频上；展开时叠加轻度暗角提升亮色画面上的对比度。
                val chromeFadeEnter = if (reduceMotion) EnterTransition.None else fadeIn(tween(180))
                val chromeFadeExit = if (reduceMotion) ExitTransition.None else fadeOut(tween(150))
                androidx.compose.animation.AnimatedVisibility(
                    visible = chrome.showHeaderChrome,
                    enter = chromeFadeEnter,
                    exit = chromeFadeExit,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.24f)),
                    )
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = chrome.showHeaderChrome,
                    enter = chromeFadeEnter,
                    exit = chromeFadeExit,
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .align(Alignment.TopCenter)
                                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.56f), Color.Transparent)))
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (controlLayout.showCloseButton) {
                                MiniPlayerCircleControlButton(
                                    onClick = { dismissMiniPlayer(fromCloseButton = true) },
                                    modifier = Modifier.onGloballyPositioned { closeCoordinates[0] = it },
                                    touchSize = 40.dp,
                                    badgeSize = 30.dp,
                                ) {
                                    AppIcon(clearIcon, stringResource(R.string.w9v_mini_close), tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            if (chrome.showCenterControls && controlLayout.showHeaderTransport) {
                                MiniPlayerCircleControlButton(
                                    onClick = ::toggleMiniPlayback,
                                    touchSize = 40.dp,
                                    badgeSize = 30.dp,
                                ) {
                                    com.android.purebilibili.core.ui.components.AppMorphingPlayPauseIcon(
                                        isPlaying = isPlaying,
                                        contentDescription = stringResource(if (isPlaying) R.string.w9v_pause else R.string.w9v_play),
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier.size(40.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                com.android.purebilibili.core.ui.components.AppGlassMenuAnchor(
                                    onOpen = {
                                        lastInteractionTime = System.currentTimeMillis()
                                        moreExpanded = true
                                    },
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.36f))
                                            .appDirectionalHairlineBorder(CircleShape, darkTheme = true)
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = stringResource(R.string.w9v_mini_more),
                                                onClick = {
                                                    lastInteractionTime = System.currentTimeMillis()
                                                    moreExpanded = true
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        AppIcon(
                                            Icons.Outlined.MoreVert,
                                            stringResource(R.string.w9v_mini_more),
                                            tint = Color.White,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                    AppDropdownMenu(expanded = moreExpanded, onDismissRequest = {
                                        moreExpanded = false
                                        lastInteractionTime = System.currentTimeMillis()
                                    }) {
                                        if (!controlLayout.showCloseButton) {
                                            AppDropdownMenuItem(text = { AppText(stringResource(R.string.w9v_mini_close)) }, onClick = {
                                                moreExpanded = false
                                                dismissMiniPlayer()
                                            })
                                        }
                                        if (!controlLayout.showBottomTransport && !controlLayout.showHeaderTransport) {
                                            AppDropdownMenuItem(text = { AppText(stringResource(if (isPlaying) R.string.w9v_pause else R.string.w9v_play)) }, onClick = {
                                                moreExpanded = false
                                                toggleMiniPlayback()
                                            })
                                        }
                                        if (!controlLayout.showExpandButton) {
                                            AppDropdownMenuItem(text = { AppText(stringResource(R.string.w9v_mini_return_detail)) }, onClick = {
                                                moreExpanded = false
                                                latestReturnToDetail()
                                            })
                                        }
                                        if (!miniPlayerManager.isLiveMode) {
                                            AppDropdownMenuItem(text = { AppText(stringResource(R.string.preview_fullscreen_play)) }, onClick = {
                                                moreExpanded = false
                                                latestExpandFullscreen()
                                            })
                                        }
                                        AppDropdownMenuItem(text = { AppText(stringResource(R.string.w9v_mini_reset_size)) }, onClick = {
                                            moreExpanded = false
                                            miniPlayerWidthDp = layoutPolicy.miniPlayerWidthDp.toFloat()
                                                .coerceIn(resizeBounds.minWidthDp, resizeBounds.maxWidthDp)
                                            miniPlayerManager.lastMiniPlayerWidthDp = miniPlayerWidthDp
                                            lastInteractionTime = System.currentTimeMillis()
                                        })
                                        AppDropdownMenuItem(text = { AppText(stringResource(R.string.w9v_mini_stash_edge)) }, onClick = {
                                            moreExpanded = false
                                            stashMiniPlayer(if (offsetX + miniPlayerWidthPx / 2 < screenWidthPx / 2) {
                                                com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.LEFT
                                            } else com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.RIGHT)
                                        })
                                        if (onPictureInPictureClick != null) {
                                            AppDropdownMenuItem(text = { AppText(stringResource(R.string.w9v_mini_system_pip)) }, onClick = {
                                                moreExpanded = false
                                                onPictureInPictureClick()
                                            })
                                        }
                                    }
                                }
                            }
                            if (controlLayout.showExpandButton) {
                                MiniPlayerCircleControlButton(
                                    onClick = { latestReturnToDetail() },
                                    touchSize = 40.dp,
                                    badgeSize = 30.dp,
                                ) {
                                    AppIcon(Icons.Outlined.OpenInFull, stringResource(R.string.w9v_mini_return_detail), tint = Color.White, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    }
                }

                // 控制层 - 播放按钮等（居中播放控件 + 底部渐变与时间角标）
                androidx.compose.animation.AnimatedVisibility(
                    visible = chrome.showCenterControls && controlLayout.showBottomTransport,
                    enter = chromeFadeEnter,
                    exit = chromeFadeExit,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // 底部渐变
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(layoutPolicy.controlsGradientHeightDp.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.64f))
                                    )
                                )
                        )

                        // 居中主播控区；左右 10s 按钮与主播放键均配暗色圆底，保证亮色视频背景下清晰可读。
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (controlLayout.showSeekButtons) {
                                MiniPlayerCircleControlButton(
                                    onClick = {
                                        lastInteractionTime = System.currentTimeMillis()
                                        player?.let { seekPlayerFromUserAction(it, (it.currentPosition - 10_000L).coerceAtLeast(0L)) }
                                        seekFeedbackSeconds = if (seekFeedbackSeconds < 0) seekFeedbackSeconds - 10 else -10
                                        seekFeedbackToken++
                                    },
                                    touchSize = 44.dp,
                                    badgeSize = 34.dp,
                                    containerAlpha = 0.38f,
                                ) {
                                    AppIcon(Icons.Filled.Replay10, stringResource(R.string.w9v_mini_back_10s), tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                            MiniPlayerCircleControlButton(
                                onClick = ::toggleMiniPlayback,
                                touchSize = 46.dp,
                                badgeSize = 44.dp,
                                containerAlpha = 0.48f,
                            ) {
                                com.android.purebilibili.core.ui.components.AppMorphingPlayPauseIcon(
                                    isPlaying = isPlaying,
                                    contentDescription = stringResource(if (isPlaying) R.string.w9v_pause else R.string.w9v_play),
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            if (controlLayout.showSeekButtons) {
                                MiniPlayerCircleControlButton(
                                    onClick = {
                                        lastInteractionTime = System.currentTimeMillis()
                                        player?.let { seekPlayerFromUserAction(it, (it.currentPosition + 10_000L).coerceAtMost(duration)) }
                                        seekFeedbackSeconds = if (seekFeedbackSeconds > 0) seekFeedbackSeconds + 10 else 10
                                        seekFeedbackToken++
                                    },
                                    touchSize = 44.dp,
                                    badgeSize = 34.dp,
                                    containerAlpha = 0.38f,
                                ) {
                                    AppIcon(Icons.Filled.Forward10, stringResource(R.string.w9v_mini_forward_10s), tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                        }

                        val progressBarBottomInsetDp = 5
                        val badgeBottomPaddingDp = if (miniPlayerManager.isLiveMode) {
                            8
                        } else {
                            progressBarBottomInsetDp + layoutPolicy.progressBarHeightDp + 5
                        }
                        if (miniPlayerWidthDpEffective >= 184f) {
                            MiniPlayerTimeBadge(
                                isLiveMode = miniPlayerManager.isLiveMode,
                                positionMsProvider = { currentPositionMs },
                                durationMsProvider = { duration },
                                accentColor = accentColor,
                                bottomPaddingDp = badgeBottomPaddingDp,
                                modifier = Modifier.align(Alignment.BottomStart),
                            )
                        }
                    }
                }


                val progressBarBottomInsetDp = 5
                val progressBarHorizontalInsetDp = 10
                val seekBadgeBottomPaddingDp = if (miniPlayerManager.isLiveMode) {
                    8
                } else {
                    progressBarBottomInsetDp + layoutPolicy.progressBarHeightDp + 5
                }
                MiniPlayerSeekFeedbackBadge(
                    seekDeltaSeconds = seekFeedbackSeconds,
                    bottomPaddingDp = seekBadgeBottomPaddingDp,
                    horizontalInsetDp = progressBarHorizontalInsetDp,
                    cornerRadiusDp = shellVisual.seekHintCornerRadiusDp,
                    reduceMotion = reduceMotion,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )

                // 进度条 - 仅视频模式显示（直播没有进度）
                if (!miniPlayerManager.isLiveMode && chrome.showProgressBar) {
                    val progressBarHeight by animateDpAsState(
                        targetValue = if (chrome.showCenterControls) {
                            (layoutPolicy.progressBarHeightDp + 1).dp
                        } else {
                            layoutPolicy.progressBarHeightDp.dp
                        },
                        animationSpec = if (reduceMotion) snap() else tween(160),
                        label = "miniPlayerProgressHeight",
                    )
                    AppLinearProgressIndicator(
                        progress = { currentProgress },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = progressBarHorizontalInsetDp.dp)
                            .padding(bottom = progressBarBottomInsetDp.dp)
                            .fillMaxWidth()
                            .height(progressBarHeight)
                            .alpha(chrome.progressBarAlpha)
                            .clip(CircleShape),
                        color = accentColor,
                        trackColor = Color.White.copy(alpha = 0.28f)
                    )
                }


            }
        }
    }
}
}

/** Non-interactive edge preview shares the collapsed handle's silhouette. */
@Composable
private fun MiniPlayerEdgeStashPreview(
    side: MiniPlayerEdgeStashSide,
    progress: Float,
    armed: Boolean,
    isPlaying: Boolean,
    reduceMotion: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val left = side == MiniPlayerEdgeStashSide.LEFT
    Box(modifier.graphicsLayer {
        alpha = 0.3f + 0.7f * progress
        scaleX = 0.88f + 0.12f * progress
        scaleY = 0.88f + 0.12f * progress
        transformOrigin = TransformOrigin(if (left) 0f else 1f, 0.5f)
    }) {
        MiniPlayerEdgeHandle(
            left = left,
            highlighted = armed,
            isPlaying = isPlaying,
            accentColor = accentColor,
            modifier = Modifier.fillMaxSize(),
        )
        AnimatedVisibility(
            visible = armed,
            enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.9f),
            exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(110)) + scaleOut(tween(110), targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = if (left) 48.dp else (-96).dp)
                // 提示框独立测量，不受侧边拉手的窄宽度约束。
                .wrapContentSize(Alignment.CenterStart, unbounded = true)
                .width(88.dp),
        ) {
            AppSurface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.78f),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AppText(
                        text = stringResource(R.string.w9v_release_to_hide),
                        color = Color.White,
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * [新增] 贴边隐藏的小胶囊视图
 */
@Composable
private fun StashedMiniPlayerView(
    modifier: Modifier,
    layoutPolicy: MiniPlayerOverlayLayoutPolicy,
    accentColor: Color,
    isPlaying: Boolean,
    reduceMotion: Boolean,
    side: com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition,
    onUnstash: () -> Unit,
    onDrag: (Float) -> Unit
) {
    val latestOnDrag by rememberUpdatedState(onDrag)
    val latestOnUnstash by rememberUpdatedState(onUnstash)
    val isLeft = side == com.android.purebilibili.core.util.CardPositionManager.CardHorizontalPosition.LEFT
    val density = LocalDensity.current
    val pullUnstashThresholdPx = with(density) { 28.dp.toPx() }
    val maxPullPreviewPx = with(density) { 10.dp.toPx() }
    var rawPullProgress by remember(isLeft) { mutableFloatStateOf(0f) }
    val animatedPullProgress by animateFloatAsState(
        targetValue = rawPullProgress,
        animationSpec = if (reduceMotion || rawPullProgress > 0f) {
            snap()
        } else {
            spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)
        },
        label = "miniPlayerStashPull",
    )
    val restoreMiniLabel = stringResource(R.string.w9v_mini_restore)
    val restoreMiniDesc = stringResource(R.string.w9v_mini_restore_desc)
    Box(
        modifier = modifier
            .width(layoutPolicy.stashedWidthDp.dp)
            .height(layoutPolicy.stashedHeightDp.dp)
            .graphicsLayer {
                val p = animatedPullProgress
                translationX = (if (isLeft) 1f else -1f) * maxPullPreviewPx * p
                val s = 1f + 0.08f * p
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(if (isLeft) 0f else 1f, 0.5f)
            }
            .pointerInput(isLeft) {
                var accumulatedPullX = 0f
                var unstashedByPull = false
                detectDragGestures(
                    onDragStart = {
                        accumulatedPullX = 0f
                        rawPullProgress = 0f
                        unstashedByPull = false
                    },
                    onDragEnd = {
                        accumulatedPullX = 0f
                        rawPullProgress = 0f
                        unstashedByPull = false
                    },
                    onDragCancel = {
                        accumulatedPullX = 0f
                        rawPullProgress = 0f
                        unstashedByPull = false
                    },
                ) { change, dragAmount ->
                    change.consume()
                    if (unstashedByPull) return@detectDragGestures
                    val outwardDelta = if (isLeft) dragAmount.x else -dragAmount.x
                    accumulatedPullX = (accumulatedPullX + outwardDelta).coerceAtLeast(0f)
                    rawPullProgress = (accumulatedPullX / pullUnstashThresholdPx).coerceIn(0f, 1f)
                    if (accumulatedPullX >= pullUnstashThresholdPx) {
                        unstashedByPull = true
                        rawPullProgress = 0f
                        latestOnUnstash()
                    } else {
                        latestOnDrag(dragAmount.y)
                    }
                }
            }
            .clickable(role = Role.Button, onClickLabel = restoreMiniLabel, onClick = onUnstash)
            .semantics { contentDescription = restoreMiniDesc },
    ) {
        MiniPlayerEdgeHandle(
            left = isLeft,
            highlighted = animatedPullProgress > 0.35f,
            isPlaying = isPlaying,
            accentColor = accentColor,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/** Visible strip is narrower than its touch region and continues beyond the physical screen edge. */
@Composable
private fun MiniPlayerEdgeHandle(
    left: Boolean,
    highlighted: Boolean,
    isPlaying: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val outline = AppSurfaceTokens.onSurface().copy(alpha = if (highlighted) 0.28f else 0.14f)
    val gripColor = if (highlighted) accentColor else AppSurfaceTokens.onSurfaceSecondary()
    val statusDotColor = if (isPlaying) accentColor else AppSurfaceTokens.onSurfaceSecondary().copy(alpha = 0.45f)
    Box(modifier) {
        AppSurface(
            modifier = Modifier
                .align(if (left) Alignment.CenterStart else Alignment.CenterEnd)
                .offset(x = if (left) (-8).dp else 8.dp)
                .size(width = 24.dp, height = 48.dp),
            shape = RoundedCornerShape(14.dp),
            color = AppSurfaceTokens.surfaceContainerHigh().copy(alpha = 0.96f),
            border = BorderStroke(0.8.dp, outline),
            shadowElevation = 3.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = if (left) 6.dp else 0.dp, end = if (left) 0.dp else 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            ) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(statusDotColor),
                )
                AppIcon(
                    imageVector = if (left) Icons.Filled.ChevronRight else Icons.Filled.ChevronLeft,
                    contentDescription = null,
                    tint = gripColor.copy(alpha = 0.9f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun MiniPlayerCircleControlButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    touchSize: androidx.compose.ui.unit.Dp = 40.dp,
    badgeSize: androidx.compose.ui.unit.Dp = 30.dp,
    containerAlpha: Float = 0.36f,
    content: @Composable BoxScope.() -> Unit,
) {
    AppIconButton(
        onClick = onClick,
        modifier = modifier.size(touchSize),
    ) {
        Box(
            modifier = Modifier
                .size(badgeSize)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = containerAlpha))
                .appDirectionalHairlineBorder(CircleShape, darkTheme = true),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

@Composable
private fun MiniPlayerSeekFeedbackBadge(
    seekDeltaSeconds: Int,
    bottomPaddingDp: Int,
    horizontalInsetDp: Int,
    cornerRadiusDp: Int,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = seekDeltaSeconds != 0,
        enter = if (reduceMotion) EnterTransition.None else fadeIn(tween(120)) + scaleIn(tween(120), initialScale = 0.92f),
        exit = if (reduceMotion) ExitTransition.None else fadeOut(tween(160)),
        modifier = modifier.padding(end = horizontalInsetDp.dp, bottom = bottomPaddingDp.dp),
    ) {
        val label = if (seekDeltaSeconds > 0) "+${seekDeltaSeconds}s" else "${seekDeltaSeconds}s"
        AppSurface(
            shape = RoundedCornerShape(999.dp),
            color = Color.Black.copy(alpha = 0.62f),
            border = BorderStroke(0.6.dp, Color.White.copy(alpha = 0.16f)),
        ) {
            AppText(
                text = label,
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
            )
        }
    }
}

@Composable
private fun MiniPlayerTimeBadge(
    isLiveMode: Boolean,
    positionMsProvider: () -> Long,
    durationMsProvider: () -> Long,
    accentColor: Color,
    bottomPaddingDp: Int,
    modifier: Modifier = Modifier,
) {
    val badgeSeconds by remember(isLiveMode, positionMsProvider, durationMsProvider) {
        derivedStateOf {
            if (isLiveMode) null
            else {
                val durSec = durationMsProvider() / 1000L
                val posSec = positionMsProvider() / 1000L
                if (durSec > 0L) posSec to durSec else null
            }
        }
    }
    val badgeText = if (isLiveMode) {
        stringResource(R.string.w9v_live_now)
    } else {
        badgeSeconds?.let { (posSec, durSec) ->
            "${formatMiniTime(posSec * 1000L)} / ${formatMiniTime(durSec * 1000L)}"
        }
    } ?: return
    Row(
        modifier = modifier
            .padding(start = 10.dp, bottom = bottomPaddingDp.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = 0.52f))
            .appDirectionalHairlineBorder(RoundedCornerShape(999.dp), darkTheme = true)
            .padding(horizontal = 7.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (isLiveMode) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(accentColor),
            )
        }
        AppText(
            text = badgeText,
            color = Color.White.copy(alpha = 0.94f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun formatMiniTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format("%d:%02d", minutes, seconds)
}
