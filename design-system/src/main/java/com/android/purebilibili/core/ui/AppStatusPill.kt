package com.android.purebilibili.core.ui

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.android.purebilibili.core.theme.LocalAppUiStyle
import com.android.purebilibili.core.ui.blur.LocalChromeBackdropRecordingAllowed
import com.android.purebilibili.core.ui.blur.rememberChromeBackdropSource
import com.android.purebilibili.core.ui.components.AppIcon
import com.android.purebilibili.core.ui.components.AppText
import com.android.purebilibili.core.ui.liquidglass.primitives.GlassCapsuleShape
import com.android.purebilibili.core.ui.motion.AppMotionTokens
import com.android.purebilibili.core.ui.motion.rubberBandDistance
import top.yukonga.miuix.kmp.blur.Backdrop
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

enum class AppStatusPillKind {
    INFO,
    SUCCESS,
    WARNING,
    ERROR,
    LOADING,
    LIKED,
    UNLIKED,
    DISLIKED,
    UNDISLIKED,
}

data class AppStatusPillAction(
    val label: String,
    val onClick: () -> Unit,
)

data class AppStatusPillEvent(
    val id: Long,
    val message: String,
    val kind: AppStatusPillKind = AppStatusPillKind.INFO,
    val action: AppStatusPillAction? = null,
    val durationMs: Long = resolveDefaultStatusPillDurationMs(kind, action != null),
    val replaceKey: String? = null,
)

fun resolveDefaultStatusPillDurationMs(
    kind: AppStatusPillKind,
    hasAction: Boolean,
): Long = when {
    kind == AppStatusPillKind.LOADING -> 0L
    hasAction -> 3_600L
    kind == AppStatusPillKind.ERROR || kind == AppStatusPillKind.WARNING -> 2_600L
    else -> 1_900L
}

fun shouldDismissStatusPillOnSwipeUp(
    dragOffsetYPx: Float,
    velocityYPxPerSec: Float,
    dismissThresholdPx: Float,
): Boolean {
    if (!dragOffsetYPx.isFinite() || !velocityYPxPerSec.isFinite() || dismissThresholdPx <= 0f) return false
    return dragOffsetYPx <= -dismissThresholdPx || (dragOffsetYPx < -6f && velocityYPxPerSec <= -650f)
}

/** 剥离文案开头与胶囊图标重复的状态符号前缀（如 "✓ "、"✅ "、"❌ "、"⚠ "），避免出现双对勾。 */
fun stripLeadingStatusPillSymbol(message: String): String {
    val trimmed = message.trim()
    if (trimmed.isEmpty()) return trimmed
    var index = 0
    while (index < trimmed.length) {
        val ch = trimmed[index]
        val isStatusSymbol = ch == '✓' || ch == '✔' || ch == '✅' || ch == '☑' ||
            ch == '✗' || ch == '✘' || ch == '✕' || ch == '✖' || ch == '❌' ||
            ch == '⚠' || ch == 'ℹ' || ch == '\uFE0F' || ch == '\u200D'
        if (isStatusSymbol) {
            index += 1
        } else if (index > 0 && ch.isWhitespace()) {
            index += 1
        } else {
            break
        }
    }
    return trimmed.substring(index).trim().ifEmpty { trimmed }
}

