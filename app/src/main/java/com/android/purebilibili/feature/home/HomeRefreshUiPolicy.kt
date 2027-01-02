package com.android.purebilibili.feature.home

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

internal fun shouldHandleRefreshNewItemsEvent(
    refreshKey: Long,
    handledKey: Long
): Boolean {
    if (refreshKey <= 0L) return false
    return refreshKey > handledKey
}

/**
 * 分区/热门综合等分页流：手动刷新时翻到下一页，避免永远拉 pn=1 看起来没换视频。
 */
internal fun resolvePagedFeedPageToFetch(
    isLoadMore: Boolean,
    isManualRefresh: Boolean,
    currentPageIndex: Int,
    advanceOnManualRefresh: Boolean
): Int = when {
    isLoadMore -> currentPageIndex + 1
    isManualRefresh && advanceOnManualRefresh -> (currentPageIndex + 1).coerceAtLeast(1)
    else -> 1
}

internal fun shouldAdvancePagedFeedOnManualRefresh(
    category: HomeCategory,
    popularSubCategory: PopularSubCategory
): Boolean = when (category) {
    HomeCategory.RECOMMEND,
    HomeCategory.FOLLOW,
    HomeCategory.LIVE -> false
    HomeCategory.POPULAR -> popularSubCategory == PopularSubCategory.COMPREHENSIVE
    else -> category.tid > 0
}

internal fun resolvePagedFeedPageIndexAfterFetch(
    isLoadMore: Boolean,
    isManualRefresh: Boolean,
    advanceOnManualRefresh: Boolean,
    pageToFetch: Int,
    incomingCount: Int,
    previousPageIndex: Int,
    preserveLoadedPages: Boolean = false,
): Int = when {
    preserveLoadedPages -> previousPageIndex
    isLoadMore -> if (incomingCount > 0) previousPageIndex + 1 else previousPageIndex
    isManualRefresh && advanceOnManualRefresh -> {
        if (incomingCount > 0) pageToFetch else 0
    }
    else -> 1
}

/**
 * 关注流下拉刷新的「新增」提示数。
 *
 * 对齐 bilibili-API-collect：只有带着 `update_baseline` 请求时，
 * 响应里的 `update_num` 才表示基线以上的新动态条数。
 * 未走基线的整表重载不应提示「暂无新内容」。
 */
internal fun resolveHomeFollowRefreshNewItemsCount(
    usedUpdateBaseline: Boolean,
    apiUpdateNum: Int,
    insertedVideoCount: Int
): Int? {
    if (!usedUpdateBaseline) return null
    if (apiUpdateNum <= 0) return 0
    return insertedVideoCount.coerceAtLeast(0)
}

internal fun shouldFullReplaceFollowFeedAfterBaselineProbe(
    incrementalRefreshEnabled: Boolean,
    apiUpdateNum: Int
): Boolean = !incrementalRefreshEnabled && apiUpdateNum > 0

internal fun shouldShowRecommendOldContentDivider(
    currentCategory: HomeCategory,
    refreshNewItemsKey: Long,
    revealedRefreshKey: Long,
    anchorBvid: String?,
    oldContentStartIndex: Int?,
    refreshTipVisible: Boolean = true
): Boolean {
    if (!refreshTipVisible) return false
    if (currentCategory != HomeCategory.RECOMMEND) return false
    if (refreshNewItemsKey <= 0L || revealedRefreshKey != refreshNewItemsKey) return false
    return !anchorBvid.isNullOrBlank() || (oldContentStartIndex != null && oldContentStartIndex > 0)
}

/**
 * 推荐流增量刷新合并后旧内容的保留上限：
 * - 当服务端下发了 `history_cache_size > 0`（对齐官方 Pegasus `config.history_cache_size`，默认 100），
 *   按服务端上限保留最新历史卡片；
 * - 否则回退到 BiliPai 默认策略（超过 [threshold] 条时只保留最新的 [keepCount] 条）。
 */
internal fun resolveHomeRefreshKeptOldItemCount(
    oldCount: Int,
    threshold: Int = 200,
    keepCount: Int = 50,
    serverHistoryCacheSize: Int = 0,
): Int {
    if (serverHistoryCacheSize > 0) {
        return oldCount.coerceAtMost(serverHistoryCacheSize)
    }
    return if (oldCount > threshold) keepCount else oldCount
}

/**
 * 推荐流翻页预加载触发阈值（对齐官方 flj1 的 trigger_loadmore_left_line_num）：
 * 服务端下发剩余行数 > 0 时按当前列数折算，并安全钳位到 [1..6] 行；未下发时默认提前 2 行。
 */
internal fun resolveHomeLoadMorePreloadItemCount(
    gridColumns: Int,
    serverTriggerLeftLines: Int = 0,
): Int {
    val safeColumns = gridColumns.coerceAtLeast(1)
    if (serverTriggerLeftLines <= 0) return safeColumns * 2
    val clampedLines = serverTriggerLeftLines.coerceIn(1, 6)
    return safeColumns * clampedLines
}

internal const val HOME_EARLY_PULL_REFRESH_TRIGGER_FRACTION = 0.75f
internal const val HOME_EARLY_PULL_REFRESH_CANCEL_FRACTION = 0.15f

internal enum class HomeEarlyPullRefreshSignal {
    NONE,
    PRELOAD,
    CANCEL,
}