/** 根据简中/繁中/英文短提示文案推断语义状态图标类型。 */
fun resolveStatusPillKindFromMessage(message: String): AppStatusPillKind {
    val text = message.trim()
    val lower = text.lowercase()
    return when {
        text.contains("取消点赞") || text.contains("取消點讚") || lower.contains("unliked") -> AppStatusPillKind.UNLIKED
        text.contains("取消点踩") || text.contains("取消點踩") || lower.contains("undisliked") -> AppStatusPillKind.UNDISLIKED
        text.contains("已点踩") || text.contains("已點踩") || lower.contains("disliked") -> AppStatusPillKind.DISLIKED
        text.contains("已点赞") || text.contains("已按讚") || lower.contains("liked") -> AppStatusPillKind.LIKED
        text.startsWith("✗") || text.startsWith("✘") || text.startsWith("✕") || text.startsWith("❌") ||
            text.contains("失败") || text.contains("失敗") || text.contains("错误") || text.contains("錯誤") ||
            text.contains("异常") || text.contains("異常") || text.contains("无法") || text.contains("無法") ||
            text.contains("不支持") || text.contains("不支援") || text.contains("无效") || text.contains("無效") ||
            lower.contains("failed") || lower.contains("error") || lower.contains("unable") ||
            lower.contains("invalid") || lower.contains("unsupported") -> AppStatusPillKind.ERROR
        text.startsWith("⚠") ||
            text.contains("请先") || text.contains("請先") || text.contains("未登录") || text.contains("未登入") ||
            text.contains("未安装") || text.contains("未安裝") || text.contains("不能为空") || text.contains("不能為空") ||
            text.contains("没有可") || text.contains("沒有可") || text.contains("暂停") || text.contains("暫停") ||
            text.contains("受限") || text.contains("权限") || text.contains("權限") ||
            lower.contains("please ") || lower.contains("sign in") || lower.contains("log in") ||
            lower.contains("permission") || lower.contains("not installed") -> AppStatusPillKind.WARNING
        text.startsWith("✓") || text.startsWith("✔") || text.startsWith("✅") ||
            text.contains("成功") || text.contains("已复制") || text.contains("已複製") ||
            text.contains("已保存") || text.contains("已儲存") || text.contains("已加入") ||
            text.contains("已添加") || text.contains("已新增") || text.contains("已发送") || text.contains("已發送") ||
            text.contains("已傳送") || text.contains("已收藏") || text.contains("已开启") || text.contains("已開啟") ||
            text.contains("已关闭") || text.contains("已關閉") || text.contains("已清理") || text.contains("已完成") ||
            text.contains("已导出") || text.contains("已匯出") || text.contains("已恢复") || text.contains("已還原") ||
            text.contains("已切换") || text.contains("已切換") || text.contains("已点赞") || text.contains("已按讚") ||
            text.contains("已投币") || text.contains("已投幣") || text.contains("已三连") || text.contains("已三連") ||
            text.contains("已关注") || text.contains("已關注") || text.contains("已下载") || text.contains("已下載") ||
            text.contains("已删除") || text.contains("已刪除") || text.contains("已移除") ||
            text.contains("已屏蔽") || text.contains("已封鎖") || text.contains("已同步") ||
            text.contains("已重置") || text.contains("已重設") ||
            lower.contains("copied") || lower.contains("saved") || lower.contains("success") ||
            lower.contains("added") || lower.contains("removed") || lower.contains("deleted") ||
            lower.contains("sent") || lower.contains("synced") || lower.contains("restored") ||
            lower.contains("cleared") || lower.contains("exported") -> AppStatusPillKind.SUCCESS
        else -> AppStatusPillKind.INFO
    }
}

internal sealed interface AppStatusPillSignal {
    data class Show(val event: AppStatusPillEvent) : AppStatusPillSignal
    data class Dismiss(val expectedEventId: Long? = null) : AppStatusPillSignal
}

/**
 * 全局一次性状态胶囊事件总线：
 * - 单调递增 ID 避免重复消费，缓冲丢旧避免系统 Toast 排队滞后；
 * - 连续触发时原地平滑形变更新，支持撤销按钮与上滑物理甩走。
 */
object AppStatusPillBus {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val nextId = AtomicLong(1L)
    private val nextHostId = AtomicLong(1L)
    private val hostStackLock = Any()
    private val hostStack = ArrayList<Long>()
    private val _signals = MutableSharedFlow<AppStatusPillSignal>(
        replay = 0,
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    internal val signals: SharedFlow<AppStatusPillSignal> = _signals.asSharedFlow()

    val hasActiveHost: Boolean
        get() = synchronized(hostStackLock) { hostStack.isNotEmpty() }

    internal fun registerHost(): Long {
        val hostId = nextHostId.getAndIncrement()
        synchronized(hostStackLock) {
            hostStack.add(hostId)
        }
        return hostId
    }

    internal fun unregisterHost(hostId: Long) {
        synchronized(hostStackLock) {
            hostStack.remove(hostId)
        }
    }

    internal fun promoteHost(hostId: Long) {
        synchronized(hostStackLock) {
            if (hostStack.remove(hostId)) {
                hostStack.add(hostId)
            }
        }
    }

    internal fun isTopHost(hostId: Long): Boolean = synchronized(hostStackLock) {
        hostStack.lastOrNull() == hostId
    }

    /** 弹窗宿主在事件尚未展示完成时注销（如保存后关闭弹窗），将剩余时长无缝接力给下层活跃宿主。 */
    internal fun handoffToRemainingHost(event: AppStatusPillEvent): Boolean {
        if (!hasActiveHost) return false
        return _signals.tryEmit(AppStatusPillSignal.Show(event))
    }

    fun show(
        message: String,
        kind: AppStatusPillKind = AppStatusPillKind.INFO,
        action: AppStatusPillAction? = null,
        durationMs: Long = resolveDefaultStatusPillDurationMs(kind, action != null),
        replaceKey: String? = null,
    ) {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) return
        val displayMessage = stripLeadingStatusPillSymbol(trimmed)
        _signals.tryEmit(
            AppStatusPillSignal.Show(
                AppStatusPillEvent(
                    id = nextId.getAndIncrement(),
                    message = displayMessage,
                    kind = kind,
                    action = action,
                    durationMs = durationMs,
                    replaceKey = replaceKey,
                ),
            ),
        )
    }

    /** 根据提示文案自动推断语义图标（成功 / 错误 / 警告 / 信息），用于批量收口常规短提示。 */
    fun inferKind(message: String): AppStatusPillKind = resolveStatusPillKindFromMessage(message)

    /**
     * 前台有活跃 [AppStatusPillHost] 时走同窗灵动状态胶囊；
     * 后台、画中画、桌面组件或无宿主页面自动在主线程回退系统 Toast，确保提示不丢失。
     */
    fun showOrToast(
        context: Context?,
        @StringRes resId: Int,
        kind: AppStatusPillKind? = null,
        action: AppStatusPillAction? = null,
        longDuration: Boolean = false,
        replaceKey: String? = null,
        durationMs: Long = 0L,
    ) {
        val resolvedContext = context ?: return
        showOrToast(
            context = resolvedContext,
            message = resolvedContext.getString(resId),
            kind = kind,
            action = action,
            longDuration = longDuration,
            replaceKey = replaceKey,
            durationMs = durationMs,
        )
    }

    fun showOrToast(
        context: Context?,
        message: CharSequence?,
        kind: AppStatusPillKind? = null,
        action: AppStatusPillAction? = null,
        longDuration: Boolean = false,
        replaceKey: String? = null,
        durationMs: Long = 0L,
    ) {
        val text = message?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        if (hasActiveHost) {
            val resolvedKind = kind ?: inferKind(text)
            val baseDuration = durationMs.takeIf { it > 0L }
                ?: resolveDefaultStatusPillDurationMs(resolvedKind, hasAction = action != null)
            val effectiveDurationMs = if (longDuration) maxOf(baseDuration, 3_000L) else baseDuration
            show(
                message = text,
                kind = resolvedKind,
                action = action,
                durationMs = effectiveDurationMs,
                replaceKey = replaceKey,
            )
        } else if (context != null) {
            val appContext = context.applicationContext ?: context
            val duration = if (longDuration) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
            if (Looper.myLooper() == Looper.getMainLooper()) {
                Toast.makeText(appContext, text, duration).show()
            } else {
                mainHandler.post {
                    Toast.makeText(appContext, text, duration).show()
                }
            }
        }
    }

    fun success(
        message: String,
        action: AppStatusPillAction? = null,
        replaceKey: String? = null,
    ) = show(message = message, kind = AppStatusPillKind.SUCCESS, action = action, replaceKey = replaceKey)