/**
 * 下拉手势提前预刷边沿判定（对齐官方 EarlyRefreshDetector）：
 * - 手指在推荐页下拉距离越过阈值且尚未进入刷新态 -> 提前发 PULL_DOWN；
 * - 触发过预刷但未松手进入刷新态、拖回顶部 -> 取消预刷。
 */
internal fun resolveHomeEarlyPullRefreshSignal(
    armed: Boolean,
    distanceFraction: Float,
    isRefreshing: Boolean,
    isRecommendCategory: Boolean,
): HomeEarlyPullRefreshSignal {
    if (!isRecommendCategory) return if (armed) HomeEarlyPullRefreshSignal.CANCEL else HomeEarlyPullRefreshSignal.NONE
    if (isRefreshing) return HomeEarlyPullRefreshSignal.NONE
    return when {
        !armed && distanceFraction >= HOME_EARLY_PULL_REFRESH_TRIGGER_FRACTION ->
            HomeEarlyPullRefreshSignal.PRELOAD
        armed && distanceFraction <= HOME_EARLY_PULL_REFRESH_CANCEL_FRACTION ->
            HomeEarlyPullRefreshSignal.CANCEL
        else -> HomeEarlyPullRefreshSignal.NONE
    }
}

internal const val HOME_SERVER_AUTO_REFRESH_MIN_MS = 60_000L
internal const val HOME_SERVER_AUTO_REFRESH_MAX_MS = 24 * 60 * 60 * 1_000L

/**
 * 后台切回自动刷新超时：
 * - 用户显式关闭（<= 0）始终尊重，不被服务端覆盖；
 * - 用户保持默认档且服务端下发 `auto_refresh_time_by_active > 0` 时采用服务端阈值（安全钳位）；
 * - 用户自定义分钟数时优先用户设置。
 */
internal fun resolveEffectiveHomeBackgroundAutoRefreshTimeoutMs(
    userMinutes: Int,
    serverAutoRefreshActiveSec: Long = 0L,
): Long? {
    val userTimeoutMs = com.android.purebilibili.core.store.resolveHomeBackgroundAutoRefreshTimeoutMs(userMinutes)
        ?: return null
    val isDefaultUserSetting =
        userMinutes == com.android.purebilibili.core.store.ContentDisplayPreferences.DEFAULT_HOME_BACKGROUND_AUTO_REFRESH_MINUTES
    if (isDefaultUserSetting && serverAutoRefreshActiveSec > 0L) {
        return (serverAutoRefreshActiveSec * 1_000L)
            .coerceIn(HOME_SERVER_AUTO_REFRESH_MIN_MS, HOME_SERVER_AUTO_REFRESH_MAX_MS)
    }
    return userTimeoutMs
}

/**
 * 「上次刷新到这里」分隔条的容器颜色。
 *
 * 半透明的 primaryContainer：首页/动态信息流铺在模糊壁纸上，卡片都是毛玻璃
 * 半透明容器；分隔条若用实心 primaryContainer 会形成一块不透模糊的不和谐
 * 色块。降低不透明度让模糊背景透出，同时保留主色调的可读性。
 */
internal fun resolveOldContentDividerContainerColor(colorScheme: ColorScheme): Color =
    colorScheme.primaryContainer.copy(alpha = OLD_CONTENT_DIVIDER_CONTAINER_ALPHA)

internal const val OLD_CONTENT_DIVIDER_CONTAINER_ALPHA = 0.72f

internal const val HOME_BACKGROUND_AUTO_REFRESH_TIMEOUT_MS = 30 * 60 * 1_000L
internal const val HOME_FOREGROUND_AUTO_REFRESH_WINDOW_MS = 5_000L

internal fun resolveForegroundAutoRefreshCategory(entry: HomeTopTabEntry): HomeCategory? =
    (entry as? HomeTopTabEntry.Category)
        ?.takeIf { resolveHomeTopTabScrollTarget(it) == HomeTopTabScrollTarget.FEED }
        ?.category

internal fun shouldMarkPendingForegroundAutoRefresh(
    homeFeedActivated: Boolean,
    homeRouteActive: Boolean,
    enteredBackgroundAtElapsedMs: Long?,
    nowElapsedMs: Long,
    timeoutMs: Long? = HOME_BACKGROUND_AUTO_REFRESH_TIMEOUT_MS,
): Boolean {
    if (!homeFeedActivated || !homeRouteActive || enteredBackgroundAtElapsedMs == null || timeoutMs == null) return false
    return (nowElapsedMs - enteredBackgroundAtElapsedMs) >= timeoutMs
}

internal fun shouldConsumePendingForegroundAutoRefresh(
    pendingDeadlineElapsedMs: Long?,
    nowElapsedMs: Long,
    homeFeedActivated: Boolean,
    isTopLevelActive: Boolean,
    pageOnScreen: Boolean,
    homeFeedWorkAllowed: Boolean,
    isReturningFromVideoDetail: Boolean,
    videoCardReturnGestureInProgress: Boolean,
    category: HomeCategory,
    isLoading: Boolean,
    isRefreshing: Boolean,
): Boolean {
    if (pendingDeadlineElapsedMs == null || nowElapsedMs > pendingDeadlineElapsedMs) return false
    if (!homeFeedActivated || !isTopLevelActive || !pageOnScreen || !homeFeedWorkAllowed) return false
    if (isReturningFromVideoDetail || videoCardReturnGestureInProgress) return false
    if (resolveForegroundAutoRefreshCategory(HomeTopTabEntry.Category(category)) == null) return false
    return !isLoading && !isRefreshing
}