    fun info(
        message: String,
        action: AppStatusPillAction? = null,
        replaceKey: String? = null,
    ) = show(message = message, kind = AppStatusPillKind.INFO, action = action, replaceKey = replaceKey)

    fun warning(
        message: String,
        replaceKey: String? = null,
    ) = show(message = message, kind = AppStatusPillKind.WARNING, replaceKey = replaceKey)

    fun error(
        message: String,
        replaceKey: String? = null,
    ) = show(message = message, kind = AppStatusPillKind.ERROR, replaceKey = replaceKey)

    fun loading(
        message: String,
        replaceKey: String? = null,
    ) = show(message = message, kind = AppStatusPillKind.LOADING, durationMs = 0L, replaceKey = replaceKey)

    fun dismiss(expectedEventId: Long? = null) {
        _signals.tryEmit(AppStatusPillSignal.Dismiss(expectedEventId))
    }
}

internal fun shouldDismissActiveStatusPill(
    activeEventId: Long?,
    expectedEventId: Long?,
): Boolean {
    if (activeEventId == null) return false
    return expectedEventId == null || activeEventId == expectedEventId
}

internal const val STATUS_PILL_HANDOFF_MIN_REMAINING_MS = 300L

internal fun resolveStatusPillHandoffEvent(
    activeEvent: AppStatusPillEvent?,
    shownAtElapsedMs: Long,
    nowElapsedMs: Long,
    minRemainingMs: Long = STATUS_PILL_HANDOFF_MIN_REMAINING_MS,
): AppStatusPillEvent? {
    val event = activeEvent ?: return null
    if (event.durationMs <= 0L) return event
    val elapsedMs = (nowElapsedMs - shownAtElapsedMs).coerceAtLeast(0L)
    val remainingMs = event.durationMs - elapsedMs
    return if (remainingMs >= minRemainingMs) event.copy(durationMs = remainingMs) else null
}

private class AppStatusPillHostState {
    var activeEvent by mutableStateOf<AppStatusPillEvent?>(null)
    var activeEventShownAtElapsedMs: Long = 0L
    val visibility = Animatable(0f, visibilityThreshold = 0.002f)
    val dragOffsetY = Animatable(0f, visibilityThreshold = 0.5f)
}

@Composable
private fun rememberAppStatusPillHostState(
    enabled: Boolean,
): AppStatusPillHostState {
    val lifecycleOwner = LocalLifecycleOwner.current
    val windowInfo = androidx.compose.ui.platform.LocalWindowInfo.current
    val effectiveEnabled = enabled && LocalAppThemeConfig.current.statusPillEnabled
    val latestUiStyle by rememberUpdatedState(LocalAppUiStyle.current)
    val latestReducedMotion by rememberUpdatedState(
        LocalSystemReduceMotion.current || !LocalComponentMotionEnabled.current,
    )
    val state = remember { AppStatusPillHostState() }
    var activeHostId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(activeHostId, windowInfo.isWindowFocused) {
        val hostId = activeHostId ?: return@LaunchedEffect
        if (windowInfo.isWindowFocused) {
            AppStatusPillBus.promoteHost(hostId)
        }
    }

    LaunchedEffect(lifecycleOwner, effectiveEnabled) {
        if (!effectiveEnabled) {
            state.activeEvent = null
            state.visibility.snapTo(0f)
            state.dragOffsetY.snapTo(0f)
            return@LaunchedEffect
        }
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val hostId = AppStatusPillBus.registerHost()
            activeHostId = hostId
            if (windowInfo.isWindowFocused) {
                AppStatusPillBus.promoteHost(hostId)
            }
            try {
                AppStatusPillBus.signals.collectLatest { signal ->
                    when (signal) {
                        is AppStatusPillSignal.Dismiss -> {
                            if (shouldDismissActiveStatusPill(state.activeEvent?.id, signal.expectedEventId)) {
                                if (latestReducedMotion) {
                                    state.visibility.snapTo(0f)
                                } else {
                                    state.visibility.animateTo(0f, AppMotionTokens.resolveEffectsSpec(latestUiStyle))
                                }
                                if (shouldDismissActiveStatusPill(state.activeEvent?.id, signal.expectedEventId)) {
                                    state.activeEvent = null
                                    state.dragOffsetY.snapTo(0f)
                                }
                            }
                        }
                        is AppStatusPillSignal.Show -> {
                            if (!AppStatusPillBus.isTopHost(hostId)) return@collectLatest
                            val event = signal.event
                            val alreadyVisible = state.activeEvent != null && state.visibility.value > 0.5f
                            state.activeEvent = event
                            state.activeEventShownAtElapsedMs = android.os.SystemClock.elapsedRealtime()
                            state.dragOffsetY.snapTo(0f)
                            if (!alreadyVisible) {
                                if (latestReducedMotion) {
                                    state.visibility.snapTo(1f)
                                } else {
                                    state.visibility.animateTo(
                                        targetValue = 1f,
                                        animationSpec = AppMotionTokens.resolveSpatialStandardSpec(
                                            latestUiStyle,
                                            visibilityThreshold = 0.002f,
                                        ),
                                    )
                                }
                            }
                            if (event.durationMs > 0L) {
                                delay(event.durationMs)
                                if (state.activeEvent?.id == event.id) {
                                    if (latestReducedMotion) {
                                        state.visibility.snapTo(0f)
                                    } else {
                                        state.visibility.animateTo(0f, AppMotionTokens.resolveEffectsSpec(latestUiStyle))
                                    }
                                    if (state.activeEvent?.id == event.id) {
                                        state.activeEvent = null
                                        state.dragOffsetY.snapTo(0f)
                                    }
                                }
                            }
                        }
                    }
                }
            } finally {
                val pendingHandoff = resolveStatusPillHandoffEvent(
                    activeEvent = state.activeEvent,
                    shownAtElapsedMs = state.activeEventShownAtElapsedMs,
                    nowElapsedMs = android.os.SystemClock.elapsedRealtime(),
                )
                if (activeHostId == hostId) activeHostId = null
                AppStatusPillBus.unregisterHost(hostId)
                state.activeEvent = null
                if (pendingHandoff != null) {
                    AppStatusPillBus.handoffToRemainingHost(pendingHandoff)
                }
                withContext(NonCancellable) {
                    state.visibility.snapTo(0f)
                    state.dragOffsetY.snapTo(0f)
                }
            }
        }
    }
    return state
}

private object TopCenterScreenPopupPositionProvider : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(
        x = ((windowSize.width - popupContentSize.width) / 2).coerceAtLeast(0),
        y = 0,
    )
}

@Composable
private fun resolveStatusPillTopInsetDp(): Dp {
    val composeTopInset = WindowInsets.statusBars.union(WindowInsets.displayCutout)
        .asPaddingValues()
        .calculateTopPadding()
    if (composeTopInset > 0.dp) return composeTopInset
    val view = LocalView.current
    val density = LocalDensity.current
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val insets = view.rootWindowInsets?.getInsetsIgnoringVisibility(
            android.view.WindowInsets.Type.statusBars() or
                android.view.WindowInsets.Type.displayCutout(),
        )
        if (insets != null && insets.top > 0) {
            return with(density) { insets.top.toDp() }
        }
    }
    return composeTopInset
}

/**
 * 由应用层注入状态胶囊的实时液态玻璃折射表面（复用亮度/音量手势浮层同一材质管线），
 * 关闭液态玻璃或未注入时自动回退标准半透明材质。
 */
fun interface AppStatusPillGlassSurfaceProvider {
    @Composable
    fun surfaceModifier(
        backdrop: Backdrop,
        shape: Shape,
        darkTheme: Boolean,
    ): Modifier
}

val LocalAppStatusPillGlassSurfaceProvider =
    staticCompositionLocalOf<AppStatusPillGlassSurfaceProvider?> { null }

/**
 * 同窗顶置灵动状态胶囊宿主（带按需背景录制）：
 * 仅在胶囊实际展示且开启液态玻璃时录制下方内容，空闲时零录制开销；
 * 采样就绪后以 120ms 柔和淡入真液态玻璃折射材质，参考亮度/音量手势胶囊实现。
 */
@Composable
fun AppStatusPillBackdropHost(
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = rememberAppStatusPillHostState(enabled = enabled)
    val current = state.activeEvent
    val glassEligible = LocalAppThemeConfig.current.liquidGlassEnabled &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        LocalAppStatusPillGlassSurfaceProvider.current != null &&
        LocalChromeBackdropRecordingAllowed.current
    val recordingActive = current != null && glassEligible
    val backdropSource = rememberChromeBackdropSource(recordingEnabled = recordingActive)
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (recordingActive) backdropSource.modifier else Modifier),
            content = content,
        )
        if (current != null) {
            val topInset = resolveStatusPillTopInsetDp()
            AppStatusPillCard(
                state = state,
                current = current,
                topInset = topInset,
                backdrop = backdropSource.backdrop.takeIf { recordingActive && backdropSource.isReady },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .zIndex(200f),
            )
        }
    }
}

/**
 * 同窗顶置灵动状态胶囊宿主：
 * 避开底栏与软键盘，按 MD3 / Miuix / 液态玻璃三材质原生呈现，支持上滑速度接管甩走与原地内容流变。
 */
@Composable
fun BoxScope.AppStatusPillHost(
    enabled: Boolean = true,
    backdrop: Backdrop? = null,
) {
    val state = rememberAppStatusPillHostState(enabled = enabled)
    val current = state.activeEvent ?: return
    val topInset = resolveStatusPillTopInsetDp()
    AppStatusPillCard(
        state = state,
        current = current,
        topInset = topInset,
        backdrop = backdrop,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .zIndex(200f),
    )
}

/**
 * 供非全屏 Dialog（如居中 AlertDialog / Miuix WindowDialog）挂载的状态胶囊宿主：
 * 空闲时不创建额外窗口；仅在有提示展示时弹出不裁切、不抢焦点的顶置 Popup，避免提示被 Dialog 遮挡或裁切。
 */
@Composable
fun AppPopupStatusPillHost(
    enabled: Boolean = true,
) {
    val state = rememberAppStatusPillHostState(enabled = enabled)
    val current = state.activeEvent ?: return
    val topInset = resolveStatusPillTopInsetDp()
    Popup(
        popupPositionProvider = TopCenterScreenPopupPositionProvider,
        properties = PopupProperties(
            focusable = false,
            clippingEnabled = false,
            excludeFromSystemGesture = false,
        ),
    ) {
        AppStatusPillCard(
            state = state,
            current = current,
            topInset = topInset,
        )
    }
}

@Composable
private fun AppStatusPillCard(
    state: AppStatusPillHostState,
    current: AppStatusPillEvent,
    topInset: Dp,
    backdrop: Backdrop? = null,
    modifier: Modifier = Modifier,
) {
    val uiStyle = LocalAppUiStyle.current
    val reducedMotion = LocalSystemReduceMotion.current || !LocalComponentMotionEnabled.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 28.dp.toPx() }
    val rubberBandMaxPx = with(density) { 18.dp.toPx() }
    val enterOffsetPx = with(density) { -36.dp.toPx() }

    val liquidGlassEnabled = LocalAppThemeConfig.current.liquidGlassEnabled
    val darkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val pillShape: Shape = if (liquidGlassEnabled) GlassCapsuleShape else RoundedCornerShape(percent = 50)
    val glassProvider = LocalAppStatusPillGlassSurfaceProvider.current
    val activeGlassBackdrop = backdrop?.takeIf {
        liquidGlassEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && glassProvider != null
    }
    val glassReveal = animateFloatAsState(
        targetValue = if (activeGlassBackdrop != null) 1f else 0f,
        animationSpec = tween(if (reducedMotion || activeGlassBackdrop == null) 0 else 120),
        label = "status-pill-glass-reveal",
    )
    val showFallbackSurface by remember(activeGlassBackdrop, glassReveal) {
        derivedStateOf { activeGlassBackdrop == null || glassReveal.value < 1f }
    }
    val containerColor = when {
        liquidGlassEnabled && darkTheme -> Color(0xCC1E2026)
        liquidGlassEnabled -> Color(0xE8F7F8FA)
        else -> AppSurfaceTokens.surfaceContainerHigh()
    }
    val textColor = when {
        liquidGlassEnabled && darkTheme -> Color.White
        liquidGlassEnabled -> Color(0xFF14161B)
        else -> AppContentColors.primaryText()
    }

    Box(
        modifier = modifier
            .padding(top = topInset + 10.dp, start = 16.dp, end = 16.dp)
            .graphicsLayer {
                val v = state.visibility.value.coerceIn(0f, 1.08f)
                alpha = v.coerceIn(0f, 1f)
                translationY = if (reducedMotion) state.dragOffsetY.value else enterOffsetPx * (1f - v) + state.dragOffsetY.value
                val scale = if (reducedMotion) 1f else 0.92f + 0.08f * v
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(current.id, dismissThresholdPx, rubberBandMaxPx) {
                val velocityTracker = VelocityTracker()
                var rawDownDrag = 0f
                val dismissingEventId = current.id
                detectVerticalDragGestures(
                    onDragStart = {
                        velocityTracker.resetTracking()
                        rawDownDrag = 0f
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        scope.launch {
                            val nextLinear = state.dragOffsetY.value + dragAmount
                            if (nextLinear > 0f) {
                                rawDownDrag = (rawDownDrag + dragAmount).coerceAtLeast(0f)
                                state.dragOffsetY.snapTo(rubberBandDistance(rawDownDrag, rubberBandMaxPx))
                            } else {
                                rawDownDrag = 0f
                                state.dragOffsetY.snapTo(nextLinear.coerceAtLeast(-dismissThresholdPx * 3f))
                            }
                        }
                    },
                    onDragEnd = {
                        val velocityY = velocityTracker.calculateVelocity().y
                        val shouldDismiss = shouldDismissStatusPillOnSwipeUp(
                            dragOffsetYPx = state.dragOffsetY.value,
                            velocityYPxPerSec = velocityY,
                            dismissThresholdPx = dismissThresholdPx,
                        )
                        scope.launch {
                            if (shouldDismiss) {
                                state.dragOffsetY.animateTo(
                                    targetValue = -dismissThresholdPx * 2.5f,
                                    initialVelocity = velocityY,
                                    animationSpec = if (reducedMotion) snap() else AppMotionTokens.resolveSpatialStandardSpec(uiStyle),
                                )
                                AppStatusPillBus.dismiss(expectedEventId = dismissingEventId)
                            } else {
                                state.dragOffsetY.animateTo(
                                    targetValue = 0f,
                                    initialVelocity = velocityY,
                                    animationSpec = if (reducedMotion) snap() else AppMotionTokens.resolveSpatialStandardSpec(uiStyle),
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            state.dragOffsetY.animateTo(
                                targetValue = 0f,
                                animationSpec = if (reducedMotion) snap() else AppMotionTokens.resolveSpatialStandardSpec(uiStyle),
                            )
                        }
                    },
                )
            }
            .shadow(
                elevation = if (liquidGlassEnabled) 12.dp else 6.dp,
                shape = pillShape,
                ambientColor = Color.Black.copy(alpha = if (darkTheme) 0.36f else 0.14f),
                spotColor = Color.Black.copy(alpha = if (darkTheme) 0.42f else 0.18f),
            )
            .clip(pillShape)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        if (activeGlassBackdrop != null && glassProvider != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = glassReveal.value }
                    .then(glassProvider.surfaceModifier(activeGlassBackdrop, pillShape, darkTheme)),
            )
        }
        if (showFallbackSurface) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        alpha = if (activeGlassBackdrop == null) 1f else 1f - glassReveal.value
                    }
                    .background(containerColor, pillShape)
                    .appDirectionalHairlineBorder(
                        shape = pillShape,
                        darkTheme = darkTheme,
                        liquidGlassEnabled = liquidGlassEnabled,
                        uiStyle = uiStyle,
                    ),
            )
        }
        val iconPulse = remember { Animatable(1f) }
        LaunchedEffect(current.id, current.kind, reducedMotion) {
            if (reducedMotion || current.kind == AppStatusPillKind.LOADING) {
                iconPulse.snapTo(1f)
            } else {
                iconPulse.snapTo(0.74f)
                iconPulse.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.56f,
                        stiffness = Spring.StiffnessMedium,
                    ),
                )
            }
        }
        Row(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .then(
                    if (reducedMotion) Modifier
                    else Modifier.animateContentSize(
                        animationSpec = AppMotionTokens.resolveSpatialStandardSpec(uiStyle),
                    )
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AnimatedContent(
                targetState = current.kind,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(tween(150)) + scaleIn(
                            initialScale = 0.65f,
                            animationSpec = spring(dampingRatio = 0.62f, stiffness = 520f),
                        )) togetherWith (fadeOut(tween(100)) + scaleOut(targetScale = 0.72f))
                    }
                },
                modifier = Modifier.graphicsLayer {
                    val s = iconPulse.value
                    scaleX = s
                    scaleY = s
                },
                label = "statusPillIcon",
            ) { kind ->
                val neutralMutedTint = if (darkTheme) Color(0xFFB4BAC6) else Color(0xFF6B7280)
                val dislikeRedTint = if (darkTheme) Color(0xFFFF453A) else Color(0xFFE53935)
                val iconTint = when (kind) {
                    AppStatusPillKind.SUCCESS -> Color(0xFF2ECC71)
                    AppStatusPillKind.WARNING -> Color(0xFFF5A623)
                    AppStatusPillKind.ERROR -> AppContentColors.error()
                    AppStatusPillKind.LIKED -> AppContentColors.accent()
                    AppStatusPillKind.DISLIKED -> dislikeRedTint
                    AppStatusPillKind.UNLIKED, AppStatusPillKind.UNDISLIKED -> neutralMutedTint
                    AppStatusPillKind.INFO, AppStatusPillKind.LOADING -> AppContentColors.accent()
                }
                when (kind) {
                    AppStatusPillKind.LOADING -> AdaptiveLoadingIndicator(
                        size = 16.dp,
                        strokeWidth = 2.dp,
                        color = iconTint,
                    )
                    AppStatusPillKind.SUCCESS -> AppIcon(
                        imageVector = rememberAppCheckCircleIcon(),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                    AppStatusPillKind.WARNING -> AppIcon(
                        imageVector = rememberAppWarningIcon(),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                    AppStatusPillKind.ERROR -> AppIcon(
                        imageVector = rememberAppErrorIcon(),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                    AppStatusPillKind.LIKED -> AppIcon(
                        imageVector = rememberAppLikeFilledIcon(),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                    AppStatusPillKind.UNLIKED -> AppIcon(
                        imageVector = rememberAppLikeIcon(),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                    AppStatusPillKind.DISLIKED -> AppIcon(
                        imageVector = Icons.Rounded.ThumbDown,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                    AppStatusPillKind.UNDISLIKED -> AppIcon(
                        imageVector = Icons.Outlined.ThumbDown,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                    AppStatusPillKind.INFO -> AppIcon(
                        imageVector = rememberAppInfoIcon(),
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            AnimatedContent(
                targetState = current.message,
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(tween(160)) + slideInVertically(tween(180)) { it / 3 }) togetherWith
                            (fadeOut(tween(100)) + slideOutVertically(tween(120)) { -it / 4 })
                    }
                },
                modifier = Modifier.weight(1f, fill = false),
                label = "statusPillMessage",
            ) { message ->
                AppText(
                    text = message,
                    color = textColor,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            current.action?.let { action ->
                AppText(
                    text = action.label,
                    color = AppContentColors.accent(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(pillShape)
                        .clickable {
                            action.onClick()
                            AppStatusPillBus.dismiss(expectedEventId = current.id)
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}
